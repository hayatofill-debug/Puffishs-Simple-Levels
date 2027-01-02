package com.omuraisu.puffishssimplelevels.client;

import com.omuraisu.puffishssimplelevels.Constants;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ClientLevelSyncCache {

    public record SkillSyncEntry(
            int level,
            int maxLevel,
            int spentPoints,
            boolean repeatable
    ) {
        public SkillSyncEntry(int level, int maxLevel, int spentPoints) {
            this(level, maxLevel, spentPoints, false);
        }
    }

    public record CategorySyncSnapshot(
            int totalPoints,
            int spentPoints,
            int pointsLeft,
            Map<String, SkillSyncEntry> skills
    ) {
        public static CategorySyncSnapshot empty() {
            return new CategorySyncSnapshot(0, 0, 0, Collections.emptyMap());
        }
    }

    private static final Map<String, CategorySyncSnapshot> CATEGORIES =
            new ConcurrentHashMap<>();

    private static final long HOVER_TTL_MS = 2000L;

    private static volatile String lastHoveredCategoryId;
    private static volatile String lastHoveredSkillId;
    private static volatile long lastHoveredAtMs;

    private ClientLevelSyncCache() {}

    public static void putCategory(String categoryId, CategorySyncSnapshot snapshot) {
        if (categoryId == null) {
            return;
        }
        if (snapshot == null) {
            CATEGORIES.remove(categoryId);
            return;
        }
        CATEGORIES.put(categoryId, snapshot);
    }

    public static boolean hasCategory(String categoryId) {
        return categoryId != null && CATEGORIES.containsKey(categoryId);
    }

    public static void clearCategory(String categoryId) {
        if (categoryId != null) {
            CATEGORIES.remove(categoryId);
        }
    }

    public static void clearAll() {
        CATEGORIES.clear();
        clearHoveredSkill();
    }

    public static CategorySyncSnapshot findCategory(String categoryId) {
        if (categoryId == null) {
            return null;
        }
        return CATEGORIES.get(categoryId);
    }

    public static CategorySyncSnapshot getCategory(String categoryId) {
        if (categoryId == null) {
            return CategorySyncSnapshot.empty();
        }
        return CATEGORIES.getOrDefault(categoryId, CategorySyncSnapshot.empty());
    }

    public static int getLevel(String categoryId, String skillId) {
        SkillSyncEntry entry = getCategory(categoryId).skills().get(skillId);
        return entry != null ? entry.level() : 0;
    }

    public static int getMaxLevel(String categoryId, String skillId) {
        SkillSyncEntry entry = getCategory(categoryId).skills().get(skillId);
        return entry != null ? entry.maxLevel() : 0;
    }

    public static void setLastHoveredSkill(String categoryId, String skillId) {
        lastHoveredCategoryId = categoryId;
        lastHoveredSkillId = skillId;
        lastHoveredAtMs = System.currentTimeMillis();
        Constants.LOG.debug("[SL] hover set cat={} skill={}", categoryId, skillId);
    }

    public static void clearHoveredSkill() {
        lastHoveredCategoryId = null;
        lastHoveredSkillId = null;
        lastHoveredAtMs = 0L;
    }

    public static String getLastHoveredSkillId(String categoryId) {
        if (lastHoveredSkillId == null) {
            return null;
        }
        if (System.currentTimeMillis() - lastHoveredAtMs > HOVER_TTL_MS) {
            return null;
        }
        if (categoryId != null && lastHoveredCategoryId != null && !categoryId.equals(lastHoveredCategoryId)) {
            return null;
        }
        return lastHoveredSkillId;
    }
}