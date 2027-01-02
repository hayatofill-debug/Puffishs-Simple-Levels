package com.omuraisu.puffishssimplelevels.mixin.client;

import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import com.omuraisu.puffishssimplelevels.client.LevelDisplayFormatter;
import com.omuraisu.puffishssimplelevels.client.SkillTooltipHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(GuiGraphics.class)
public abstract class MixinScreenTooltip {

    @Inject(
            method = "setTooltipForNextFrame(Ljava/util/List;II)V",
            at = @At("HEAD"),
            require = 0
    )
    private void sl$prependSkillLevelLine(
            List<FormattedCharSequence> lines,
            int x,
            int y,
            CallbackInfo ci
    ) {
        SkillTooltipHelper.ActiveSkill ctx =
                SkillTooltipHelper.currentContext();

        if (ctx == null) {
            return;
        }

        SkillTooltipHelper.clearContext();

        if (lines == null || lines.isEmpty()) {
            return;
        }

        ClientLevelSyncCache.CategorySyncSnapshot snapshot =
                ClientLevelSyncCache.findCategory(ctx.categoryId());

        if (snapshot == null) {
            return;
        }

        ClientLevelSyncCache.SkillSyncEntry entry =
                snapshot.skills().get(ctx.skillId());

        if (entry == null) {
            return;
        }

        boolean infinite = entry.maxLevel() <= 0 || entry.maxLevel() == Integer.MAX_VALUE;

        if (!entry.repeatable() && !infinite && entry.maxLevel() <= 1) {
            return;
        }

        Component levelComponent = entry.repeatable()
                ? LevelDisplayFormatter.formatTooltipUses(entry.level())
                : LevelDisplayFormatter.formatTooltipLevel(
                        entry.level(),
                        entry.maxLevel(),
                        false,
                        infinite
                );

        FormattedCharSequence levelLine =
                levelComponent.getVisualOrderText();

        if (!lines.contains(levelLine)) {
            lines.add(0, levelLine);
        }
    }
}