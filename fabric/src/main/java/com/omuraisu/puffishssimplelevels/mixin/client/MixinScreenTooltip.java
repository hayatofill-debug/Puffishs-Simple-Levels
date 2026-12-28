package com.omuraisu.puffishssimplelevels.mixin.client;

import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import com.omuraisu.puffishssimplelevels.client.LevelDisplayFormatter;
import com.omuraisu.puffishssimplelevels.client.SkillTooltipHelper;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(Screen.class)
public abstract class MixinScreenTooltip {

    @Inject(method = "setTooltipForNextRenderPass(Ljava/util/List;)V", at = @At("HEAD"), require = 0)
    private void sl$prependSkillLevelLine(List<FormattedCharSequence> lines, CallbackInfo ci) {
        SkillTooltipHelper.ActiveSkill ctx = SkillTooltipHelper.currentContext();
        if (ctx == null) {
            return;
        }
        SkillTooltipHelper.clearContext();

        if (lines == null || lines.isEmpty()) {
            return;
        }

        ClientLevelSyncCache.CategorySyncSnapshot snapshot = ClientLevelSyncCache.findCategory(ctx.categoryId());
        if (snapshot == null) {
            return;
        }

        ClientLevelSyncCache.SkillSyncEntry entry = snapshot.skills().get(ctx.skillId());
        if (entry == null) {
            return;
        }

        boolean infinite = entry.maxLevel() <= 0;
        if (!infinite && entry.maxLevel() <= 1) {
            return;
        }

        Component levelComponent = LevelDisplayFormatter.formatTooltipLevel(
                entry.level(),
                entry.maxLevel(),
                false,
                infinite
        );

        FormattedCharSequence levelLine = levelComponent.getVisualOrderText();
        if (!lines.contains(levelLine)) {
            lines.addFirst(levelLine);
        }
    }
}