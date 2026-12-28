package com.omuraisu.puffishssimplelevels.mixin;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.access.CategoryOwnerAccess;
import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import com.omuraisu.puffishssimplelevels.level.RefundCalculator.LevelMode;
import com.omuraisu.puffishssimplelevels.level.SkillMetadataRegistry;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.config.skill.SkillConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CategoryData.class)
public abstract class MixinCategoryDataCanUnlock implements CategoryOwnerAccess {

    @Unique
    private UUID sl$ownerId;

    @Override
    public void sl$setOwnerId(UUID ownerId) {
        this.sl$ownerId = ownerId;
    }

    @Override
    public UUID sl$getOwnerId() {
        return this.sl$ownerId;
    }

    @Shadow(remap = false)
    public abstract int getPointsLeft(CategoryConfig category);

    @Inject(method = "canUnlockSkill", at = @At("RETURN"), cancellable = true, remap = false)
    private void sl$allowSimpleLevelReunlock(
            CategoryConfig category,
            SkillConfig skill,
            boolean force,
            CallbackInfoReturnable<Boolean> cir
    ) {
        boolean ret = cir.getReturnValueZ();
        String categoryId = category.id().toString();
        String definitionId = skill.definitionId();
        String skillId = sl$resolveNodeIdOrFallback(skill, definitionId);

        if (!force && sl$ownerId != null && !skill.isRoot()) {
            if (sl$hasUnmetSimpleLevelPrerequisite(category, categoryId, skillId)) {
                Constants.LOG.info(
                        "[SL] canUnlock BLOCK(prereqSimpleLevel): owner={} cat={} skill={}",
                        sl$ownerId, categoryId, skillId
                );
                cir.setReturnValue(false);
                return;
            }
        }

        if (ret) {
            Constants.LOG.info(
                    "[SL] canUnlock skip(alreadyTrue): owner={} cat={} def={} skill={} force={}",
                    sl$ownerId, categoryId, definitionId, skillId, force
            );
            return;
        }

        if (sl$ownerId == null) {
            Constants.LOG.info(
                    "[SL] canUnlock skip(ownerNull): cat={} def={} skill={} force={}",
                    categoryId, definitionId, skillId, force
            );
            return;
        }

        SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, definitionId);
        if (meta.skillType() != SkillMetadataRegistry.SkillType.SIMPLE_LEVEL) {
            Constants.LOG.info(
                    "[SL] canUnlock skip(notSimpleLevel): owner={} cat={} def={} skill={} meta={}",
                    sl$ownerId, categoryId, definitionId, skillId, meta
            );
            return;
        }

        int currentLevel = CustomLevelStateStore.getLevel(sl$ownerId, categoryId, skillId);
        if (currentLevel <= 0) {
            currentLevel = CustomLevelStateStore.getLevel(sl$ownerId, categoryId, definitionId);
        }

        if (currentLevel <= 0 || currentLevel >= meta.maxLevel()) {
            Constants.LOG.info(
                    "[SL] canUnlock skip(levelRange): owner={} cat={} def={} skill={} level={} max={}",
                    sl$ownerId, categoryId, definitionId, skillId, currentLevel, meta.maxLevel()
            );
            return;
        }

        int pointsLeft = getPointsLeft(category);
        if (!force && pointsLeft < meta.cost()) {
            Constants.LOG.info(
                    "[SL] canUnlock skip(points): owner={} cat={} def={} skill={} level={} pointsLeft={} cost={}",
                    sl$ownerId, categoryId, definitionId, skillId, currentLevel, pointsLeft, meta.cost()
            );
            return;
        }

        Constants.LOG.info(
                "[SL] canUnlock ALLOW: owner={} cat={} def={} skill={} level={} max={} pointsLeft={} cost={}",
                sl$ownerId, categoryId, definitionId, skillId, currentLevel, meta.maxLevel(), pointsLeft, meta.cost()
        );
        cir.setReturnValue(true);
    }

    @Unique
    private boolean sl$hasUnmetSimpleLevelPrerequisite(
            CategoryConfig category,
            String categoryId,
            String skillId
    ) {
        Collection<String> neighborIds = sl$resolveNormalNeighbors(category, skillId);
        if (neighborIds.isEmpty()) {
            return false;
        }

        Map<String, CustomLevelStateStore.SkillLevelState> categoryStates =
                CustomLevelStateStore.snapshotCategory(sl$ownerId, categoryId);

        int unlockedCount = 0;
        int unmetCount = 0;

        for (String neighborId : neighborIds) {
            if (!sl$isUnlockedInCategory(neighborId)) {
                continue;
            }
            unlockedCount++;
            SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, neighborId);
            if (meta.skillType() != SkillMetadataRegistry.SkillType.SIMPLE_LEVEL) {
                continue;
            }
            int maxLevel = meta.maxLevel();
            if (maxLevel <= 0) {
                continue;
            }
            CustomLevelStateStore.SkillLevelState state = categoryStates.get(neighborId);
            if (state == null) {
                unmetCount++;
                continue;
            }
            if (state.mode() == LevelMode.FINITE && state.level() < maxLevel) {
                unmetCount++;
            }
        }

        return unlockedCount > 0 && unmetCount > 0;
    }

    @Unique
    private boolean sl$isUnlockedInCategory(String skillId) {
        try {
            Method m = sl$findZeroArgMethod(this.getClass(), "getUnlockedSkillIds");
            Object val = m.invoke(this);
            if (val instanceof Collection<?> col) {
                return col.contains(skillId);
            }
        } catch (ReflectiveOperationException ignored) {
        }

        try {
            Field f = sl$findUnlockedSkillsField(this.getClass());
            Object val = f.get(this);
            if (val instanceof Collection<?> col) {
                return col.contains(skillId);
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return false;
    }

    @Unique
    private Collection<String> sl$resolveNormalNeighbors(CategoryConfig category, String skillId) {
        if (category == null || skillId == null) {
            return List.of();
        }
        try {
            Object connections = sl$findZeroArgMethod(category.getClass(), "connections").invoke(category);
            Object normal = sl$findZeroArgMethod(connections.getClass(), "normal").invoke(connections);
            Method getNeighborsFor = sl$findGetNeighborsForMethod(normal.getClass());
            Object opt = getNeighborsFor.invoke(normal, skillId);
            if (opt instanceof Optional<?> optional && optional.isPresent()) {
                Object value = optional.get();
                if (value instanceof Collection<?> col) {
                    return col.stream()
                            .filter(String.class::isInstance)
                            .map(String.class::cast)
                            .toList();
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return List.of();
    }

    @Unique
    private static Method sl$findZeroArgMethod(Class<?> type, String name) throws NoSuchMethodException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod(name);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }

    @Unique
    private static Method sl$findGetNeighborsForMethod(Class<?> type) throws NoSuchMethodException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod("getNeighborsFor", String.class);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException(type.getName() + "#getNeighborsFor");
    }

    @Unique
    private static Field sl$findUnlockedSkillsField(Class<?> type) throws NoSuchFieldException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Field f = current.getDeclaredField("unlockedSkills");
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "#unlockedSkills");
    }

    @Unique
    private static String sl$resolveNodeIdOrFallback(SkillConfig skill, String fallback) {
        try {
            var method = skill.getClass().getMethod("id");
            Object val = method.invoke(skill);
            if (val instanceof String s && !s.isBlank()) {
                return s;
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return fallback;
    }
}