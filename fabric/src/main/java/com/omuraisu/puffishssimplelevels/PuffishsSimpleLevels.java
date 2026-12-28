package com.omuraisu.puffishssimplelevels;

import com.omuraisu.puffishssimplelevels.fabric.FabricRefundHooks;
import com.omuraisu.puffishssimplelevels.network.SimpleLevelNetwork;
import net.fabricmc.api.ModInitializer;

public class PuffishsSimpleLevels implements ModInitializer {

    @Override
    public void onInitialize() {
        Constants.LOG.info("Hello Fabric world!");

        SimpleLevelNetwork.registerPayloadTypes();

        CommonClass.init();

        FabricRefundHooks refundHooks = new FabricRefundHooks();
        refundHooks.registerSkillUnlockListener();
        refundHooks.registerEvents();
    }
}