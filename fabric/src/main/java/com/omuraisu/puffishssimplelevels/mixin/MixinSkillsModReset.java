package com.omuraisu.puffishssimplelevels.mixin;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import com.omuraisu.puffishssimplelevels.level.ResetRefundCoordinator;
import com.omuraisu.puffishssimplelevels.level.ResetRefundCoordinator.RefundPlan;
import com.omuraisu.puffishssimplelevels.level.SkillRewardApplier;
import com.omuraisu.puffishssimplelevels.platform.Services;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.puffish.skillsmod.SkillsMod")
public abstract class MixinSkillsModReset {

    @Unique
    private static final AtomicLong SL_RESET_SEQ = new AtomicLong();

    @Unique
    private static final Map<String, Snapshot> SL_SNAPSHOTS = new ConcurrentHashMap<>();

    @Unique
    private static final ThreadLocal<String> SL_CURRENT_KEY = new ThreadLocal<>();

    @Unique
    private record Snapshot(int spentBefore, int expectedRefund) {}

    @Inject(
            method = "resetSkills(Lnet/minecraft/server/level/ServerPlayer;Lnet/puffish/skillsmod/config/CategoryConfig;Lnet/puffish/skillsmod/server/data/CategoryData;)V",
            at = @At("HEAD")
    )
    private void sl$beforeResetSkills(
            ServerPlayer player,
            CategoryConfig category,
            CategoryData categoryData,
            CallbackInfo ci
    ) {
        if (player == null || category == null || categoryData == null) {
            return;
        }
        Constants.LOG.info("[SL] mixin reset HEAD: cat={}", category.id());
        if (!Services.PLATFORM.isSkillModLoaded()) {
            return;
        }

        UUID playerId = player.getUUID();
        String categoryId = category.id().toString();
        String key = ResetRefundCoordinator.key(playerId, categoryId, SL_RESET_SEQ.incrementAndGet());

        int spentBefore = categoryData.getSpentPoints(category);
        int expectedRefund = CustomLevelStateStore.computeExpectedRefund(playerId, categoryId, spentBefore);

        // 再入・例外時のリークを避けるため、直前のキーがあれば掃除してからセット
        String previousKey = SL_CURRENT_KEY.get();
        if (previousKey != null) {
            SL_SNAPSHOTS.remove(previousKey);
            ResetRefundCoordinator.clearKey(previousKey);
        }

        SL_SNAPSHOTS.put(key, new Snapshot(spentBefore, expectedRefund));
        SL_CURRENT_KEY.set(key);
    }

    @Inject(
            method = "resetSkills(Lnet/minecraft/server/level/ServerPlayer;Lnet/puffish/skillsmod/config/CategoryConfig;Lnet/puffish/skillsmod/server/data/CategoryData;)V",
            at = @At("TAIL")
    )
    private void sl$afterResetSkills(
            ServerPlayer player,
            CategoryConfig category,
            CategoryData categoryData,
            CallbackInfo ci
    ) {
        if (player == null || category == null) {
            return;
        }
        Constants.LOG.info("[SL] mixin reset TAIL: cat={}", category.id());

        String key = SL_CURRENT_KEY.get();
        SL_CURRENT_KEY.remove();
        if (key == null) {
            return;
        }

        Snapshot snapshot = SL_SNAPSHOTS.remove(key);
        if (snapshot == null) {
            ResetRefundCoordinator.clearKey(key);
            return;
        }

        try {
            String categoryId = category.id().toString();

            // 本体側リセットの回復分と整合させるため、まずは差分補償モードで計算する
            RefundPlan plan = RefundPlan.compute(
                    snapshot.expectedRefund(),
                    snapshot.spentBefore(),
                    RefundPlan.RefundMode.COMPENSATE_SPENT_DIFF
            );

            Constants.LOG.info(
                    "[SL] refund plan: uuid={} cat={} spentBefore={} expected={} mode={} delta={}",
                    player.getUUID(),
                    categoryId,
                    snapshot.spentBefore(),
                    snapshot.expectedRefund(),
                    plan.mode(),
                    plan.deltaToApply()
            );

            if (ResetRefundCoordinator.shouldApplyRefund(
                    ResetRefundCoordinator.ResetKind.BULK_RESET,
                    plan,
                    key
            )) {
                Services.PLATFORM.applyResetRefundDelta(player, categoryId, plan.deltaToApply());
            }

            sl$cleanupCategoryState(player, categoryId, true);
        } finally {
            ResetRefundCoordinator.clearKey(key);
        }
    }

    @Inject(
            method = "eraseCategory(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/resources/Identifier;)V",
            at = @At("TAIL"),
            require = 0
    )
    private void sl$afterEraseCategory(
            ServerPlayer player,
            Identifier categoryId,
            CallbackInfo ci
    ) {
        if (player == null || categoryId == null || !Services.PLATFORM.isSkillModLoaded()) {
            return;
        }
        String cat = categoryId.toString();
        Constants.LOG.info("[SL] mixin erase TAIL: uuid={} cat={}", player.getUUID(), cat);
        sl$cleanupCategoryState(player, cat, false);
    }

    @Unique
    private static void sl$cleanupCategoryState(
            ServerPlayer player,
            String categoryId,
            boolean keepRepeatable
    ) {
        SkillRewardApplier.clearCategoryRewards(player, categoryId);
        if (keepRepeatable) {
            // Repeatable は返金なし固定のため、リセットでも消費台帳を残す。
            CustomLevelStateStore.clearCategoryKeepingRepeatable(player.getUUID(), categoryId);
        } else {
            CustomLevelStateStore.clearCategory(player.getUUID(), categoryId);
        }
        Services.PLATFORM.syncCategoryFromServer(player, categoryId);
    }
}