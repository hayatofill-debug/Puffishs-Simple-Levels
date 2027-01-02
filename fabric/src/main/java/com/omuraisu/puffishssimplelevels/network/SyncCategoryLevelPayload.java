package com.omuraisu.puffishssimplelevels.network;

import com.omuraisu.puffishssimplelevels.Constants;
import com.omuraisu.puffishssimplelevels.client.ClientLevelSyncCache;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.NonNull;

public record SyncCategoryLevelPayload(
        String categoryId,
        int totalPoints,
        int spentPoints,
        int pointsLeft,
        Map<String, ClientLevelSyncCache.SkillSyncEntry> skills
) implements CustomPacketPayload {

    public static final Type<SyncCategoryLevelPayload> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(Constants.MOD_ID, "sync_category_levels"));

    public static final StreamCodec<FriendlyByteBuf, SyncCategoryLevelPayload> STREAM_CODEC =
            StreamCodec.of(SyncCategoryLevelPayload::write, SyncCategoryLevelPayload::read);

    private static void write(FriendlyByteBuf buf, SyncCategoryLevelPayload payload) {
        buf.writeUtf(payload.categoryId);
        buf.writeVarInt(payload.totalPoints);
        buf.writeVarInt(payload.spentPoints);
        buf.writeVarInt(payload.pointsLeft);
        buf.writeVarInt(payload.skills.size());
        for (Map.Entry<String, ClientLevelSyncCache.SkillSyncEntry> e : payload.skills.entrySet()) {
            buf.writeUtf(e.getKey());
            ClientLevelSyncCache.SkillSyncEntry entry = e.getValue();
            buf.writeVarInt(entry.level());
            buf.writeVarInt(entry.maxLevel());
            buf.writeVarInt(entry.spentPoints());
            buf.writeBoolean(entry.repeatable());
        }
    }

    private static SyncCategoryLevelPayload read(FriendlyByteBuf buf) {
        String categoryId = buf.readUtf();
        int totalPoints = buf.readVarInt();
        int spentPoints = buf.readVarInt();
        int pointsLeft = buf.readVarInt();
        int count = buf.readVarInt();
        Map<String, ClientLevelSyncCache.SkillSyncEntry> skills = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            String skillId = buf.readUtf();
            int level = buf.readVarInt();
            int maxLevel = buf.readVarInt();
            int spent = buf.readVarInt();
            boolean repeatable = buf.readBoolean();
            skills.put(skillId, new ClientLevelSyncCache.SkillSyncEntry(level, maxLevel, spent, repeatable));
        }
        return new SyncCategoryLevelPayload(categoryId, totalPoints, spentPoints, pointsLeft, skills);
    }

    @Override
    public @NonNull Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}