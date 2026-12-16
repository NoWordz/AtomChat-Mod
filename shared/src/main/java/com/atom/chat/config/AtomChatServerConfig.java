package com.atom.chat.config;

import com.atom.chat.AtomChat;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Server-side AtomChat settings (0.2.7), stored next to the client file at
 * {@code config/atomchat/atomchat-server.json} in the server's game dir.
 * Loaded from the common entrypoint so a dedicated server and the integrated
 * server of a double-open client share one file.
 *
 * <p>{@link #hostingEnabled} is the single master switch for server-hosted
 * companion data: chat images / animated GIFs and player avatars. With it off
 * clients fall back to the external image host (uguu) and to plain skins.
 */
public class AtomChatServerConfig {
    public static final AtomChatServerConfig DEFAULT = new AtomChatServerConfig();

    /** Master switch: host uploaded media and avatars on this server. */
    public boolean hostingEnabled = true;
    public boolean historySave;
    public boolean historyDistribute;
    public int historyLimit = 10_000;
    public int historyCount = 100;
    /** Largest single hosted file, in KB. */
    public int maxFileKb = 2048;
    /** Total bytes kept in the media store, in MB. */
    public int maxTotalMb = 512;
    /** Total bytes kept in the avatar store, in MB. */
    public int maxAvatarTotalMb = 64;
    /**
     * Delete hosted media and avatars older than this many days; 0 keeps them
     * forever. The sweep runs at server start, every five minutes while the
     * server is up, and after every accepted upload, so it does not depend on
     * someone uploading to trigger it.
     */
    public int retentionDays = 7;
    /** Per-player upload cooldown, in milliseconds. */
    public int uploadCooldownMs = 3000;
    /** Master switch: offer this server's emotes, phrases and identity to clients. */
    public boolean packEnabled = true;
    /** Largest number of emote files offered to clients. */
    public int packMaxFiles = 32;
    /** Total emote bytes offered to clients, in MB. */
    public int packMaxMb = 8;
    /** Server name shown in the client panel; blank keeps the MOTD. */
    public String packName = "";
    /** Phrases offered to clients (at most 20, each at most 200 characters). */
    public List<String> phrases = new ArrayList<>();
    public List<com.atom.chat.chat.MessageTemplate> templates = new ArrayList<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile AtomChatServerConfig instance;

    public static AtomChatServerConfig get() {
        AtomChatServerConfig local = instance;
        if (local == null) {
            synchronized (AtomChatServerConfig.class) {
                local = instance;
                if (local == null) {
                    local = load();
                    instance = local;
                }
            }
        }
        return local;
    }

    /** Re-reads the file so hand-edits take effect without a restart. */
    public static synchronized void reload() {
        if (instance == null) {
            instance = load();
            return;
        }
        try {
            publish(read(path()));
        } catch (IOException error) {
            warn(error);
        }
    }

    public static synchronized boolean publish(AtomChatServerConfig candidate) {
        if (ServerConfigValues.of(candidate).equals(ServerConfigValues.of(get()))) return false;
        instance = candidate;
        return true;
    }

    /** A new world can use a different platform root. Only startup may create a missing file. */
    public static synchronized void start() {
        instance = load();
    }

    public int maxFileBytes() {
        return Math.min(16384, Math.max(1, maxFileKb)) * 1024;
    }

    /** Normalize legacy file settings before persisting and advertising them to the UI. */
    void normalizeFileLimit() {
        maxFileKb = maxFileBytes() / 1024;
        packMaxMb=Math.min(ServerConfigValues.MAX_PACK_MB_LIMIT,Math.max(1,packMaxMb));
        if(templates==null)templates=new ArrayList<>();
        else templates.removeIf(java.util.Objects::isNull);
    }

    public long maxTotalBytes() {
        return Math.max(1L, maxTotalMb) * 1024L * 1024L;
    }

    /** Durable profile images per world; separate from legacy avatar/cache quotas. */
    public int maxProfileTotalMb = 64;

    public long maxProfileTotalBytes() { return Math.max(1L, maxProfileTotalMb) * 1024L * 1024L; }

    public long maxAvatarTotalBytes() {
        return Math.max(1L, maxAvatarTotalMb) * 1024L * 1024L;
    }

    public long packMaxBytes() {
        return Math.min(ServerConfigValues.MAX_PACK_MB_LIMIT,Math.max(1L, packMaxMb)) * 1024L * 1024L;
    }

    public static Path path() {
        // 「没有加载器可问」的兜底属于加载器事实，住在各目标的 Platform.Provider 里
        // （见 NeoForgePlatform.configDir）；共享层只需要问一句路。
        return com.atom.chat.platform.Platform.configDir().resolve("atomchat/atomchat-server.json");
    }

    private static AtomChatServerConfig load() {
        Path file = path();
        var defaults = new AtomChatServerConfig();
        try {
            if (Files.notExists(file)) {
                Files.createDirectories(file.getParent());
                try {
                    Files.writeString(file, GSON.toJson(defaults), java.nio.file.StandardOpenOption.CREATE_NEW);
                    return defaults;
                } catch (java.nio.file.FileAlreadyExistsException concurrentCreation) {
                    // Read the file that won the race.
                }
            }
            return read(file);
        } catch (IOException error) {
            AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("config",
                    "Cannot load server config at startup, using defaults without replacing {}"), file, error);
            return defaults;
        }
    }

    private static void warn(IOException error) {
        AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("config",
                "Keeping the last valid server config for {}"), path(), error);
    }

    /** Gson's regular fromJson accepts unquoted keys and coerces strings to booleans. */
    public static AtomChatServerConfig read(Path file) throws IOException {
        try (var input = Files.newInputStream(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(1024 * 1024 + 1);
            if (bytes.length > 1024 * 1024) throw new IOException("too_large");
            String text = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            var reader = new JsonReader(new java.io.StringReader(text));
            var json = GSON.getAdapter(JsonElement.class).read(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT || !json.isJsonObject()) throw new IOException("bad_config");
            var object = json.getAsJsonObject();
            for (var field : GSON.toJsonTree(DEFAULT).getAsJsonObject().entrySet()) {
                var value = object.get(field.getKey());
                if (value == null) continue; // Missing fields in legacy files take their declared defaults.
                var type = field.getValue();
                if (type.isJsonArray()) {
                    if (!value.isJsonArray()) throw new IOException(field.getKey());
                    for (var element : value.getAsJsonArray()) {
                        if (field.getKey().equals("phrases")) {
                            if (!isString(element)) throw new IOException("bad_phrases");
                        } else {
                            if (!element.isJsonObject()) throw new IOException("bad_template");
                            var template = element.getAsJsonObject();
                            for (String key : List.of("id", "name", "kind", "format"))
                                if (!isString(template.get(key))) throw new IOException("bad_template");
                            var enabled = template.get("enabled");
                            if (enabled != null && (!enabled.isJsonPrimitive() || !enabled.getAsJsonPrimitive().isBoolean()))
                                throw new IOException("bad_template");
                        }
                    }
                } else if (!value.isJsonPrimitive()
                        || type.getAsJsonPrimitive().isBoolean() != value.getAsJsonPrimitive().isBoolean()
                        || type.getAsJsonPrimitive().isNumber() != value.getAsJsonPrimitive().isNumber()) {
                    throw new IOException(field.getKey());
                } else if (type.getAsJsonPrimitive().isNumber()) {
                    value.getAsBigDecimal().intValueExact();
                }
            }
            var config = GSON.fromJson(json, AtomChatServerConfig.class);
            if (config.maxFileKb > 0 && config.packMaxMb > 0) config.normalizeFileLimit();
            var error = ServerConfigValues.of(config).validate();
            if (error != null) throw new IOException(error);
            return config;
        } catch (RuntimeException malformed) {
            throw new IOException("bad_config", malformed);
        }
    }

    private static boolean isString(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString();
    }

    /** Detect edits made during watcher debounce or while staging an administrator upload. */
    public static synchronized boolean currentOnDisk() {
        try {
            return ServerConfigValues.of(get()).equals(ServerConfigValues.of(read(path())));
        } catch (IOException error) {
            warn(error);
            return false;
        }
    }

    public static void save(AtomChatServerConfig config) {
        saveChecked(config, false);
    }

    public static synchronized boolean saveCurrent(ServerConfigValues values) {
        return saveValues(values, true);
    }

    /** Publish the new live config only after its durable write succeeds. */
    public static synchronized boolean saveValues(ServerConfigValues values) {
        return saveValues(values, false);
    }

    private static boolean saveValues(ServerConfigValues values, boolean compare) {
        AtomChatServerConfig candidate = GSON.fromJson(GSON.toJson(get()), AtomChatServerConfig.class);
        values.applyTo(candidate);
        if (!saveChecked(candidate, compare)) return false;
        instance = candidate;
        return true;
    }

    private static boolean saveChecked(AtomChatServerConfig config, boolean compare) {
        Path path = path();
        Path staged = null;
        try {
            Files.createDirectories(path.getParent());
            staged = Files.createTempFile(path.getParent(), "server-config-", ".tmp");
            Files.writeString(staged, GSON.toJson(config), StandardCharsets.UTF_8);
            if (compare && !currentOnDisk()) throw new java.util.ConcurrentModificationException("conflict");
            try {
                Files.move(staged, path, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
                Files.move(staged, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException e) {
            AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("config", "Failed to save AtomChat server config"), e);
            return false;
        } finally {
            if (staged != null) try { Files.deleteIfExists(staged); } catch (IOException ignored) {}
        }
    }
}
