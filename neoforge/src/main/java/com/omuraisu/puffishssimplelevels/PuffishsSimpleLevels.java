package com.omuraisu.puffishssimplelevels;

import com.omuraisu.puffishssimplelevels.neoforge.NeoForgeRefundHooks;
import com.omuraisu.puffishssimplelevels.network.SimpleLevelNetwork;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;

@Mod(Constants.MOD_ID)
public class PuffishsSimpleLevels {

    public PuffishsSimpleLevels(IEventBus eventBus) {
        Constants.LOG.info("Hello NeoForge world!");

        eventBus.addListener(SimpleLevelNetwork::onRegisterPayloads);

        CommonClass.init();

        NeoForgeRefundHooks refundHooks = new NeoForgeRefundHooks();
        refundHooks.registerSkillUnlockListener();
        NeoForge.EVENT_BUS.register(refundHooks);

        if (FMLEnvironment.getDist() == Dist.CLIENT) {
            Constants.LOG.info("[SL] register client hooks");
        }
    }
}