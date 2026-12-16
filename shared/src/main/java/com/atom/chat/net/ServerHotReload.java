package com.atom.chat.net;

import com.atom.chat.AtomChat;
import com.atom.chat.config.*;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.pack.PackBuilder;
import com.atom.chat.pack.PublicChatAvatar;
import com.atom.chat.pack.ServerPack;
import com.atom.chat.util.CacheDirs;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Executor;

/** One logical server. The watcher only reads files, publication and peer state belong to the server thread. */
public final class ServerHotReload {
    private static volatile ServerHotReload active;
    private final Object server;
    private final Executor executor;
    private final Path config = absolute(AtomChatServerConfig.path());
    private final Path emotes = absolute(CacheDirs.serverEmotesDir());
    private final Path icon = absolute(CacheDirs.gameDir().resolve("server-icon.png"));
    private final Path avatar = absolute(CacheDirs.publicChatAvatar());
    private final Map<UUID, MediaPeer> media = new HashMap<>();
    private record MediaPeer(Object player, Runnable send) {}
    private record Inventory(List<AdminAsset> assets, Map<AdminAsset, byte[]> contents) {}
    private volatile Inventory inventory = new Inventory(List.of(), Map.of());
    private byte[] iconBytes, avatarBytes;
    private volatile long writes, emoteWrites, iconScans, avatarWrites;
    private boolean hosting;
    private int maxFileBytes;
    private static final byte[] INVALID_IMAGE = new byte[0];
    private ConfigFileWatcher watcher;

    private static Path absolute(Path path) { return path.toAbsolutePath().normalize(); }

    private ServerHotReload(Object server, Executor executor) {
        this.server = server;
        this.executor = executor;
    }

    private com.atom.chat.history.ServerHistory history;
    private ServerConfigValues.History settings;

    public static com.atom.chat.history.ServerHistory history() {
        var session = active;
        return session == null ? null : session.history;
    }

    static void updateHistory() {
        var session = active;
        if (session == null || session.history == null) return;
        var next = ServerConfigValues.History.of(AtomChatServerConfig.get());
        if (!next.equals(session.settings)) {
            session.settings = next;
            session.history.configureAsync(next);
        }
    }

    public static void start(Object server, Executor executor) { start(server, executor, null); }
    public static void start(Object server, Executor executor, Path world) {
        if (active != null) stop(active.server);
        PackSyncServer.clear();
        ConfigAdminServer.clear();
        PackSyncServer.carryOverLegacyServerEmotes();
        var session = new ServerHotReload(server, executor);
        active = session;
        session.watcher = new ConfigFileWatcher("server", List.of(session.config, session.emotes,
                session.icon, session.avatar), session::changed);
        AtomChatServerConfig.start();
        if (world != null) session.history = new com.atom.chat.history.ServerHistory(world);
        updateHistory();
        session.sendMedia();
        var initial = session.readInventory();
        if (initial != null) session.inventory = initial;
        var serverIcon = readImage(session.icon, false);
        var publicAvatar = readImage(session.avatar, true);
        if (serverIcon != INVALID_IMAGE) session.iconBytes = serverIcon;
        if (publicAvatar != INVALID_IMAGE) session.avatarBytes = publicAvatar;
    }

    public static void stop(Object server) {
        var current = active;
        if (current == null || current.server != server) return;
        active = null;
        current.watcher.close();
        if (current.history != null) current.history.close();
        current.media.clear();
        PackSyncServer.clear();
        ConfigAdminServer.clear();
    }

    public static void mediaHello(Object player, Runnable send) {
        var current = active;
        if (current != null && Host.serverOf(player) == current.server)
            current.media.put(Host.playerId(player), new MediaPeer(player, send));
        send.run();
    }

    static void forget(UUID id) {
        if (active != null) active.media.remove(id);
        ConfigAdminServer.removeSession(id);
        PackSyncServer.forget(id);
    }

    private static void report(Path path, Exception error) {
        AtomChat.LOGGER.warn(AtomChatLog.message("config", "Keeping the last valid server content for {}"), path, error);
    }

    private Inventory readInventory() {
        try {
            Map<AdminAsset, byte[]> contents = new HashMap<>();
            var files = ServerResources.list(emotes, contents, inventory.contents());
            return new Inventory(files, Map.copyOf(contents));
        } catch (IOException | RuntimeException failure) {
            report(emotes, failure);
            return null;
        }
    }

    private static byte[] readImage(Path path, boolean published) {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try (var stream = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            var bytes = stream.readNBytes(ServerPack.MAX_ICON_BYTES + 1);
            if (bytes.length > ServerPack.MAX_ICON_BYTES || bytes.length < 8 || bytes[0] != (byte) 0x89
                    || published && !PublicChatAvatar.isPublished(bytes)) throw new IOException("bad_image");
            ServerResources.validateCompleteImage(bytes);
            return bytes;
        } catch (IOException | RuntimeException failure) {
            report(path, failure);
            return INVALID_IMAGE;
        }
    }

    private void changed(Set<Path> paths) {
        executor.execute(prepare(paths));
    }

