package com.omuraisu.puffishssimplelevels.level;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.omuraisu.puffishssimplelevels.Constants;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

public final class SkillMetadataRegistry {

    public static final int DEFAULT_MAX_LEVEL = 1;
    public static final int DEFAULT_COST = 1;

    private static final String CATEGORIES_PREFIX = "puffish_skills/categories/";
    private static final String DEFINITIONS_SUFFIX = "/definitions.json";
    private static final String SKILLS_SUFFIX = "/skills.json";

    public enum SkillType {
        SINGLE,
        SIMPLE_LEVEL,
        REPEATABLE
    }

    public enum RewardOp {
        ADDITION,
        MULTIPLY_BASE,
        MULTIPLY_TOTAL;

        public static RewardOp fromOperation(String raw) {
            if (raw == null || raw.isBlank()) {
                return ADDITION;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "multiply_base", "add_multiplied_base" -> MULTIPLY_BASE;
                case "multiply_total", "add_multiplied_total" -> MULTIPLY_TOTAL;
                default -> ADDITION;
            };
        }
    }

    public record RewardEntry(
            String attribute,
            RewardOp operation,
            double value
    ) {}

    public enum RefundMode {
        FINITE,
        INFINITY;

        public static RefundMode parseOrDefault(String raw, RefundMode fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "FINITE" -> FINITE;
                case "INFINITY", "INFINITE", "FREE" -> INFINITY;
                default -> fallback;
            };
        }

