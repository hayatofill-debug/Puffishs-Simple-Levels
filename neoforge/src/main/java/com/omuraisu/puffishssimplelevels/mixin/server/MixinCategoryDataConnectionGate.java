package com.omuraisu.puffishssimplelevels.mixin.server;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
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
import net.puffish.skillsmod.api.Skill;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.config.skill.SkillConfig;
import net.puffish.skillsmod.config.skill.SkillDefinitionConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.puffish.skillsmod.server.data.CategoryData")
public abstract class MixinCategoryDataConnectionGate {

    @ModifyReturnValue(
            method = "getSkillState",
            at = @At("RETURN"),
            remap = false
    )
    private Skill.State sl$gateSkillStateBySimpleLevelMax(
            Skill.State originalState,
            CategoryConfig category,
            SkillConfig skill,
            SkillDefinitionConfig definition
    ) {
        if (originalState == null || !(this instanceof CategoryOwnerAccess ownerAccess)) {
            return originalState;
        }

        if (originalState != Skill.State.AVAILABLE && originalState != Skill.State.AFFORDABLE) {
            return originalState;
        }

        UUID ownerId = ownerAccess.sl$getOwnerId();
        if (ownerId == null) {
            return originalState;
        }

        String categoryId = sl$resolveCategoryId(category);
        String skillId = skill != null ? skill.id() : null;
        if (categoryId == null || skillId == null) {
            return originalState;
        }

        // すでに解放済みのスキルはゲートで LOCK に落とさない（再取得・表示整合の保険）
        if (sl$isUnlockedInCategory(skillId)) {
            return originalState;
        }

        Collection<String> neighborIds = sl$resolveNormalNeighbors(category, skillId);
        if (neighborIds.isEmpty()) {
            return originalState;
        }

        Map<String, CustomLevelStateStore.SkillLevelState> categoryStates =
                CustomLevelStateStore.snapshotCategory(ownerId, categoryId);

        int unlockedNeighborCount = 0;
        int unmetSimpleLevelCount = 0;

        for (String neighborId : neighborIds) {
            if (!sl$isUnlockedInCategory(neighborId)) {
                continue;
            }
            unlockedNeighborCount++;
            if (!sl$meetsPrerequisiteLevel(categoryId, neighborId, categoryStates.get(neighborId))) {
                unmetSimpleLevelCount++;
            }
        }

        // 解放済みの隣接ノードが1つもない場合はバニラ判定を尊重
        if (unlockedNeighborCount == 0) {
            Constants.LOG.debug(
                    "[SL] conn-gate skip(noUnlockedNeighbor): owner={} cat={} skill={} neighbors={}",
                    ownerId, categoryId, skillId, neighborIds
            );
            return originalState;
        }

        // 解放済み隣接のうち、SIMPLE_LEVEL の maxLevel 未達があるならロック
        if (unmetSimpleLevelCount > 0) {
            Constants.LOG.info(
                    "[SL] conn-gate LOCK: owner={} cat={} skill={} unlocked={} unmetSimple={} from={}",
                    ownerId,
                    categoryId,
                    skillId,
                    unlockedNeighborCount,
                    unmetSimpleLevelCount,
                    originalState
            );
            return Skill.State.LOCKED;
        }

        return originalState;
    }

    @Unique
    private boolean sl$meetsPrerequisiteLevel(
            String categoryId,
            String neighborId,
            CustomLevelStateStore.SkillLevelState state
    ) {
        SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, neighborId);
        if (meta.skillType() != SkillMetadataRegistry.SkillType.SIMPLE_LEVEL) {
            return true;
        }

        int maxLevel = meta.maxLevel();
        if (maxLevel <= 0) {
            return true;
        }

        if (state == null) {
            return false;
        }

        if (state.mode() == LevelMode.FINITE) {
            return state.level() >= maxLevel;
        }
        return true;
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
            Field f = sl$findField(this.getClass(), "unlockedSkills");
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
        if (category == null) {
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
    private String sl$resolveCategoryId(CategoryConfig category) {
        if (category != null) {
            try {
                Object id = sl$findZeroArgMethod(category.getClass(), "id").invoke(category);
                if (id != null) {
                    return id.toString();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        Object self = this;
        for (String methodName : new String[]{"getId", "id", "getCategoryId", "categoryId"}) {
            try {
                Object val = sl$findZeroArgMethod(self.getClass(), methodName).invoke(self);
                if (val != null) {
                    return val.toString();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        for (String fieldName : new String[]{"id", "categoryId", "category"}) {
            try {
                Field f = sl$findField(self.getClass(), fieldName);
                Object val = f.get(self);
                if (val != null) {
                    return val.toString();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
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
    private static Field sl$findField(Class<?> type, String name) throws NoSuchFieldException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Field f = current.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchFieldException(type.getName() + "#" + name);
    }
}