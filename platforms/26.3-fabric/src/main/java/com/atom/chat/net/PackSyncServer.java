package com.atom.chat.net;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatServerConfig;
import com.atom.chat.pack.PackBuilder;
import com.atom.chat.pack.ServerEmoteMigration;
import com.atom.chat.pack.ServerPack;
import com.atom.chat.util.CacheDirs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server side of the pack distribution (0.2.9): answers a client's Hello with the
 * manifest and streams whatever that client says it is missing.
 *
 * <p>The pack is built from the admin's own content - the emote folder, the
 * phrase list and {@code server-icon.png} plus the MOTD - and cached for
 * {@value #CACHE_MS} ms so a busy join minute does not hash the same files for
 * every player. Only one download per player runs at a time and each tick gives
 * every waiting player at most {@value #CHUNKS_PER_TICK} chunks.
 *
 * <p>This file is mapping- and loader-neutral on purpose: the server handle and
 * the player handles travel as opaque objects, and everything that differs
 * between the three targets goes through {@link Net} (sending) and {@link Host}
 * (player identity, MOTD, environment). Each platform unpacks its own payload
 * into a {@link PackMessage} before calling in here.
 */
public final class PackSyncServer {
    private static final int CHUNKS_PER_TICK = 4;
    private static final long CACHE_MS = 60_000L;

    private static final Map<UUID, Download> DOWNLOADS = new ConcurrentHashMap<>();
    /** The pack each player was shown last, so a rebuild cannot change what we send mid-sync. */
    private static final Map<UUID, ServerPack> OFFERED = new ConcurrentHashMap<>();
    private static final Map<UUID,Object> RECIPIENTS = new ConcurrentHashMap<>();
    private static final Map<UUID,String> SYNC_STATES=new HashMap<>();
    private static final Map<UUID,Long> SYNC_PENDING=new HashMap<>();
    private static final Map<UUID,String> EXPECTED_HASH=new HashMap<>();
    private static final java.util.Set<UUID> PUSHED=new java.util.HashSet<>();
    private static long nextCleanup;
    private static volatile Cached cached;
    /** The legacy emote carry-over runs once per JVM, on the first pack build. */
    private static final AtomicBoolean LEGACY_CHECKED = new AtomicBoolean();

    private PackSyncServer() {
    }

    private record Cached(ServerPack pack, long builtAtMs) {
    }

    /** One player's remaining chunks for one request. */
    private static final class Download {
        final Queue<PackMessage.Chunk> chunks = new ArrayDeque<>();
        int files;

        void add(String name, byte[] bytes) {
            for (int offset = 0; offset < bytes.length; offset += MediaIds.CHUNK_BYTES) {
                int length = Math.min(MediaIds.CHUNK_BYTES, bytes.length - offset);
                chunks.add(new PackMessage.Chunk(name, offset, bytes.length,
                        Arrays.copyOfRange(bytes, offset, offset + length)));
            }
            files++;
        }
    }

    /** C2S: "send me your manifest" (runs on the server thread). */
    public static void onHello(Object player) {
        UUID id = Host.playerId(player);
        if (id == null) {
            return;
        }
        DOWNLOADS.remove(id);
        OFFERED.remove(id);
        if(RECIPIENTS.put(id,player)!=player)PUSHED.remove(id);
        SYNC_STATES.put(id,"pending");SYNC_PENDING.put(id,System.currentTimeMillis()+45_000);
        AtomChatServerConfig config = AtomChatServerConfig.get();
        if (!config.packEnabled) {
            EXPECTED_HASH.put(id,"");
            // Answering beats staying silent: the client shows "this server does
            // not offer a pack" instead of waiting for a timeout.
            Net.sendToPlayer(player, PackMessage.disabledManifest());
            return;
        }
        ServerPack pack = pack(serverOf(player));
        EXPECTED_HASH.put(id,pack.packHash());
        OFFERED.put(id, pack);
        Net.sendToPlayer(player, PackMessage.manifestOf(pack));
    }

    /** C2S: "these files differ from mine" - only names the manifest listed. */
    public static void onNeed(Object player, List<String> names) {
        UUID id = Host.playerId(player);
        if (id == null) {
            return;
        }
        AtomChatServerConfig config = AtomChatServerConfig.get();
        // Send exactly the pack this player was shown: a rebuild between the
        // manifest and the download would otherwise ship bodies whose hashes
        // contradict the manifest the client verifies against.
        ServerPack pack = OFFERED.get(id);
        if (pack == null) {
            pack = pack(serverOf(player));
        }
        if (!config.packEnabled || names == null || names.isEmpty()) {
            DOWNLOADS.remove(id);
            Net.sendToPlayer(player, new PackMessage.Done(0));
            return;
        }
        Map<String, ServerPack.FileEntry> offered = new HashMap<>();
        for (ServerPack.FileEntry entry : pack.files()) {
            offered.put(entry.name(), entry);
        }
        Download download = new Download();
        for (String name : names) {
            ServerPack.FileEntry entry = offered.get(name);
            if (entry == null) {
                continue;
            }
            byte[] bytes;
            try {
                bytes = ServerHotReload.bytes(new com.atom.chat.config.AdminAsset(entry.name(),entry.sha256Hex(),entry.size(),null));
            } catch (IOException e) {
                AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("pack", "Server pack file {} vanished before it could be sent"), name);
                continue;
            }
            if (bytes.length != entry.size()
                    || !ServerPack.sha256Hex(bytes).equals(entry.sha256Hex())) {
                AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("pack", "Server pack file {} changed on disk mid-sync; skipped"), name);
                continue;
            }
            download.add(entry.name(), bytes);
        }
        if (download.files == 0) {
            Net.sendToPlayer(player, new PackMessage.Done(0));
            return;
        }
        DOWNLOADS.put(id, download);
    }

    /** C2S: the client's verdict, so the outcome lands in the server log. */
    public static void onAck(Object player, PackMessage.Ack ack) {
        UUID id = Host.playerId(player);
        if (id == null || RECIPIENTS.get(id) != player || Host.playerById(serverOf(player), id) != player) return;
        OFFERED.remove(id);
        if (!PUSHED.contains(id) && !ConfigAdminServer.isTemplatePeer(player)
                && !ConfigAdminServer.watchesPublicAvatar(player) && SYNC_PENDING.remove(id) != null) {
            // Older clients only acknowledge initial manifests through this legacy message.
            SYNC_STATES.put(id, ack.ok() ? "ok" : "failed");
        }
        Cached current = cached;
        String hash = current == null ? "-" : current.pack().packHash().substring(0, 8);
        String name = Host.playerName(player);
        if (ack.ok()) {
            AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("pack", "Player {} verified the server pack {} ({})"), name, hash,
                    ack.detail().isEmpty() ? "up to date" : ack.detail());
        } else {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("pack", "Player {} could not sync the server pack {}: {}"), name, hash,
                    ack.detail());
        }
    }

    /** Server tick (hooked from the common entrypoint): drains the queues. */
    public static void tick(Object server) {
        ConfigAdminServer.tick(server);
        long now=System.currentTimeMillis();
        if(server!=null&&now>nextCleanup){nextCleanup=now+30_000;for(var entry:new ArrayList<>(RECIPIENTS.entrySet()))if(Host.playerById(server,entry.getKey())!=entry.getValue()){UUID id=entry.getKey();RECIPIENTS.remove(id);SYNC_STATES.remove(id);SYNC_PENDING.remove(id);EXPECTED_HASH.remove(id);PUSHED.remove(id);}}
        if (server == null || DOWNLOADS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, Download>> iterator = DOWNLOADS.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Download> entry = iterator.next();
            Object player = Host.playerById(server, entry.getKey());
            if (player == null) {
                iterator.remove();
                OFFERED.remove(entry.getKey());
                continue;
            }
            Download download = entry.getValue();
            int sent = 0;
            while (sent < CHUNKS_PER_TICK && !download.chunks.isEmpty()) {
                Net.sendToPlayer(player, download.chunks.poll());
                sent++;
            }
            if (download.chunks.isEmpty()) {
                Net.sendToPlayer(player, new PackMessage.Done(download.files));
                iterator.remove();
            }
        }
    }

    /** The pack this server is currently offering (for the config screen). */
    public static ServerPack peek(Object server) {
        return pack(server);
    }

    /** Drops the cached pack so the next request re-scans the emote folder. */
    public static void invalidate() {
        cached = null;
    }
    static void forget(UUID id) {
        DOWNLOADS.remove(id);
        OFFERED.remove(id);
        RECIPIENTS.remove(id);
        SYNC_PENDING.remove(id);
        SYNC_STATES.remove(id);
        EXPECTED_HASH.remove(id);
        PUSHED.remove(id);
    }

    static void clear() {
        invalidate();
        DOWNLOADS.clear();
        OFFERED.clear();
        RECIPIENTS.clear();
        SYNC_PENDING.clear();
        SYNC_STATES.clear();
        EXPECTED_HASH.clear();
        PUSHED.clear();
        nextCleanup = 0;
    }

    public static void pushUpdate(Object server) {
        for(var entry:new ArrayList<>(RECIPIENTS.entrySet())) {
            var player=Host.playerById(server,entry.getKey());
            if(player!=entry.getValue()){RECIPIENTS.remove(entry.getKey());continue;}
            onHello(player);
            PUSHED.add(entry.getKey());
        }
    }
    public static void verifiedAck(Object player, String hash, boolean ok) {
        UUID id = Host.playerId(player);
        if (id == null || RECIPIENTS.get(id) != player || Host.playerById(serverOf(player), id) != player) return;
        Long deadline = SYNC_PENDING.get(id);
        if (deadline == null || deadline < System.currentTimeMillis()
                || !java.util.Objects.equals(EXPECTED_HASH.get(id), hash)) return;
        SYNC_STATES.put(id, ok ? "ok" : "failed");
        SYNC_PENDING.remove(id);
    }
    public static Map<UUID,String> syncStates(Object server){
        var result=new HashMap<UUID,String>();long now=System.currentTimeMillis();
        for(var entry:RECIPIENTS.entrySet())if(Host.playerById(server,entry.getKey())==entry.getValue()){
            Long deadline=SYNC_PENDING.get(entry.getKey());result.put(entry.getKey(),deadline!=null&&deadline<now?"failed":SYNC_STATES.getOrDefault(entry.getKey(),"ok"));
        }return result;
    }

    /**
     * The server handle a player belongs to.
     *
     * <p>The port exposes no such lookup because every call site already has the
     * player and its server comes with it - the platform adapter resolves this
     * when it unpacks the payload.
     */
    private static Object serverOf(Object player) {
        return player == null ? null : Host.serverOf(player);
    }

    private static ServerPack pack(Object server) {
        Cached current = cached;
        long now = System.currentTimeMillis();
        if (current != null && now - current.builtAtMs() < CACHE_MS) {
            return current.pack();
        }
        ServerPack validated = ServerHotReload.pack(server);
        if (validated != null) {
            cached = new Cached(validated, now);
            return validated;
        }
        carryOverLegacyServerEmotes();
        AtomChatServerConfig config = AtomChatServerConfig.get();
        ServerPack pack = PackBuilder.build(CacheDirs.serverEmotesDir(), config.phrases, config.packName,
                Host.motd(server), readIcon(), config.packMaxFiles, config.packMaxBytes());
        cached = new Cached(pack, now);
        return pack;
    }

    /** Only an explicit legacy server-emotes folder qualifies; never infer from personal stickers. */
    static void carryOverLegacyServerEmotes() {
        if (!LEGACY_CHECKED.compareAndSet(false, true)) {
            return;
        }
        ServerEmoteMigration.migrate(com.atom.chat.platform.Platform.configDir().resolve("atomchat/server-emotes"), CacheDirs.serverEmotesDir(),
                Host.dedicatedServer());
    }

    private static byte[] readIcon() {
        Path icon = CacheDirs.gameDir().resolve("server-icon.png");
        try {
            if (!Files.isRegularFile(icon)) return null;
            try (var input = Files.newInputStream(icon)) {
                return input.readNBytes(ServerPack.MAX_ICON_BYTES + 1);
            }
        } catch (IOException e) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("pack", "Failed to read server-icon.png"), e);
            return null;
        }
    }
}
