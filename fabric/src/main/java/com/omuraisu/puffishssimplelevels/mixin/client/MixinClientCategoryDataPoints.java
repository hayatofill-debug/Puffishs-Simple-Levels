package com.omuraisu.puffishssimplelevels.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import com.omuraisu.puffishssimplelevels.client.ClientMixinReflectionHelper;
import net.minecraft.client.Minecraft;
import net.puffish.skillsmod.api.Skill;
import net.puffish.skillsmod.client.config.skill.ClientSkillConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Mixin(targets = "net.puffish.skillsmod.client.data.ClientCategoryData")
public abstract class MixinClientCategoryDataPoints {

    @Inject(method = "getPointsLeft", at = @At("RETURN"), cancellable = true, remap = false)
    private void sl$useSyncedPointsLeft(CallbackInfoReturnable<Integer> cir) {
        if (Minecraft.getInstance().level == null) {
            return;
        }
        String categoryId = sl$resolveCategoryId();
        if (ClientLevelSyncCache.hasCategory(categoryId)) {
            cir.setReturnValue(ClientLevelSyncCache.getCategory(categoryId).pointsLeft());
        }
    }

    @ModifyReturnValue(method = "getSkillState", at = @At("RETURN"), remap = false)
    private Skill.State sl$gateClientSkillState(Skill.State original, ClientSkillConfig skill) {
        if (Minecraft.getInstance().level == null || original == null || skill == null) {
            return original;
        }
        if (original != Skill.State.AVAILABLE && original != Skill.State.AFFORDABLE) {
            return original;
        }
        if (sl$isRootSkill(skill)) {
            return original;
        }

        Object categoryCfg = sl$resolveConfig();
        String categoryId = sl$resolveCategoryId(categoryCfg);
        ClientLevelSyncCache.CategorySyncSnapshot snapshot = ClientLevelSyncCache.getCategory(categoryId);
        Map<String, ClientLevelSyncCache.SkillSyncEntry> syncedSkills =
                snapshot != null ? snapshot.skills() : Map.of();

        String skillId = skill.id();
        if (skillId == null) {
            return original;
        }

        Collection<String> neighborIds = sl$resolvePrerequisiteNeighbors(categoryCfg, skillId);
        if (neighborIds.isEmpty()) {
            return original;
        }

        boolean hasUnlockedNeighbor = false;
        boolean hasUnmetSimpleLevel = false;

        for (String neighborId : neighborIds) {
            ClientLevelSyncCache.SkillSyncEntry entry = syncedSkills.get(neighborId);
            boolean unlockedInClient = sl$isClientSkillUnlocked(neighborId);
            int level = entry != null ? entry.level() : 0;
            int maxLevel = entry != null ? entry.maxLevel() : 0;

            if (level <= 0 && !unlockedInClient) {
                continue;
            }
            hasUnlockedNeighbor = true;

            if (maxLevel > 0 && level < maxLevel) {
                hasUnmetSimpleLevel = true;
                break;
            }
        }

        if (hasUnlockedNeighbor && hasUnmetSimpleLevel) {
            Constants.LOG.debug(
                    "[SL] client-gate LOCK: cat={} skill={} from={}",
                    categoryId, skillId, original
            );
            return Skill.State.LOCKED;
        }
        return original;
    }

    @Unique
    private boolean sl$isClientSkillUnlocked(String skillId) {
        try {
            Method m = ClientMixinReflectionHelper.findMethod(this.getClass(), "getUnlockedSkillIds");
            Object val = m.invoke(this);
            if (val instanceof Collection<?> col) {
                return col.contains(skillId);
            }
        } catch (ReflectiveOperationException ignored) {
        }
        try {
            Field f = ClientMixinReflectionHelper.findField(this.getClass(), "unlockedSkills");
            Object val = f.get(this);
            if (val instanceof Collection<?> col) {
                return col.contains(skillId);
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return false;
    }

    @Unique
    private boolean sl$isRootSkill(ClientSkillConfig skill) {
        try {
            Method m = ClientMixinReflectionHelper.findMethod(skill.getClass(), "isRoot");
            Object val = m.invoke(skill);
            return val instanceof Boolean b && b;
        } catch (ReflectiveOperationException ignored) {
            return false;
        }
    }

    @Unique
    private Collection<String> sl$resolvePrerequisiteNeighbors(Object categoryCfg, String skillId) {
        if (categoryCfg == null || skillId == null) {
            return List.of();
        }
        try {
            Method revMethod = ClientMixinReflectionHelper.findMethod(
                    categoryCfg.getClass(), "skillNormalNeighborsReversed"
            );
            Object revMap = revMethod.invoke(categoryCfg);
            if (revMap instanceof Map<?, ?> map) {
                Object raw = map.get(skillId);
                if (raw instanceof Collection<?> col) {
                    return col.stream()
                            .filter(String.class::isInstance)
                            .map(String.class::cast)
                            .toList();
                }
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return sl$resolveNormalNeighbors(categoryCfg, skillId);
    }

    @Unique
    private Collection<String> sl$resolveNormalNeighbors(Object categoryCfg, String skillId) {
        if (categoryCfg == null || skillId == null) {
            return List.of();
        }
        try {
            Method connectionsMethod = ClientMixinReflectionHelper.findMethod(categoryCfg.getClass(), "connections");
            Object connections = connectionsMethod.invoke(categoryCfg);
            Method normalMethod = ClientMixinReflectionHelper.findMethod(connections.getClass(), "normal");
            Object normal = normalMethod.invoke(connections);
            Method getNeighborsFor = normal.getClass().getMethod("getNeighborsFor", String.class);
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
    private String sl$resolveCategoryId(Object cfg) {
        if (cfg == null) {
            return null;
        }
        for (String methodName : new String[]{"id", "getId", "categoryId", "getCategoryId"}) {
            try {
                Method m = ClientMixinReflectionHelper.findMethod(cfg.getClass(), methodName);
                Object value = m.invoke(cfg);
                if (value != null) {
                    return value.toString();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }

        for (String fieldName : new String[]{"id", "categoryId"}) {
            try {
                Field f = ClientMixinReflectionHelper.findField(cfg.getClass(), fieldName);
                Object value = f.get(cfg);
                if (value != null) {
                    return value.toString();
                }
            } catch (ReflectiveOperationException ignored) {
            }
        }
        return null;
    }

    @Unique
    private String sl$resolveCategoryId() {
        return sl$resolveCategoryId(sl$resolveConfig());
    }

    @Unique
    private Object sl$resolveConfig() {
        Object self = this;
        try {
            Method getConfig = ClientMixinReflectionHelper.findMethod(self.getClass(), "getConfig");
            Object cfg = getConfig.invoke(self);
            if (cfg != null) {
                return cfg;
            }
        } catch (ReflectiveOperationException ignored) {
        }

        try {
            Field configField = ClientMixinReflectionHelper.findField(self.getClass(), "config");
            return configField.get(self);
        } catch (ReflectiveOperationException ignored) {
            return null;
        }
    }
}