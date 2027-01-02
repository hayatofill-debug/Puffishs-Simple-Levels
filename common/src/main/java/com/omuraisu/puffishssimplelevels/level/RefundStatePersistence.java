package com.omuraisu.puffishssimplelevels.level;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.omuraisu.puffishssimplelevels.Constants;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

public final class RefundStatePersistence {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String SUB_DIR = "data/puffishssimplelevels/player_states";
    private static final Set<UUID> ACTIVE_PLAYERS = ConcurrentHashMap.newKeySet();

    private RefundStatePersistence() {}

    public static Path stateDir(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        return server.getWorldPath(LevelResource.ROOT).resolve(SUB_DIR);
    }

    public static Path stateFile(MinecraftServer server, UUID playerId) {
        Objects.requireNonNull(playerId, "playerId");
        return stateDir(server).resolve(playerId + ".json");
    }

    /**
     * JOIN 時に呼び出し、ディスク上の状態を CustomLevelStateStore へ復元する。
     * ファイルが存在しない場合は空状態のまま残す。
     */
    public static void loadPlayer(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) {
            return;
        }
        ACTIVE_PLAYERS.add(playerId);
        Path file = stateFile(server, playerId);
        if (!Files.isRegularFile(file)) {
            return;
        }

        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            JsonElement rootEl = JsonParser.parseReader(reader);
            if (rootEl == null || !rootEl.isJsonObject()) {
                Constants.LOG.warn("Invalid refund state JSON for player {}: not an object", playerId);
                return;
            }
            Map<String, Map<String, CustomLevelStateStore.SkillLevelState>> parsed =
                    deserializeCategories(rootEl.getAsJsonObject());
            CustomLevelStateStore.importPlayer(playerId, parsed);
        } catch (Exception e) {
            Constants.LOG.warn("Failed to load refund state for player {} from {}", playerId, file, e);
        }
    }

    /**
     * DISCONNECT / ワールド保存 / サーバー停止時に呼び出し、現在の状態を保存する。
     */
    public static void unloadPlayer(UUID playerId) {
        if (playerId != null) {
            ACTIVE_PLAYERS.remove(playerId);
        }
    }

    public static void savePlayer(MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null || !ACTIVE_PLAYERS.contains(playerId)) {
            // 切断後に空状態で上書き・削除しない。
            return;
        }
        Map<String, Map<String, CustomLevelStateStore.SkillLevelState>> exported =
                CustomLevelStateStore.exportPlayer(playerId);
        Constants.LOG.info("[SL] savePlayer: uuid={} cats={}", playerId, exported.size());
        Path dir = stateDir(server);
        Path file = stateFile(server, playerId);

        try {
            Files.createDirectories(dir);
            if (exported.isEmpty()) {
                Files.deleteIfExists(file);
                return;
            }

            JsonObject root = new JsonObject();
            root.addProperty("version", 3);
            root.add("categories", serializeCategories(exported));

            Path tmp = dir.resolve(playerId + ".json.tmp");
            try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                GSON.toJson(root, writer);
            }
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Constants.LOG.warn("Failed to save refund state for player {} to {}", playerId, file, e);
        }
    }

    /**
     * サーバー停止時などに全オンラインプレイヤー分を保存する。
     */
    public static void saveAllOnline(MinecraftServer server) {
        if (server == null) {
            return;
        }
        server.getPlayerList().getPlayers().forEach(player -> savePlayer(server, player.getUUID()));
    }

    private static JsonObject serializeCategories(
            Map<String, Map<String, CustomLevelStateStore.SkillLevelState>> categories
    ) {
        JsonObject categoriesObj = new JsonObject();
        for (Map.Entry<String, Map<String, CustomLevelStateStore.SkillLevelState>> cat : categories.entrySet()) {
            JsonObject entriesObj = new JsonObject();
            for (Map.Entry<String, CustomLevelStateStore.SkillLevelState> item : cat.getValue().entrySet()) {
                CustomLevelStateStore.SkillLevelState state = item.getValue();
                if (state == null) {
                    continue;
                }
                JsonObject entryObj = new JsonObject();
                entryObj.addProperty("mode", state.mode().name());
                entryObj.addProperty("type", state.repeatable() ? "repeatable" : "level");
                entryObj.addProperty("level", state.level());
                entryObj.addProperty("spentPoints", state.spentPoints());
                entriesObj.add(item.getKey(), entryObj);
            }
            categoriesObj.add(cat.getKey(), entriesObj);
        }
        return categoriesObj;
    }

    private static Map<String, Map<String, CustomLevelStateStore.SkillLevelState>> deserializeCategories(
            JsonObject root
    ) {
        JsonObject categoriesObj = root.has("categories") && root.get("categories").isJsonObject()
                ? root.getAsJsonObject("categories")
                : root;

        Map<String, Map<String, CustomLevelStateStore.SkillLevelState>> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> cat : categoriesObj.entrySet()) {
            if (!cat.getValue().isJsonObject()) {
                continue;
            }
            Map<String, CustomLevelStateStore.SkillLevelState> entries = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> item : cat.getValue().getAsJsonObject().entrySet()) {
                if (!item.getValue().isJsonObject()) {
                    continue;
                }
                JsonObject entryObj = item.getValue().getAsJsonObject();
                RefundCalculator.LevelMode mode = parseMode(entryObj);
                int spent = entryObj.has("spentPoints") && entryObj.get("spentPoints").isJsonPrimitive()
                        ? Math.max(0, entryObj.get("spentPoints").getAsInt())
                        : 0;
                int level = entryObj.has("level") && entryObj.get("level").isJsonPrimitive()
                        ? Math.max(0, entryObj.get("level").getAsInt())
                        : (spent > 0 ? 1 : 0);
                boolean repeatable = entryObj.has("type")
                        && entryObj.get("type").isJsonPrimitive()
                        && "repeatable".equalsIgnoreCase(entryObj.get("type").getAsString());
                entries.put(item.getKey(), new CustomLevelStateStore.SkillLevelState(mode, level, spent, repeatable));
            }
            if (!entries.isEmpty()) {
                result.put(cat.getKey(), entries);
            }
        }
        return result;
    }

    private static RefundCalculator.LevelMode parseMode(JsonObject entryObj) {
        if (!entryObj.has("mode") || !entryObj.get("mode").isJsonPrimitive()) {
            return RefundCalculator.LevelMode.FINITE;
        }
        String raw = entryObj.get("mode").getAsString();
        return SkillMetadataRegistry.RefundMode.parseOrDefault(raw, SkillMetadataRegistry.RefundMode.FINITE)
                .toLevelMode();
    }
}
