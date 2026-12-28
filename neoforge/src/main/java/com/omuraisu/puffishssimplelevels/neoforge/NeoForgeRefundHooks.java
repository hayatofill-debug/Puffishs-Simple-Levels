package com.omuraisu.puffishssimplelevels.neoforge;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import com.omuraisu.puffishssimplelevels.level.RefundHooks;
import com.omuraisu.puffishssimplelevels.level.SkillMetadataRegistry;
import com.omuraisu.puffishssimplelevels.network.SimpleLevelNetwork;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.puffish.skillsmod.SkillsMod;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import net.puffish.skillsmod.server.data.PlayerData;

public final class NeoForgeRefundHooks {

    private static final AtomicBoolean SKILL_UNLOCK_REGISTERED = new AtomicBoolean(false);

    public void registerSkillUnlockListener() {
        ensureSkillUnlockListenerRegistered();
    }

    private static void ensureSkillUnlockListenerRegistered() {
        if (!SKILL_UNLOCK_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        SkillsMod.SKILL_UNLOCK.register((player, categoryId, skillId) -> {
            if (player == null || categoryId == null || skillId == null) {
                return;
            }
            bindPlayerOwner(player);
            RefundHooks.onSkillAcquired(player, categoryId.toString(), skillId, 0);
            syncCategoryFromServer(player, categoryId.toString());
        });
    }

    @SubscribeEvent
    public void onAddReloadListener(AddServerReloadListenersEvent event) {
        ResourceLocation listenerId = ResourceLocation.fromNamespaceAndPath(
                Constants.MOD_ID,
                "refund_hooks_reload"
        );
        event.addListener(
                listenerId,
                (ResourceManagerReloadListener) RefundHooks::onDatapackReload
        );
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        ensureSkillUnlockListenerRegistered();
        if (event.getEntity() instanceof ServerPlayer player) {
            bindPlayerOwner(player);
            RefundHooks.onPlayerJoin(player);
            syncAllKnownCategoriesOnLogin(player);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Constants.LOG.info("[SL] hook fired: loggedOut uuid={}", player.getUUID());
            RefundHooks.onPlayerDisconnect(player);
        }
    }

    @SubscribeEvent
    public void onLevelSave(LevelEvent.Save event) {
        Constants.LOG.info("[SL] hook fired: levelSave level={}", event.getLevel());
        if (event.getLevel() instanceof ServerLevel serverLevel) {
            RefundHooks.onServerSave(serverLevel.getServer());
        }
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        var server = event.getServer();
        Constants.LOG.info("[SL] hook fired: serverStopping players={}", server.getPlayerCount());
        RefundHooks.onServerStopping(server);
    }

    private static void syncAllKnownCategoriesOnLogin(ServerPlayer player) {
        try {
            Object instance = resolveSkillsModInstance();
            if (instance == null) {
                return;
            }
            Method getPlayerData = findGetPlayerDataMethod(instance.getClass());
            Object rawData = getPlayerData.invoke(instance, player);
            if (!(rawData instanceof PlayerData playerData)) {
                return;
            }
            Field categoriesField = PlayerData.class.getDeclaredField("categories");
            categoriesField.setAccessible(true);
            Object raw = categoriesField.get(playerData);
            if (!(raw instanceof Map<?, ?> map) || map.isEmpty()) {
                return;
            }
            for (Object key : map.keySet()) {
                if (key != null) {
                    syncCategoryFromServer(player, key.toString());
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            Constants.LOG.debug("Failed initial category sync for {}", player.getUUID(), e);
        }
    }

    public static void syncCategoryFromServer(ServerPlayer player, String categoryId) {
        if (player == null || categoryId == null) {
            return;
        }
        Map<String, CustomLevelStateStore.SkillLevelState> states =
                CustomLevelStateStore.snapshotCategory(player.getUUID(), categoryId);

        int storeSpent = states.values().stream()
                .mapToInt(s -> Math.max(0, s.spentPoints()))
                .sum();

        CategoryPointsSnapshot snapshot = resolveCategoryPoints(player, categoryId, storeSpent);
        Map<String, Integer> maxLevelsBySkill = buildMaxLevelsMap(categoryId);

        SimpleLevelNetwork.sendCategorySync(
                player,
                categoryId,
                snapshot.totalPoints(),
                snapshot.spentPoints(),
                snapshot.pointsLeft(),
                maxLevelsBySkill
        );
    }

    private static Map<String, Integer> buildMaxLevelsMap(String categoryId) {
        Map<String, Integer> result = new LinkedHashMap<>();
        SkillMetadataRegistry.CategoryMeta meta = SkillMetadataRegistry.getCategory(categoryId);
        if (meta == null) {
            return result;
        }
        for (Map.Entry<String, String> entry : meta.nodeToDefinition().entrySet()) {
            String nodeId = entry.getKey();
            String defId = entry.getValue();
            SkillMetadataRegistry.SkillMeta skillMeta = meta.skills().get(defId);
            if (skillMeta != null) {
                result.put(nodeId, skillMeta.maxLevel());
            }
        }
        return result;
    }

    private record CategoryPointsSnapshot(int totalPoints, int spentPoints, int pointsLeft) {}

    private static CategoryPointsSnapshot resolveCategoryPoints(
            ServerPlayer player,
            String categoryId,
            int fallbackSpent
    ) {
        try {
            Object instance = resolveSkillsModInstance();
            if (instance == null) {
                return new CategoryPointsSnapshot(0, fallbackSpent, 0);
            }
            Method getPlayerData = findGetPlayerDataMethod(instance.getClass());
            Object rawData = getPlayerData.invoke(instance, player);
            if (!(rawData instanceof PlayerData playerData)) {
                return new CategoryPointsSnapshot(0, fallbackSpent, 0);
            }

            CategoryData categoryData = resolveCategoryDataFromMap(playerData, categoryId);
            if (categoryData == null) {
                return new CategoryPointsSnapshot(0, fallbackSpent, 0);
            }

            int totalPoints = Math.max(0, categoryData.getPointsTotal());
            CategoryConfig categoryConfig = resolveCategoryConfig(instance, categoryId);

            int spentPoints;
            int pointsLeft;
            if (categoryConfig != null) {
                spentPoints = Math.max(0, categoryData.getSpentPoints(categoryConfig));
                pointsLeft = Math.max(0, categoryData.getPointsLeft(categoryConfig));
            } else {
                Set<String> unlocked = categoryData.getUnlockedSkillIds();
                int unlockedCount = unlocked != null ? unlocked.size() : 0;
                spentPoints = fallbackSpent > 0 ? fallbackSpent : unlockedCount;
                pointsLeft = Math.max(0, totalPoints - spentPoints);
            }

            return new CategoryPointsSnapshot(totalPoints, spentPoints, pointsLeft);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Constants.LOG.debug(
                    "Failed to resolve category points for player={} cat={}",
                    player.getUUID(),
                    categoryId,
                    e
            );
            return new CategoryPointsSnapshot(0, fallbackSpent, 0);
        }
    }

    private static CategoryData resolveCategoryDataFromMap(PlayerData playerData, String categoryId) {
        ResourceLocation targetId = ResourceLocation.tryParse(categoryId);
        try {
            Field categoriesField = PlayerData.class.getDeclaredField("categories");
            categoriesField.setAccessible(true);
            Object raw = categoriesField.get(playerData);
            if (!(raw instanceof Map<?, ?> map)) {
                return null;
            }
            if (targetId != null) {
                Object direct = map.get(targetId);
                if (direct instanceof CategoryData cd) {
                    return cd;
                }
            }
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (entry.getKey() != null
                        && categoryId.equals(entry.getKey().toString())
                        && entry.getValue() instanceof CategoryData cd) {
                    return cd;
                }
            }
        } catch (ReflectiveOperationException e) {
            Constants.LOG.debug("Failed to read PlayerData#categories", e);
        }
        return null;
    }

    private static CategoryConfig resolveCategoryConfig(Object skillsModInstance, String categoryId) {
        ResourceLocation targetId = ResourceLocation.tryParse(categoryId);
        if (targetId == null) {
            return null;
        }
        for (String methodName : new String[]{"getCategoryConfig", "getCategory", "categoryConfig"}) {
            for (Class<?>[] params : new Class<?>[][]{
                    new Class<?>[]{ResourceLocation.class},
                    new Class<?>[]{String.class}
            }) {
                try {
                    Method m = findMethod(skillsModInstance.getClass(), methodName, params);
                    Object arg = params[0] == ResourceLocation.class ? targetId : categoryId;
                    Object result = m.invoke(skillsModInstance, arg);
                    if (result instanceof CategoryConfig cfg) {
                        return cfg;
                    }
                } catch (ReflectiveOperationException ignored) {
                }
            }
        }
        return null;
    }

    private static Method findMethod(Class<?> type, String name, Class<?>[] params)
            throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException((type != null ? type.getName() : "null") + "#" + name);
    }

    private static void bindPlayerOwner(ServerPlayer player) {
        try {
            Object instance = resolveSkillsModInstance();
            if (instance == null) {
                return;
            }
            Method getPlayerData = findGetPlayerDataMethod(instance.getClass());
            Object data = getPlayerData.invoke(instance, player);
            if (data instanceof PlayerData playerData) {
                PlayerDataOwnerRegistry.bind(playerData, player.getUUID());
            }
        } catch (ReflectiveOperationException e) {
            Constants.LOG.debug("Failed to bind PlayerData owner for {}", player.getUUID(), e);
        }
    }

    private static Object resolveSkillsModInstance() throws ReflectiveOperationException {
        for (String methodName : new String[]{"getInstance", "instance"}) {
            try {
                Method m = SkillsMod.class.getDeclaredMethod(methodName);
                m.setAccessible(true);
                return m.invoke(null);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Method findGetPlayerDataMethod(Class<?> type) throws NoSuchMethodException {
        Objects.requireNonNull(type, "type");
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod("getPlayerData", ServerPlayer.class);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException(type.getName() + "#getPlayerData");
    }
}