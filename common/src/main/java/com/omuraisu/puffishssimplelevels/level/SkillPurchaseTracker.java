package com.omuraisu.puffishssimplelevels.level;

import com.omuraisu.puffishssimplelevels.Constants;
import java.util.Objects;
import java.util.UUID;

public final class SkillPurchaseTracker {

    private SkillPurchaseTracker() {}

    public static int recordSkillAcquired(
            UUID playerId,
            String categoryId,
            String entryId,
            int fallbackSpentPoints
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(entryId, "entryId");

        SkillMetadataRegistry.SkillMeta meta = SkillMetadataRegistry.getSkill(categoryId, entryId);
        RefundCalculator.LevelMode mode = meta.refundMode().toLevelMode();

        int spentPoints = resolveSpentPoints(meta.cost(), fallbackSpentPoints, mode);

        int nextLevel;
        if (meta.skillType() == SkillMetadataRegistry.SkillType.REPEATABLE) {
            nextLevel = CustomLevelStateStore.incrementRepeatable(
                    playerId,
                    categoryId,
                    entryId,
                    spentPoints
            );
        } else {
            int effectiveMaxLevel = (meta.skillType() == SkillMetadataRegistry.SkillType.SINGLE)
                    ? 1
                    : meta.maxLevel();
            nextLevel = CustomLevelStateStore.incrementLevel(
                    playerId,
                    categoryId,
                    entryId,
                    mode,
                    effectiveMaxLevel,
                    spentPoints
            );
        }

        Constants.LOG.debug(
                "Recorded skill acquisition: player={}, category={}, skill={}, mode={}, level={}, spentPoints={}",
                playerId,
                categoryId,
                entryId,
                mode,
                nextLevel,
                spentPoints
        );
        return nextLevel;
    }

    @SuppressWarnings("unused")
    public static void recordSkillRemoved(
            UUID playerId,
            String categoryId,
            String entryId
    ) {
        if (playerId == null || categoryId == null || entryId == null) {
            return;
        }
        CustomLevelStateStore.removeEntry(playerId, categoryId, entryId);
    }

    private static int resolveSpentPoints(
            int metadataCost,
            int fallbackSpentPoints,
            RefundCalculator.LevelMode mode
    ) {
        // 返金なし（INFINITY）でも消費は記録する。返らないのはリセット時のみ。
        if (fallbackSpentPoints > 0) {
            return fallbackSpentPoints;
        }
        return Math.max(0, metadataCost);
    }
}