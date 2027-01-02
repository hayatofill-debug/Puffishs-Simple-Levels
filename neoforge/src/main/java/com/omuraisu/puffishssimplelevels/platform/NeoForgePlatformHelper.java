package com.omuraisu.puffishssimplelevels.platform;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.neoforge.NeoForgeRefundHooks;
import com.omuraisu.puffishssimplelevels.neoforge.PlayerDataOwnerRegistry;
import com.omuraisu.puffishssimplelevels.platform.services.IPlatformHelper;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLLoader;
import net.puffish.skillsmod.config.CategoryConfig;
import net.puffish.skillsmod.server.data.CategoryData;
import net.puffish.skillsmod.server.data.PlayerData;

public class NeoForgePlatformHelper implements IPlatformHelper {

    private static final Identifier REFUND_SOURCE =
            Identifier.fromNamespaceAndPath(Constants.MOD_ID, "refund");

    @Override
    public String getPlatformName() {
        return "NeoForge";
    }

    @Override
    public boolean isModLoaded(String modId) {
        return ModList.get().isLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {
        return !FMLLoader.getCurrent().isProduction();
    }

    @Override
    public boolean isSkillModLoaded() {
        return isModLoaded("puffish_skills");
    }

    @Override
    public void applyResetRefundDelta(Object player, String categoryId, int delta) {
        Constants.LOG.info(
                "[SL] refund delta enter: player={} cat={} delta={}",
                player instanceof ServerPlayer sp ? sp.getUUID() : player,
                categoryId,
                delta
        );
        if (!isSkillModLoaded() || !(player instanceof ServerPlayer serverPlayer)) {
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
                return;
            }

            PlayerData playerData = resolvePlayerData(skillsMod, serverPlayer);
            if (playerData == null) {
                return;
            }

            // PlayerData と UUID を紐づけてから CategoryData を生成・取得する
            PlayerDataOwnerRegistry.bind(playerData, serverPlayer.getUUID());
            CategoryData categoryData = playerData.getOrCreateCategoryData(category);

            if (delta == 0) {
                return;
            }

            int current = categoryData.getPoints(REFUND_SOURCE);
            int updated = Math.max(0, current + delta);
            categoryData.setPoints(REFUND_SOURCE, updated);

            // 可能なら SkillsMod 側の syncPoints / PointsUpdateOutPacket 送信を呼ぶ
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
        NeoForgeRefundHooks.syncCategoryFromServer(serverPlayer, categoryId);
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
        try {
            Method m = skillsMod.getClass().getDeclaredMethod(
                    "syncPoints",
                    ServerPlayer.class,
                    CategoryConfig.class,
                    CategoryData.class
            );
            m.setAccessible(true);
            m.invoke(skillsMod, player, category, categoryData);
        } catch (ReflectiveOperationException ignored) {
            // MixinSkillsModReset 側で同期している場合はそちらに任せる
        }
    }

    private static Method findMethod(Class<?> type, String name, Class<?> paramType) throws NoSuchMethodException {
        Objects.requireNonNull(type, "type");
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
        throw new NoSuchMethodException(type.getName() + "#" + name);
    }
}