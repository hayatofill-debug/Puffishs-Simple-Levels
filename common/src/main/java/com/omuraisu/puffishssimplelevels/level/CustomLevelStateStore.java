package com.omuraisu.puffishssimplelevels.level;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CustomLevelStateStore {

    private record ScopeKey(UUID playerId, String categoryId) {}

    public record SkillLevelState(
            RefundCalculator.LevelMode mode,
            int level,
            int spentPoints
    ) {
        public SkillLevelState {
            Objects.requireNonNull(mode, "mode");
            level = Math.max(0, level);
            spentPoints = Math.max(0, spentPoints);
        }

        public RefundCalculator.LevelEntry toRefundEntry() {
            return new RefundCalculator.LevelEntry(mode, spentPoints);
        }
    }

    // ScopeKey -> (entryId -> SkillLevelState)
    private static final Map<ScopeKey, Map<String, SkillLevelState>> STATES =
            new ConcurrentHashMap<>();

    private CustomLevelStateStore() {}

    public static void putEntry(
            UUID playerId,
            String categoryId,
            String entryId,
            RefundCalculator.LevelMode mode,
            int spentPoints
    ) {
        putState(playerId, categoryId, entryId, mode, spentPoints > 0 ? 1 : 0, spentPoints);
    }

    public static void putState(
            UUID playerId,
            String categoryId,
            String entryId,
            RefundCalculator.LevelMode mode,
            int level,
            int spentPoints
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(mode, "mode");

        ScopeKey scope = new ScopeKey(playerId, categoryId);
        Map<String, SkillLevelState> entries =
                STATES.computeIfAbsent(scope, k -> new ConcurrentHashMap<>());
        entries.put(entryId, new SkillLevelState(mode, level, spentPoints));
    }

    public static int incrementLevel(
            UUID playerId,
            String categoryId,
            String entryId,
            RefundCalculator.LevelMode mode,
            int maxLevel,
            int addedSpentPoints
    ) {
        Objects.requireNonNull(playerId, "playerId");
        Objects.requireNonNull(categoryId, "categoryId");
        Objects.requireNonNull(entryId, "entryId");
        Objects.requireNonNull(mode, "mode");

        ScopeKey scope = new ScopeKey(playerId, categoryId);
        Map<String, SkillLevelState> entries =
                STATES.computeIfAbsent(scope, k -> new ConcurrentHashMap<>());

        SkillLevelState current = entries.get(entryId);
        int currentLevel = current != null ? current.level() : 0;
        int currentSpent = current != null ? current.spentPoints() : 0;

        int safeMax = Math.max(1, maxLevel);
        int nextLevel = currentLevel >= safeMax ? currentLevel : currentLevel + 1;
        long nextSpentLong = (long) currentSpent + Math.max(0, addedSpentPoints);
        int nextSpent = (int) Math.min(nextSpentLong, Integer.MAX_VALUE);

        entries.put(entryId, new SkillLevelState(mode, nextLevel, nextSpent));
        return nextLevel;
    }

    public static int getLevel(UUID playerId, String categoryId, String entryId) {
        if (playerId == null || categoryId == null || entryId == null) {
            return 0;
        }
        Map<String, SkillLevelState> entries = STATES.get(new ScopeKey(playerId, categoryId));
        if (entries == null) {
            return 0;
        }
        SkillLevelState state = entries.get(entryId);
        return state != null ? state.level() : 0;
    }

    public static void removeEntry(UUID playerId, String categoryId, String entryId) {
        if (playerId == null || categoryId == null || entryId == null) {
            return;
        }
        ScopeKey scope = new ScopeKey(playerId, categoryId);
        Map<String, SkillLevelState> entries = STATES.get(scope);
        if (entries == null) {
            return;
        }
        entries.remove(entryId);
        if (entries.isEmpty()) {
            STATES.remove(scope);
        }
    }

    public static List<RefundCalculator.LevelEntry> getEntries(UUID playerId, String categoryId) {
        if (playerId == null || categoryId == null) {
            return List.of();
        }
        Map<String, SkillLevelState> entries = STATES.get(new ScopeKey(playerId, categoryId));
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        return entries.values().stream().map(SkillLevelState::toRefundEntry).toList();
    }

    /**
     * リセット前の消費ポイント上限を考慮した期待返金額を計算する。
     * ストアにエントリが無い場合は spentBefore を返す（暫定互換）。
     */
    public static int computeExpectedRefund(UUID playerId, String categoryId, int spentBefore) {
        int safeSpentBefore = Math.max(0, spentBefore);
        List<RefundCalculator.LevelEntry> entries = getEntries(playerId, categoryId);
        if (entries.isEmpty()) {
            return safeSpentBefore;
        }
        int calculated = RefundCalculator.computeExpectedRefund(entries);
        return Math.clamp(calculated, 0, safeSpentBefore);
    }

    public static void clearCategory(UUID playerId, String categoryId) {
        if (playerId == null || categoryId == null) {
            return;
        }
        STATES.remove(new ScopeKey(playerId, categoryId));
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        STATES.keySet().removeIf(key -> key.playerId().equals(playerId));
    }

    public static Map<String, SkillLevelState> snapshotCategory(UUID playerId, String categoryId) {
        if (playerId == null || categoryId == null) {
            return Collections.emptyMap();
        }
        Map<String, SkillLevelState> entries = STATES.get(new ScopeKey(playerId, categoryId));
        return entries == null ? Collections.emptyMap() : Map.copyOf(entries);
    }

    /**
     * 永続化用: 特定プレイヤーの全カテゴリ状態を categoryId -> (entryId -> SkillLevelState) で取り出す。
     */
    public static Map<String, Map<String, SkillLevelState>> exportPlayer(UUID playerId) {
        if (playerId == null) {
            return Map.of();
        }
        Map<String, Map<String, SkillLevelState>> out = new LinkedHashMap<>();
        for (Map.Entry<ScopeKey, Map<String, SkillLevelState>> e : STATES.entrySet()) {
            if (e.getKey().playerId().equals(playerId) && !e.getValue().isEmpty()) {
                out.put(e.getKey().categoryId(), Map.copyOf(e.getValue()));
            }
        }
        return out;
    }

    /**
     * 永続化復元用: プレイヤーの状態を丸ごと差し替える。
     */
    public static void importPlayer(UUID playerId, Map<String, Map<String, SkillLevelState>> data) {
        if (playerId == null) {
            return;
        }
        clearPlayer(playerId);
        if (data == null || data.isEmpty()) {
            return;
        }
        for (Map.Entry<String, Map<String, SkillLevelState>> catEntry : data.entrySet()) {
            String categoryId = catEntry.getKey();
            Map<String, SkillLevelState> entries = catEntry.getValue();
            if (categoryId == null || entries == null || entries.isEmpty()) {
                continue;
            }
            for (Map.Entry<String, SkillLevelState> item : entries.entrySet()) {
                SkillLevelState state = item.getValue();
                if (state != null) {
                    putState(
                            playerId,
                            categoryId,
                            item.getKey(),
                            state.mode(),
                            state.level(),
                            state.spentPoints()
                    );
                }
            }
        }
    }
    public static int getExtraSpentPoints(
            UUID playerId,
            String categoryId,
            java.util.function.ToIntFunction<String> baseCostResolver
    ) {
        if (playerId == null || categoryId == null || baseCostResolver == null) {
            return 0;
        }
        Map<String, SkillLevelState> entries = STATES.get(new ScopeKey(playerId, categoryId));
        if (entries == null || entries.isEmpty()) {
            return 0;
        }

        long extraTotal = 0;
        for (Map.Entry<String, SkillLevelState> entry : entries.entrySet()) {
            SkillLevelState state = entry.getValue();
            if (state == null || state.level() <= 0) {
                continue;
            }
            int baseCost = Math.max(0, baseCostResolver.applyAsInt(entry.getKey()));
            long extra = Math.max(0L, (long) state.spentPoints() - baseCost);
            extraTotal += extra;
        }
        return (int) Math.min(extraTotal, Integer.MAX_VALUE);
    }
}