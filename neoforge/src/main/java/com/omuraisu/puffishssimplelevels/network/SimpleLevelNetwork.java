package com.omuraisu.puffishssimplelevels.network;

import com.mojang.logging.LogUtils;
import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import com.omuraisu.puffishssimplelevels.client.ClientSyncMirror;
import com.omuraisu.puffishssimplelevels.level.CustomLevelStateStore;
import com.omuraisu.puffishssimplelevels.level.SkillMetadataRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;

public final class SimpleLevelNetwork {

    private static final Logger LOGGER = LogUtils.getLogger();

    private SimpleLevelNetwork() {}

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToClient(
                SyncCategoryLevelPayload.TYPE,
                SyncCategoryLevelPayload.STREAM_CODEC,
                SimpleLevelNetwork::handleOnClient
        );
    }

    private static void handleOnClient(SyncCategoryLevelPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> ClientPayloadHandler.applyCategorySync(payload));
    }

    public static void sendCategorySync(
            ServerPlayer player,
            String categoryId,
            int totalPoints,
            int spentPoints,
            int pointsLeft,
            Map<String, Integer> maxLevelsBySkill
    ) {
        if (player == null || categoryId == null) {
            return;
        }
        Map<String, CustomLevelStateStore.SkillLevelState> states =
                CustomLevelStateStore.snapshotCategory(player.getUUID(), categoryId);

        SkillMetadataRegistry.CategoryMeta categoryMeta = SkillMetadataRegistry.getCategory(categoryId);
        Map<String, ClientLevelSyncCache.SkillSyncEntry> entries = new LinkedHashMap<>();

        if (categoryMeta != null) {
            for (Map.Entry<String, String> nodeEntry : categoryMeta.nodeToDefinition().entrySet()) {
                String nodeId = nodeEntry.getKey();
                String defId = nodeEntry.getValue();
                SkillMetadataRegistry.SkillMeta meta = categoryMeta.skills().get(defId);
                if (meta != null && (meta.skillType() == SkillMetadataRegistry.SkillType.SIMPLE_LEVEL
                            || meta.skillType() == SkillMetadataRegistry.SkillType.REPEATABLE)) {
                    int maxLevel = (maxLevelsBySkill != null && maxLevelsBySkill.containsKey(nodeId))
                            ? maxLevelsBySkill.get(nodeId)
                            : meta.maxLevel();
                    entries.put(nodeId, new ClientLevelSyncCache.SkillSyncEntry(
                            0,
                            maxLevel,
                            0,
                            meta.skillType() == SkillMetadataRegistry.SkillType.REPEATABLE
                    ));
                }
            }
            LOGGER.info(
                    "[SL] sync tx keysSample cat={} sample={}",
                    categoryId,
                    entries.keySet().stream().limit(8).toList()
            );
        }

        for (Map.Entry<String, CustomLevelStateStore.SkillLevelState> e : states.entrySet()) {
            String skillId = e.getKey();
            CustomLevelStateStore.SkillLevelState st = e.getValue();
            int maxLevel;
            if (maxLevelsBySkill != null && maxLevelsBySkill.containsKey(skillId)) {
                maxLevel = maxLevelsBySkill.get(skillId);
            } else {
                SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, skillId);
                maxLevel = meta != null ? meta.maxLevel() : 0;
            }
            entries.put(skillId, new ClientLevelSyncCache.SkillSyncEntry(
                    st.level(),
                    maxLevel,
                    st.spentPoints(),
                    st.repeatable()
            ));
        }

        SyncCategoryLevelPayload payload = new SyncCategoryLevelPayload(
                categoryId,
                totalPoints,
                spentPoints,
                pointsLeft,
                entries
        );

        if (!player.connection.hasChannel(SyncCategoryLevelPayload.TYPE)) {
            LOGGER.warn(
                    "[SL] skip sync tx cat={} player={} (channel not registered)",
                    categoryId,
                    player.getScoreboardName()
            );
            return;
        }

        LOGGER.info(
                "[SL] sync tx cat={} total={} spent={} left={} entries={}",
                categoryId,
                totalPoints,
                spentPoints,
                pointsLeft,
                entries.size()
        );

        PacketDistributor.sendToPlayer(player, payload);
    }

    private static final class ClientPayloadHandler {

        private ClientPayloadHandler() {}

        private static void applyCategorySync(SyncCategoryLevelPayload payload) {
            ClientLevelSyncCache.putCategory(
                    payload.categoryId(),
                    new ClientLevelSyncCache.CategorySyncSnapshot(
                            payload.totalPoints(),
                            payload.spentPoints(),
                            payload.pointsLeft(),
                            payload.skills()
                    )
            );
            ClientSyncMirror.mirrorToStore(payload);
            LOGGER.info(
                    "[SL] sync rx cat={} total={} spent={} left={} entries={}",
                    payload.categoryId(),
                    payload.totalPoints(),
                    payload.spentPoints(),
                    payload.pointsLeft(),
                    payload.skills().size()
            );
            if (LOGGER.isDebugEnabled() && !payload.skills().isEmpty()) {
                Map.Entry<String, ClientLevelSyncCache.SkillSyncEntry> first =
                        payload.skills().entrySet().iterator().next();
                LOGGER.debug(
                        "[SL] sync rx sample cat={} key={} entry={}",
                        payload.categoryId(),
                        first.getKey(),
                        first.getValue()
                );
            }
        }
    }
}