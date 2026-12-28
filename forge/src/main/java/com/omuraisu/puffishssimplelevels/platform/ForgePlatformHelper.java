package com.omuraisu.puffishssimplelevels.platform;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.platform.services.IPlatformHelper;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLLoader;

public class ForgePlatformHelper implements IPlatformHelper {

    @Override
    public String getPlatformName() {

        return "Forge";
    }

    @Override
    public boolean isModLoaded(String modId) {

        return ModList.get().isLoaded(modId);
    }

    @Override
    public boolean isDevelopmentEnvironment() {

        return !FMLLoader.isProduction();
    }

    @Override
    public boolean isSkillModLoaded() {
        return isModLoaded("puffish_skills");
    }

    @Override
    public void applyResetRefundDelta(Object player, String categoryId, int delta) {
        if (delta == 0) {
            return;
        }
        // TODO: Pufferfish's Skills 1.21.3 のポイント加算/減算APIに接続する
        // （eraseCategory / eraseOnDeath 経路では呼ばないこと）
        Constants.LOG.debug("Pending reset refund delta: category={}, delta={}", categoryId, delta);
    }
}