package com.omuraisu.puffishssimplelevels.mixin;

import com.omuraisu.puffishssimplelevels.fabric.FabricRefundHooks;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.puffish.skillsmod.SkillsMod")
public abstract class MixinSkillsModPointsSync {

    @Inject(
            method = "setPoints(Lnet/minecraft/server/level/ServerPlayer;Lnet/puffish/skillsmod/config/CategoryConfig;Lnet/puffish/skillsmod/server/data/CategoryData;Lnet/minecraft/resources/ResourceLocation;IZ)V",
            at = @At("TAIL"),
            require = 0
    )
    private void sl$syncAfterPointsChange(
            ServerPlayer player,
            CategoryConfig category,
            CategoryData categoryData,
            ResourceLocation source,
            int count,
            boolean isSilent,
            CallbackInfo ci
    ) {
        if (player == null || category == null) {
            return;
        }

        FabricRefundHooks.syncCategoryAfterPointsChange(
                player,
                category.id().toString()
        );
    }
}