    private Runnable prepare(Set<Path> paths) {
        long before = writes, beforeEmotes = emoteWrites, beforeIcon = iconScans, beforeAvatar = avatarWrites;
        AtomChatServerConfig candidate = null;
        if (paths.contains(config)) {
            try { candidate = AtomChatServerConfig.read(config); }
            catch (IOException failure) { report(config, failure); }
        }
        Inventory files = paths.contains(emotes) ? readInventory() : null;
        byte[] newIcon = paths.contains(icon) ? readImage(icon, false) : INVALID_IMAGE;
        byte[] newAvatar = paths.contains(avatar) ? readImage(avatar, true) : INVALID_IMAGE;
        var values = candidate;
        return () -> {
            if (active != this) return;
            boolean configChanged = writes == before && values != null && AtomChatServerConfig.publish(values);
            boolean emotesChanged = emoteWrites == beforeEmotes && files != null && !inventory.assets().equals(files.assets());
            boolean iconChanged = iconScans == beforeIcon && newIcon != INVALID_IMAGE && !Arrays.equals(iconBytes, newIcon);
            boolean avatarChanged = avatarWrites == beforeAvatar && newAvatar != INVALID_IMAGE
                    && !Arrays.equals(avatarBytes, newAvatar);
            if (emotesChanged) inventory = files;
            if (iconChanged) iconBytes = newIcon;
            if (avatarChanged) avatarBytes = newAvatar;
            if (configChanged || emotesChanged) ConfigRevision.incrementAndGet();
            if (configChanged || emotesChanged || iconChanged) {
                PackSyncServer.invalidate();
                if (configChanged) sendMedia();
                if (configChanged || emotesChanged) ConfigAdminServer.broadcast(server);
                PackSyncServer.pushUpdate(server);
            }
            if (avatarChanged && !configChanged && !emotesChanged) ConfigAdminServer.broadcastPublicAvatar(server);
        };
    }

    /** Keep the legacy explicit rescan action, with the same checks as automatic changes. */
    static void rescan() {
        var current = active;
        if (current != null) {
            current.emoteWrites++;
            current.iconScans++;
            current.prepare(Set.of(current.emotes, current.icon)).run();
        }
        PackSyncServer.invalidate();
    }

    private void sendMedia() {
        var settings = AtomChatServerConfig.get();
        if (hosting == settings.hostingEnabled && maxFileBytes == settings.maxFileBytes()) return;
        hosting = settings.hostingEnabled;
        maxFileBytes = settings.maxFileBytes();
        for (var entry : new ArrayList<>(media.entrySet())) {
            if (Host.playerById(server, entry.getKey()) == entry.getValue().player()) entry.getValue().send().run();
            else media.remove(entry.getKey());
        }
    }

    /** Update the baseline before a queued watcher result can replay this transaction. */
    static void saved(List<AdminAsset> desired) {
        var current = active;
        if (current == null) return;
        if (desired != null) {
            var contents = new HashMap<AdminAsset, byte[]>();
            for (var asset : desired) {
                var bytes = asset.data() == null ? current.inventory.contents().get(asset) : asset.bytes();
                if (bytes != null) contents.put(asset.metadata(), bytes);
            }
            current.emoteWrites++;
            current.inventory = new Inventory(desired.stream().map(AdminAsset::metadata)
                    .sorted(Comparator.comparing(AdminAsset::name)).toList(), Map.copyOf(contents));
        }
        current.writes++;
        current.sendMedia();
    }

    static void avatarSaved(String revision) throws IOException {
        if (active == null) return;
        var bytes = readImage(active.avatar, true);
        if (bytes == INVALID_IMAGE || !revision.equals(bytes == null ? "" : ServerPack.sha256Hex(bytes)))
            throw new IOException("conflict");
        active.avatarBytes = bytes;
        active.avatarWrites++;
    }

    static List<AdminAsset> assets() throws IOException {
        return active == null ? ServerResources.list(CacheDirs.serverEmotesDir()) : active.inventory.assets();
    }

    static String avatarRevision() throws IOException {
        byte[] bytes = avatar();
        return bytes == null ? "" : ServerPack.sha256Hex(bytes);
    }

    static byte[] avatar() throws IOException {
        return active == null ? PublicChatAvatar.read(CacheDirs.publicChatAvatar()) : active.avatarBytes;
    }

    static byte[] bytes(AdminAsset asset) throws IOException {
        if (active == null) return ServerResources.read(CacheDirs.serverEmotesDir(), asset);
        var bytes = active.inventory.contents().get(asset);
        if (bytes == null) throw new IOException("conflict");
        return bytes;
    }

    static ServerPack pack(Object server) {
        var current = active;
        if (current == null || current.server != server) return null;
        var config = AtomChatServerConfig.get();
        List<ServerPack.FileEntry> files = new ArrayList<>();
        long remaining = config.packMaxBytes();
        for (var asset : current.inventory.assets()) {
            if (files.size() >= config.packMaxFiles) break;
            if (asset.size() > remaining) continue;
            files.add(new ServerPack.FileEntry(asset.name(), asset.hash(), (int) asset.size()));
            remaining -= asset.size();
        }
        return PackBuilder.fromFiles(files, config.phrases, config.packName, Host.motd(server), current.iconBytes);
    }
}
