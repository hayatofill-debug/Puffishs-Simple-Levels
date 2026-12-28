package com.omuraisu.puffishssimplelevels.client;

import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import com.omuraisu.puffishssimplelevels.level.RefundCalculator.LevelMode;
import com.omuraisu.puffishssimplelevels.network.SyncCategoryLevelPayload;
import net.minecraft.client.Minecraft;

import java.util.Map;
import java.util.UUID;

public final class ClientSyncMirror {

    private ClientSyncMirror() {}

    public static void mirrorToStore(SyncCategoryLevelPayload payload) {
        if (payload == null || payload.categoryId() == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        UUID playerId = mc.player.getUUID();
        String categoryId = payload.categoryId();

        CustomLevelStateStore.clearCategory(playerId, categoryId);
        Map<String, ClientLevelSyncCache.SkillSyncEntry> skills = payload.skills();
        if (skills == null || skills.isEmpty()) {
            return;
        }

        for (Map.Entry<String, ClientLevelSyncCache.SkillSyncEntry> e : skills.entrySet()) {
            ClientLevelSyncCache.SkillSyncEntry entry = e.getValue();
            if (entry == null) {
                continue;
            }
            LevelMode mode = entry.maxLevel() > 0 ? LevelMode.FINITE : LevelMode.INFINITY;
            CustomLevelStateStore.putState(
                    playerId,
                    categoryId,
                    e.getKey(),
                    mode,
                    entry.level(),
                    entry.spentPoints()
            );
        }
    }
}