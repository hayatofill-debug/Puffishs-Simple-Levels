package com.omuraisu.puffishssimplelevels.mixin;

import com.omuraisu.puffishssimplelevels.access.CategoryOwnerAccess;
import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.config.skill.SkillDefinitionConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.UUID;

@Mixin(CategoryData.class)
public abstract class MixinCategoryDataSpentPoints {

    @Inject(method = "getSpentPoints", at = @At("RETURN"), cancellable = true, remap = false)
    private void sl$addSimpleLevelExtraSpent(
            CategoryConfig category,
            CallbackInfoReturnable<Integer> cir
    ) {
        if (category == null || !((Object) this instanceof CategoryOwnerAccess access)) {
            return;
        }
        UUID ownerId = access.sl$getOwnerId();
        if (ownerId == null) {
            return;
        }

        String categoryId = category.id().toString();
        int extra = CustomLevelStateStore.getExtraSpentPoints(
                ownerId,
                categoryId,
                entryId -> sl$resolveBaseCost(category, entryId)
        );
        if (extra > 0) {
            long total = (long) cir.getReturnValueI() + extra;
            cir.setReturnValue((int) Math.min(total, Integer.MAX_VALUE));
        }
    }

    @Unique
    private static int sl$resolveBaseCost(CategoryConfig category, String entryId) {
        return (entryId == null || entryId.isBlank())
                ? 0
                : category.skills().getById(entryId)
                .flatMap(skill -> category.definitions().getById(skill.definitionId()))
                .or(() -> category.definitions().getById(entryId))
                .map(SkillDefinitionConfig::cost)
                .map(cost -> Math.max(0, cost))
                .orElse(0);
    }
}