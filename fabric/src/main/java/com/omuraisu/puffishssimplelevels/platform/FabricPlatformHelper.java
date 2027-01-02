package com.omuraisu.puffishssimplelevels.platform;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.network.SimpleLevelNetwork;
import com.omuraisu.puffishssimplelevels.platform.services.IPlatformHelper;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import net.puffish.skillsmod.server.data.PlayerData;

public class FabricPlatformHelper implements IPlatformHelper {

    private static final Identifier REFUND_SOURCE =
            Identifier.fromNamespaceAndPath(Constants.MOD_ID, "refund");

    @Override
    public String getPlatformName() {
        return "Fabric";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return FabricLoader.getInstance().isDevelopmentEnvironment();
    }

    @Override
    public boolean isSkillModLoaded() {
        return isModLoaded("puffish_skills");
    }

    @Override
    public void applyResetRefundDelta(Object player, String categoryId, int delta) {
        if (delta == 0 || !isSkillModLoaded() || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        Identifier categoryLoc = Identifier.tryParse(categoryId);
        if (categoryLoc == null) {
            Constants.LOG.warn("Invalid categoryId for refund delta: {}", categoryId);
            return;
        }

        try {
            Object skillsMod = resolveSkillsModInstance();
            if (skillsMod == null) {
                Constants.LOG.warn("Could not resolve SkillsMod server instance for refund delta");
                return;
            }

            CategoryConfig category = resolveCategory(skillsMod, categoryLoc).orElse(null);
            if (category == null) {
                Constants.LOG.warn("CategoryConfig not found for refund delta: {}", categoryId);
                return;
            }

            PlayerData playerData = resolvePlayerData(skillsMod, serverPlayer);
            if (playerData == null) {
                Constants.LOG.warn("PlayerData not found for refund delta: player={}", serverPlayer.getUUID());
                return;
            }

            CategoryData categoryData = playerData.getOrCreateCategoryData(category);
            int current = categoryData.getPoints(REFUND_SOURCE);
            int updated = Math.max(0, current + delta);
            categoryData.setPoints(REFUND_SOURCE, updated);

            invokeSyncPointsIfPresent(skillsMod, serverPlayer, category, categoryData);

            Constants.LOG.debug(
                    "Applied reset refund delta: player={}, category={}, delta={}, refundTotal={}",
                    serverPlayer.getUUID(),
                    categoryId,
                    delta,
                    updated
            );
        } catch (ReflectiveOperationException e) {
            Constants.LOG.error("Failed to apply reset refund delta for category={}", categoryId, e);
        }
    }

    @Override
    public void syncCategoryFromServer(Object player, String categoryId) {
        if (!isSkillModLoaded() || !(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        if (categoryId == null || categoryId.isBlank()) {
            return;
        }

        Identifier categoryLoc = Identifier.tryParse(categoryId);
        if (categoryLoc == null) {
            Constants.LOG.warn("Invalid categoryId for sync: {}", categoryId);
            return;
        }

        try {
            Object skillsMod = resolveSkillsModInstance();
            if (skillsMod == null) {
                Constants.LOG.warn("Could not resolve SkillsMod instance for sync: cat={}", categoryId);
                return;
            }

            CategoryConfig category = resolveCategory(skillsMod, categoryLoc).orElse(null);
            if (category == null) {
                return;
            }

            PlayerData playerData = resolvePlayerData(skillsMod, serverPlayer);
            if (playerData == null) {
                return;
            }

            CategoryData categoryData = playerData.getOrCreateCategoryData(category);
            invokeSyncPointsIfPresent(skillsMod, serverPlayer, category, categoryData);

            // 自前キャッシュ (ClientLevelSyncCache) 側も最新値へ同期する
            int spentPoints = invokeIntMethodIfPresent(categoryData, "getSpentPoints", category, 0);
            int totalPoints = resolveTotalPoints(categoryData, category, spentPoints);
            int pointsLeft = invokeIntMethodIfPresent(
                    categoryData,
                    "getPointsLeft",
                    category,
                    Math.max(0, totalPoints - spentPoints)
            );

            // resetSkills の TAIL 時点での本体側パケット競合を避けるため 1tick 後に送信
            @SuppressWarnings("resource")
            var server = serverPlayer.level().getServer();
            if (server != null) {
                server.execute(() -> SimpleLevelNetwork.sendCategorySync(
                        serverPlayer,
                        categoryId,
                        totalPoints,
                        spentPoints,
                        pointsLeft,
                        Map.of()
                ));
            } else {
                SimpleLevelNetwork.sendCategorySync(
                        serverPlayer,
                        categoryId,
                        totalPoints,
                        spentPoints,
                        pointsLeft,
                        Map.of()
                );
            }
        } catch (ReflectiveOperationException e) {
            Constants.LOG.warn(
                    "[SL] Fabric syncCategoryFromServer failed: player={} cat={}",
                    serverPlayer.getUUID(),
                    categoryLoc,
                    e
            );
        }
    }

    private static int resolveTotalPoints(CategoryData categoryData, CategoryConfig category, int spentPoints) {
        int total = invokeIntMethodIfPresent(categoryData, "getTotalPoints", category, -1);
        if (total >= 0) {
            return total;
        }
        int refundPoints = Math.max(0, categoryData.getPoints(REFUND_SOURCE));
        return Math.max(refundPoints, spentPoints);
    }

    private static int invokeIntMethodIfPresent(
            Object target,
            String methodName,
            CategoryConfig category,
            int fallback
    ) {
        if (target == null) {
            return fallback;
        }
        try {
            Method m = findMethod(target.getClass(), methodName, CategoryConfig.class);
            Object val = m.invoke(target, category);
            if (val instanceof Integer i) {
                return i;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        try {
            Method m = target.getClass().getMethod(methodName);
            Object val = m.invoke(target);
            if (val instanceof Integer i) {
                return i;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
        return fallback;
    }


    @Override
    public void scheduleRepeatableRelock(Object player, String categoryId, String skillId) {
        if (!isSkillModLoaded() || !(player instanceof ServerPlayer serverPlayer)
                || categoryId == null || skillId == null) {
            return;
        }
        Identifier categoryLoc = Identifier.tryParse(categoryId);
        if (categoryLoc == null) {
            Constants.LOG.warn("Invalid categoryId for repeatable relock: {}", categoryId);
            return;
        }
        @SuppressWarnings("resource")
        var server = serverPlayer.level().getServer();
        if (server == null) {
            return;
        }
        // 解放処理と即時リワードの完了後に、そのノードだけを再ロックする。
        server.execute(() -> {
            try {
                Object skillsMod = resolveSkillsModInstance();
                if (skillsMod == null) {
                    Constants.LOG.warn("Could not resolve SkillsMod instance for repeatable relock");
                    return;
                }
                Method lockSkill = skillsMod.getClass().getMethod(
                        "lockSkill",
                        ServerPlayer.class,
                        Identifier.class,
                        String.class
                );
                lockSkill.invoke(skillsMod, serverPlayer, categoryLoc, skillId);
                syncCategoryFromServer(serverPlayer, categoryId);
            } catch (ReflectiveOperationException | RuntimeException e) {
                Constants.LOG.error(
                        "Failed to relock repeatable skill: category={}, skill={}",
                        categoryId,
                        skillId,
                        e
                );
            }
        });
    }

    private static Object resolveSkillsModInstance() throws ReflectiveOperationException {
        Class<?> clazz = Class.forName("net.puffish.skillsmod.SkillsMod");
        for (String methodName : new String[]{"getInstance", "instance"}) {
            try {
                Method m = clazz.getDeclaredMethod(methodName);
                m.setAccessible(true);
                return m.invoke(null);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static Optional<CategoryConfig> resolveCategory(Object skillsMod, Identifier categoryLoc)
            throws ReflectiveOperationException {
        Method m = findMethod(skillsMod.getClass(), "getCategory", Identifier.class);
        Object res = m.invoke(skillsMod, categoryLoc);
        if (res instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof CategoryConfig cfg) {
            return Optional.of(cfg);
        }
        return Optional.empty();
    }

    private static PlayerData resolvePlayerData(Object skillsMod, ServerPlayer serverPlayer)
            throws ReflectiveOperationException {
        Method m = findMethod(skillsMod.getClass(), "getPlayerData", ServerPlayer.class);
        Object res = m.invoke(skillsMod, serverPlayer);
        return res instanceof PlayerData pd ? pd : null;
    }

    private static void invokeSyncPointsIfPresent(
            Object skillsMod,
            ServerPlayer player,
            CategoryConfig category,
            CategoryData categoryData
    ) {
        Class<?> current = skillsMod.getClass();
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod(
                        "syncPoints",
                        ServerPlayer.class,
                        CategoryConfig.class,
                        CategoryData.class
                );
                m.setAccessible(true);
                m.invoke(skillsMod, player, category, categoryData);
                return;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            } catch (ReflectiveOperationException e) {
                Constants.LOG.debug("Failed to invoke syncPoints on Fabric", e);
                return;
            }
        }
    }

    private static Method findMethod(Class<?> type, String name, Class<?> paramType) throws NoSuchMethodException {
        Class<?> current = type;
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod(name, paramType);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        throw new NoSuchMethodException((type != null ? type.getName() : "null") + "#" + name);
    }
}