package com.omuraisu.puffishssimplelevels.mixin;

import com.omuraisu.puffishssimplelevels.access.CategoryOwnerAccess;
import com.omuraisu.puffishssimplelevels.neoforge.PlayerDataOwnerRegistry;
import java.util.UUID;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import net.puffish.skillsmod.server.data.PlayerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerData.class)
public abstract class MixinPlayerDataCategoryOwner {

    @Inject(method = "getOrCreateCategoryData", at = @At("RETURN"), remap = false)
    private void sl$attachOwnerId(
            CategoryConfig category,
            CallbackInfoReturnable<CategoryData> cir
    ) {
        CategoryData data = cir.getReturnValue();
        if (!(data instanceof CategoryOwnerAccess access)) {
            return;
        }
        PlayerData self = (PlayerData) (Object) this;
        UUID ownerId = PlayerDataOwnerRegistry.get(self);
        if (ownerId != null) {
            access.sl$setOwnerId(ownerId);
        }
    }
}