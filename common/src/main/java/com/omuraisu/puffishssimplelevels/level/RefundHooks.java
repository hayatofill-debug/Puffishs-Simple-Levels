package com.omuraisu.puffishssimplelevels.level;

import com.omuraisu.puffishssimplelevels.Constants;
import java.util.Objects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManager;

public final class RefundHooks {

    private RefundHooks() {}

    public static void onDatapackReload(ResourceManager resourceManager) {
        SkillMetadataRegistry.reload(resourceManager);
    }

    public static void onPlayerJoin(ServerPlayer player) {
        Objects.requireNonNull(player, "player");
        @SuppressWarnings("resource")
        MinecraftServer server = player.level().getServer();
        RefundStatePersistence.loadPlayer(server, player.getUUID());
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        Objects.requireNonNull(player, "player");
        @SuppressWarnings("resource")
        MinecraftServer server = player.level().getServer();
        RefundStatePersistence.savePlayer(server, player.getUUID());
        CustomLevelStateStore.clearPlayer(player.getUUID());
    }

    public static void onServerSave(MinecraftServer server) {
        RefundStatePersistence.saveAllOnline(server);
    }

    public static void onServerStopping(MinecraftServer server) {
        RefundStatePersistence.saveAllOnline(server);
    }

    public static void onSkillAcquired(
            ServerPlayer player,
            String categoryId,
            String skillId,
            int spentPoints
    ) {
        if (player == null || categoryId == null || skillId == null) {
            return;
        }

        SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, skillId);
        int effectiveSpent = spentPoints > 0 ? spentPoints : meta.cost();

        Constants.LOG.info(
                "[SL] skill acquired: player={} cat={} skill={} spent={} type={} maxLevel={}",
                player.getUUID(),
                categoryId,
                skillId,
                effectiveSpent,
                meta.skillType(),
                meta.maxLevel()
        );

        int nextLevel = SkillPurchaseTracker.recordSkillAcquired(
                player.getUUID(),
                categoryId,
                skillId,
                effectiveSpent
        );

        if (meta.skillType() == SkillMetadataRegistry.SkillType.SIMPLE_LEVEL && !meta.rewards().isEmpty()) {
            SkillRewardApplier.syncRewards(player, categoryId, skillId, nextLevel, meta.rewards());
        }
    }
}