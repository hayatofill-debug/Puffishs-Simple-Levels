package com.omuraisu.puffishssimplelevels.neoforge;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.puffish.skillsmod.server.data.PlayerData;

public final class PlayerDataOwnerRegistry {

    private static final Map<PlayerData, UUID> OWNERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private PlayerDataOwnerRegistry() {}

    public static void bind(PlayerData playerData, UUID playerId) {
        if (playerData != null && playerId != null) {
            OWNERS.put(playerData, playerId);
        }
    }

    public static UUID get(PlayerData playerData) {
        return playerData == null ? null : OWNERS.get(playerData);
    }
}