        public RefundCalculator.LevelMode toLevelMode() {
            return this == INFINITY
                    ? RefundCalculator.LevelMode.INFINITY
                    : RefundCalculator.LevelMode.FINITE;
        }
    }

    public record SkillMeta(
            SkillType skillType,
            RefundMode refundMode,
            int maxLevel,
            int cost,
            List<RewardEntry> rewards
    ) {
        public static final SkillMeta DEFAULT = new SkillMeta(
                SkillType.SINGLE,
                RefundMode.FINITE,
                DEFAULT_MAX_LEVEL,
                DEFAULT_COST,
                List.of()
        );
    }

    public record CategoryMeta(
            RefundMode defaultRefundMode,
            int defaultMaxLevel,
            Map<String, SkillMeta> skills,
            Map<String, String> nodeToDefinition
    ) {
        public static final CategoryMeta DEFAULT =
                new CategoryMeta(RefundMode.FINITE, DEFAULT_MAX_LEVEL, Map.of(), Map.of());
    }

    private static volatile Map<String, CategoryMeta> BY_CATEGORY_ID = Map.of();

    private SkillMetadataRegistry() {}

    /**
     * データパック（.zip）および MOD（.jar）内の definitions.json / skills.json を走査して再読込する。
     */
    public static void reload(ResourceManager resourceManager) {
        if (resourceManager == null) {
            return;
        }

        Map<String, JsonObject> definitionsByCategory = new ConcurrentHashMap<>();
        Map<String, Map<String, String>> nodeMapsByCategory = new ConcurrentHashMap<>();

        Map<Identifier, Resource> resources = resourceManager.listResources(
                "puffish_skills/categories",
                loc -> {
                    String path = loc.getPath();
                    return path.startsWith(CATEGORIES_PREFIX)
                            && (path.endsWith(DEFINITIONS_SUFFIX) || path.endsWith(SKILLS_SUFFIX));
                }
        );

        for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
            Identifier loc = entry.getKey();
            String path = loc.getPath();

            if (path.endsWith(DEFINITIONS_SUFFIX)) {
                String categoryId = extractCategoryId(loc, DEFINITIONS_SUFFIX);
                if (categoryId == null) {
                    continue;
                }
                JsonObject root = readJsonObject(entry.getValue(), loc);
                if (root != null) {
                    definitionsByCategory.put(categoryId, root);
                }
            } else if (path.endsWith(SKILLS_SUFFIX)) {
                String categoryId = extractCategoryId(loc, SKILLS_SUFFIX);
                if (categoryId == null) {
                    continue;
                }
                JsonObject root = readJsonObject(entry.getValue(), loc);
                if (root != null) {
                    nodeMapsByCategory.put(categoryId, parseNodeToDefinition(root));
                }
            }
        }

        Map<String, CategoryMeta> next = new ConcurrentHashMap<>();
        for (Map.Entry<String, JsonObject> entry : definitionsByCategory.entrySet()) {
            String categoryId = entry.getKey();
            Map<String, String> nodeMap = nodeMapsByCategory.getOrDefault(categoryId, Map.of());
            next.put(categoryId, parseCategoryDefinitions(categoryId, entry.getValue(), nodeMap));
        }

        // definitions.json よりも先に skills.json だけが存在するケースの保険
        for (Map.Entry<String, Map<String, String>> entry : nodeMapsByCategory.entrySet()) {
            next.computeIfAbsent(
                    entry.getKey(),
                    id -> new CategoryMeta(RefundMode.FINITE, DEFAULT_MAX_LEVEL, Map.of(), Map.copyOf(entry.getValue()))
            );
        }

        BY_CATEGORY_ID = Map.copyOf(next);
        Constants.LOG.debug("Loaded skill metadata for {} categories", BY_CATEGORY_ID.size());
    }

    public static CategoryMeta getCategory(String categoryId) {
        if (categoryId == null) {
            return CategoryMeta.DEFAULT;
        }
        return BY_CATEGORY_ID.getOrDefault(categoryId, CategoryMeta.DEFAULT);
    }

    /**
     * ノードID（skills.json のキー）から定義ID（definitions.json のキー）へ解決する。
     * 見つからない場合は入力値をそのまま返す。
     */
    public static String resolveDefinitionId(String categoryId, String entryOrNodeId) {
        if (entryOrNodeId == null) {
            return null;
        }
        CategoryMeta category = getCategory(categoryId);
        String mapped = category.nodeToDefinition().get(entryOrNodeId);
        return (mapped != null && !mapped.isBlank()) ? mapped : entryOrNodeId;
    }

    public static SkillMeta getSkill(String categoryId, String entryId) {
        CategoryMeta category = getCategory(categoryId);
        if (entryId == null) {
            return new SkillMeta(
                    SkillType.SINGLE,
                    category.defaultRefundMode(),
                    category.defaultMaxLevel(),
                    DEFAULT_COST,
                    List.of()
            );
        }

        // 1. ノードID -> definition を優先解決
        String resolvedId = resolveDefinitionId(categoryId, entryId);
        SkillMeta meta = category.skills().get(resolvedId);
        if (meta != null) {
            return meta;
        }

        // 2. 直接 definitions.json のキーとして一致するケースのフォールバック
        meta = category.skills().get(entryId);
        if (meta != null) {
            return meta;
        }

        return new SkillMeta(
                SkillType.SINGLE,
                category.defaultRefundMode(),
                category.defaultMaxLevel(),
                DEFAULT_COST,
                List.of()
        );
    }

    public static RefundCalculator.LevelMode resolveLevelMode(String categoryId, String entryId) {
        return getSkill(categoryId, entryId).refundMode().toLevelMode();
    }

    private static String extractCategoryId(Identifier loc, String suffix) {
        String path = loc.getPath();
        String categoryName = path.substring(
                CATEGORIES_PREFIX.length(),
                path.length() - suffix.length()
        );
        if (categoryName.isEmpty() || categoryName.contains("/")) {
            return null;
        }
        return loc.getNamespace() + ":" + categoryName;
    }

    private static JsonObject readJsonObject(Resource resource, Identifier loc) {
        try (Reader reader = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
            JsonElement rootEl = JsonParser.parseReader(reader);
            return (rootEl != null && rootEl.isJsonObject()) ? rootEl.getAsJsonObject() : null;
        } catch (Exception e) {
            Constants.LOG.warn("Failed to parse JSON metadata from {}", loc, e);
            return null;
        }
    }

    private static Map<String, String> parseNodeToDefinition(JsonObject root) {
        JsonObject nodesObj = getObjectOrNull(root, "skills");
        if (nodesObj == null) {
            nodesObj = root;
        }
        Map<String, String> map = new ConcurrentHashMap<>();
        for (Map.Entry<String, JsonElement> e : nodesObj.entrySet()) {
            if (!e.getValue().isJsonObject()) {
                continue;
            }
            JsonObject nodeObj = e.getValue().getAsJsonObject();
            if (nodeObj.has("definition") && nodeObj.get("definition").isJsonPrimitive()) {
                String defId = nodeObj.get("definition").getAsString();
                if (!defId.isBlank()) {
                    map.put(e.getKey(), defId);
                }
            }
        }
        return Map.copyOf(map);
    }

    private static CategoryMeta parseCategoryDefinitions(
            String categoryId,
            JsonObject root,
            Map<String, String> nodeToDefinition
    ) {
        RefundMode defaultMode = RefundMode.FINITE;
        int defaultMaxLevel = DEFAULT_MAX_LEVEL;

        JsonObject rootMeta = getObjectOrNull(root, "metadata");
        if (rootMeta != null) {
            defaultMode = parseRefundMode(rootMeta, categoryId, "<category>", defaultMode);
            defaultMaxLevel = clampMaxLevel(parseMaxLevelRaw(rootMeta, categoryId, "<category>", defaultMaxLevel));
        }

        JsonObject skillsObj = getSkillsObject(root);
        if (skillsObj == null) {
            return new CategoryMeta(defaultMode, defaultMaxLevel, Map.of(), nodeToDefinition);
        }

        Map<String, SkillMeta> skills = new ConcurrentHashMap<>();
        for (Map.Entry<String, JsonElement> e : skillsObj.entrySet()) {
            String skillId = e.getKey();
            if (!e.getValue().isJsonObject()) {
                continue;
            }
            JsonObject skillObj = e.getValue().getAsJsonObject();

            int cost = parseCost(skillObj);
            RefundMode mode = defaultMode;
            SkillType skillType = SkillType.SINGLE;
            int maxLevel = defaultMaxLevel;

            JsonObject meta = getObjectOrNull(skillObj, "metadata");
            if (meta != null) {
                mode = parseRefundMode(meta, categoryId, skillId, defaultMode);
                long rawMax = parseMaxLevelRaw(meta, categoryId, skillId, defaultMaxLevel);
                if (parseRepeatable(meta)) {
                    // Repeatable は有料・返金なし固定、属性リワード非対応。
                    skillType = SkillType.REPEATABLE;
                    maxLevel = Integer.MAX_VALUE;
                    if (mode == RefundMode.FINITE) {
                        Constants.LOG.warn(
                                "Repeatable skill is always non-refundable; refund_mode FINITE is ignored: category={}, skill={}",
                                categoryId,
                                skillId
                        );
                    }
                    mode = RefundMode.INFINITY;
                } else {
                    skillType = parseSkillType(meta, rawMax);
                    maxLevel = (skillType == SkillType.SINGLE) ? 1 : clampMaxLevel(rawMax);
                }
            }

            List<RewardEntry> rewards = parseRewards(skillObj);
            if (skillType == SkillType.REPEATABLE && !rewards.isEmpty()) {
                Constants.LOG.warn(
                        "Repeatable skill does not support attribute rewards; they will be removed on relock: category={}, skill={}",
                        categoryId,
                        skillId
                );
            }
            skills.put(skillId, new SkillMeta(skillType, mode, maxLevel, cost, rewards));
        }

        return new CategoryMeta(defaultMode, defaultMaxLevel, Map.copyOf(skills), nodeToDefinition);
    }

    private static JsonObject getSkillsObject(JsonObject root) {
        JsonObject skills = getObjectOrNull(root, "skills");
        if (skills != null) {
            return skills;
        }
        return root;
    }

    private static boolean parseRepeatable(JsonObject meta) {
        if (!meta.has("repeatable") || meta.get("repeatable").isJsonNull()) {
            return false;
        }
        JsonElement el = meta.get("repeatable");
        if (!el.isJsonPrimitive()) {
            return false;
        }
        var prim = el.getAsJsonPrimitive();
        if (prim.isBoolean()) {
            return prim.getAsBoolean();
        }
        if (prim.isString()) {
            String normalized = prim.getAsString().trim().toLowerCase(Locale.ROOT);
            return normalized.equals("true") || normalized.equals("repeatable");
        }
        return false;
    }

    private static SkillType parseSkillType(JsonObject meta, long rawMaxLevel) {
        if (rawMaxLevel <= 0) {
            return SkillType.SINGLE;
        }
        if (!meta.has("simplelevel") || meta.get("simplelevel").isJsonNull()) {
            return SkillType.SINGLE;
        }
        JsonElement el = meta.get("simplelevel");
        if (el.isJsonPrimitive()) {
            var prim = el.getAsJsonPrimitive();
            if (prim.isBoolean()) {
                return prim.getAsBoolean() ? SkillType.SIMPLE_LEVEL : SkillType.SINGLE;
            }
            if (prim.isString()) {
                String normalized = prim.getAsString().trim().toLowerCase(Locale.ROOT);
                if (normalized.equals("true") || normalized.equals("simplelevel") || normalized.equals("repeatable")) {
                    return SkillType.SIMPLE_LEVEL;
                }
            }
        }
        return SkillType.SINGLE;
    }

    private static RefundMode parseRefundMode(
            JsonObject meta,
            String categoryId,
            String skillId,
            RefundMode fallback
    ) {
        if (!meta.has("refund_mode") || meta.get("refund_mode").isJsonNull()) {
            return fallback;
        }
        JsonElement el = meta.get("refund_mode");
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isString()) {
            Constants.LOG.warn(
                    "Invalid refund_mode type in category={}, skill={}; fallback to {}",
                    categoryId,
                    skillId,
                    fallback
            );
            return fallback;
        }
        String raw = el.getAsString();
        RefundMode parsed = RefundMode.parseOrDefault(raw, null);
        if (parsed == null) {
            Constants.LOG.warn(
                    "Unknown refund_mode '{}' in category={}, skill={}; fallback to {}",
                    raw,
                    categoryId,
                    skillId,
                    fallback
            );
            return fallback;
        }
        return parsed;
    }

    private static long parseMaxLevelRaw(
            JsonObject meta,
            String categoryId,
            String skillId,
            int fallback
    ) {
        if (!meta.has("max_level") || meta.get("max_level").isJsonNull()) {
            return fallback;
        }
        JsonElement el = meta.get("max_level");
        if (!el.isJsonPrimitive()) {
            return fallback;
        }
        var prim = el.getAsJsonPrimitive();
        if (prim.isNumber()) {
            try {
                return prim.getAsLong();
            } catch (NumberFormatException e) {
                return Long.MAX_VALUE;
            }
        }
        if (prim.isString()) {
            String trimmed = prim.getAsString().trim();
            if (trimmed.equalsIgnoreCase("max")
                    || trimmed.equalsIgnoreCase("inf")
                    || trimmed.equalsIgnoreCase("infinity")) {
                return Integer.MAX_VALUE;
            }
            try {
                return Long.parseLong(trimmed);
            } catch (NumberFormatException e) {
                Constants.LOG.warn(
                        "Invalid max_level string '{}' in category={}, skill={}; fallback to {}",
                        trimmed,
                        categoryId,
                        skillId,
                        fallback
                );
                return fallback;
            }
        }
        return fallback;
    }

    private static int clampMaxLevel(long raw) {
        if (raw <= 0) {
            return DEFAULT_MAX_LEVEL;
        }
        if (raw >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) raw;
    }

    private static int parseCost(JsonObject obj) {
        if (!obj.has("cost") || obj.get("cost").isJsonNull()) {
            return DEFAULT_COST;
        }
        JsonElement el = obj.get("cost");
        if (!el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            return DEFAULT_COST;
        }
        int value = el.getAsInt();
        return value > 0 ? value : DEFAULT_COST;
    }

    private static List<RewardEntry> parseRewards(JsonObject skillObj) {
        if (!skillObj.has("rewards") || !skillObj.get("rewards").isJsonArray()) {
            return List.of();
        }
        JsonArray arr = skillObj.getAsJsonArray("rewards");
        List<RewardEntry> list = new ArrayList<>();
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject rewardObj = el.getAsJsonObject();
            JsonObject data = getObjectOrNull(rewardObj, "data");
            if (data == null) {
                continue;
            }
            if (!data.has("attribute") || !data.get("attribute").isJsonPrimitive()) {
                continue;
            }
            String attr = data.get("attribute").getAsString();
            String opRaw = data.has("operation") && data.get("operation").isJsonPrimitive()
                    ? data.get("operation").getAsString()
                    : "addition";
            double val = data.has("value") && data.get("value").isJsonPrimitive()
                    && data.get("value").getAsJsonPrimitive().isNumber()
                    ? data.get("value").getAsDouble()
                    : 0.0;
            list.add(new RewardEntry(attr, RewardOp.fromOperation(opRaw), val));
        }
        return List.copyOf(list);
    }

    private static JsonObject getObjectOrNull(JsonObject obj, String key) {
        if (!obj.has(key) || obj.get(key).isJsonNull()) {
            return null;
        }
        JsonElement el = obj.get(key);
        return el.isJsonObject() ? el.getAsJsonObject() : null;
    }
}