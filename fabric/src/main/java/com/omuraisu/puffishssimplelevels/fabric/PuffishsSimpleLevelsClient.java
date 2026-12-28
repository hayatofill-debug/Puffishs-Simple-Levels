package com.omuraisu.puffishssimplelevels.fabric;

import com.omuraisu.puffishssimplelevels.network.SimpleLevelNetwork;
import net.fabricmc.api.ClientModInitializer;

public class PuffishsSimpleLevelsClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        SimpleLevelNetwork.registerClientReceivers();
    }
}