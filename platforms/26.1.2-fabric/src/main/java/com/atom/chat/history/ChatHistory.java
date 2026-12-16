package com.atom.chat.history;

import com.atom.chat.text.RichText;
import com.atom.chat.AtomChat;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.chat.PrivateChatStore;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.history.HistoryStore.Entry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderLookup.Provider;
import net.minecraft.network.chat.Component;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Client-thread snapshots and publication; bounded JSONL and cleanup run on one background worker. */
public final class ChatHistory {
    private static final long AUTO_SAVE_MS = 30_000L;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "atomchat-history-io");
        t.setDaemon(true);
        return t;
    });
    private static volatile String currentKey;
    private static volatile boolean dirty;
    private static volatile long lastAutoSave;
    private static final HistoryLifecycle HISTORY = new HistoryLifecycle(IO,
            runnable -> Minecraft.getInstance().execute(runnable), new HistoryLifecycle.Storage() {
        public HistoryFiles.Loaded read(String key) throws IOException {
            Path file = HistoryStore.file(key);
            com.atom.chat.util.DataMigration.noLinks(file);
            return HistoryFiles.read(file);
        }
        public void cleanup(String key, int days, HistoryLifecycle.CleanupPermit permit) throws Exception {
            cleanupOldHistory(key, days, permit);
        }
        public boolean write(String key, List<Entry> entries, BooleanSupplier valid) throws IOException {
            Path file = HistoryStore.file(key);
            com.atom.chat.util.DataMigration.noLinks(file);
            return HistoryFiles.write(file, entries, valid);
        }
        public void delete(String key) throws IOException {
            Path file = HistoryStore.file(key);
            com.atom.chat.util.DataMigration.noLinks(file);
            Files.deleteIfExists(file);
        }
    }, ChatHistory::enabled, () -> keyFor(Minecraft.getInstance()), error ->
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("history", "Chat history background operation failed"), error));

    private ChatHistory() {}

    public static void init(Path dir) {
        HistoryStore.init(dir);
    }

    public static String currentKey() {
        return currentKey;
    }

    public static boolean enabled() {
        return AtomChatConfig.get().chatHistoryEnabled;
    }

    public static void markDirty() {
        dirty = true;
    }

    public static void onJoin(Minecraft client) {
        if (enabled() && HistoryStore.isWorldSpecific(currentKey)) saveNow(client);
        com.atom.chat.chat.NativeMessageSync.start();
        currentKey = keyFor(client);
        com.atom.chat.image.SkinResolver.clear();
        com.atom.chat.chat.RecognitionMemory.join(recognitionKeyFor(client), client::execute);
        String key = currentKey;
        HISTORY.join(key, AtomChatConfig.get().historyRetentionDays, entries -> publish(client, key, entries));
    }

    /** Take the departing world's bounded DTO snapshot before the caller clears its stores. */
    public static void onDisconnect(Minecraft client) {
        if (enabled() && HistoryStore.isWorldSpecific(currentKey)) saveNow(client);
        com.atom.chat.chat.RecognitionMemory.disconnect();
        com.atom.chat.image.SkinResolver.clear();
        HISTORY.disconnect();
        com.atom.chat.chat.NativeMessageSync.start();
        currentKey = null;
        dirty = false;
    }

    public static void tick(Minecraft client) {
        com.atom.chat.chat.RecognitionMemory.tick();
        if (!enabled() || !dirty || !HistoryStore.isWorldSpecific(currentKey)) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoSave < AUTO_SAVE_MS) return;
        lastAutoSave = now;
        saveNow(client);
    }

    /** Cached by background load/save/clear; opening settings never stats a file. */
    public static boolean hasSavedHistory() {
        return enabled() && HistoryStore.isWorldSpecific(currentKey) && HISTORY.hasSavedHistory();
    }

    public static void replay(List<String> lines) {
        var rows = new ArrayList<ChatMessage>();
        var self = com.atom.chat.reaction.ReactionClient.self.get();
        for (String line : lines) {
            var item = ServerHistory.Row.decode(line);
            var e = item.entry();
            boolean own = self != null && self.toString().equals(e.senderUuid);
            var entry = new Entry(e.timestamp,false,null,own,e.system,e.quoteName,e.quoteText,e.senderUuid,
                    e.senderName,e.profileName,e.contentText,e.componentJson,e.senderComponentJson,
                    e.bodyComponentJson,e.nativeMeta).withBroadcastId(item.id()).withCard(e.card());
            var message = fromEntry(entry, lookup(Minecraft.getInstance()));
            if (message != null) rows.add(message);
        }
        ChatStore.get().mergeHistory(rows);
        if (enabled() && !rows.isEmpty()) markDirty();
    }

    public static void clearCurrent() {
        com.atom.chat.net.ConfigAdminClient.cancelHistory();
        ReplayCutoff.clear(currentKey);
        HISTORY.clear();
        com.atom.chat.chat.NativeMessageSync.start();
        dirty = false;
        ChatStore.get().reset();
        PrivateChatStore.reset();
    }

    public static void redactNow(String signature) {
        if(HistoryStore.isWorldSpecific(currentKey))saveNow(Minecraft.getInstance(),signature);
    }
    private static void saveNow(Minecraft client) {saveNow(client,null);}
    private static void saveNow(Minecraft client, String deletedSignature) {
        if (!HistoryStore.isWorldSpecific(currentKey)) return;
        HolderLookup.Provider lookup = lookup(client);
        // Only these selected <=500 messages touch Minecraft component/registry serialization.
        List<Entry> entries = HistorySnapshot.capture(ChatStore.get().rawSnapshot(), PrivateChatStore.knownPartners(),
                PrivateChatStore::rawMessages, (partner, message) -> toEntry(message, lookup, partner));
        dirty = !(deletedSignature!=null?HISTORY.redact(entries,deletedSignature):HISTORY.save(entries));
    }

    /** Invoked by HistoryLifecycle only on the MC thread after epoch/clear/world/enabled checks. */
    private static void publish(Minecraft client, String key, List<Entry> entries) {
        if (!enabled() || !key.equals(currentKey) || !key.equals(keyFor(client))) return;
        HolderLookup.Provider lookup = lookup(client);
        List<ChatMessage> publicMessages = new ArrayList<>();
        Map<PlayerRef, List<ChatMessage>> privateMessages = new LinkedHashMap<>();
        var peerNames = HistoryStore.peerNames(entries);
        for (Entry entry : entries) {
            ChatMessage message = fromEntry(entry, lookup);
            if (message == null) continue;
            if (!entry.priv) {
                publicMessages.add(message);
            } else {
                PlayerRef partner = HistoryStore.partner(entry, peerNames);
                if (partner != null) privateMessages.computeIfAbsent(partner, ignored -> new ArrayList<>()).add(message);
            }
        }
        // Prepend without resetting unread counts, active conversations, or newer live messages.
        ChatStore.get().mergeHistory(publicMessages);
        for (var conversation : privateMessages.entrySet()) {
            conversation.getValue().sort(java.util.Comparator.comparingLong(ChatMessage::getTimestamp));
            PrivateChatStore.prependLoaded(conversation.getKey(), conversation.getValue());
        }
    }

    /** Retention scan stays on IO; the lifecycle permit guards each final unlink on the MC thread. */
    private static void cleanupOldHistory(String key, int days, HistoryLifecycle.CleanupPermit permit) throws Exception {
        if (days <= 0 || !permit.active()) return;
        Path dir = HistoryStore.baseDir();
        if (!com.atom.chat.util.DataMigration.allowPersonalPath(dir) || !Files.isDirectory(dir)) return;
        long now = System.currentTimeMillis();
        long limit = days * 86_400_000L;
        Path current = HistoryStore.file(key);
        try (var stream = Files.list(dir)) {
            for (Path file : (Iterable<Path>) stream::iterator) {
                if (!permit.active()) return;
                if (file.equals(current) || HistoryStore.isLegacyMultiplayerFile(file)) continue;
                try {
                    if (now - Files.getLastModifiedTime(file).toMillis() > limit) {
                        com.atom.chat.util.DataMigration.noLinks(file);
                        if (!permit.delete(file, () -> Files.deleteIfExists(file))) return;
                    }
                } catch (IOException ignored) {
                    // A locked or racing file must not fail the current world's load.
                }
            }
        } catch (IOException ignored) {
            // Best effort, as before.
        }
    }

    private static Entry toEntry(ChatMessage m, HolderLookup.Provider lookup, PlayerRef partner) {
        String comp = encode(m.getComponent(), lookup);
        String sender = m.getSenderName();
        String body = m.getContentText();
        // Persist resolved runs when the original text cannot locate them uniquely.
        boolean preserve = m.hasCapturedPresentation() || !m.isSystem() && (m.isIdentityUnknown()
                || !uniqueWithin(m.getRawText(), sender) || !uniqueWithin(m.getRawText(), body));
        String senderComp = preserve && !m.isSystem() ? encode(m.getSenderRich().toText(), lookup) : null;
        String bodyComp = preserve ? encode(m.getContentRich().withoutAutoLinks().toText(), lookup) : null;
        UUID uuid = m.getSenderUuid();
        return new Entry(m.getTimestamp(), partner != null, partner == null ? null : peerKey(partner), m.isOwn(), m.isSystem(),
                m.getQuoteName(), m.getQuoteText(),
                uuid != null ? uuid.toString() : null,
                sender, m.isIdentityUnknown() ? "" : m.getProfileName(), body, comp, senderComp, bodyComp, m.nativeMeta(),
                partner == null ? null : partner.realName()).withBroadcastId(m.broadcastId()).withEntitySpeaker(m.entitySpeaker()).withCard(m.getCard());
    }

    private static ChatMessage fromEntry(Entry e, HolderLookup.Provider lookup) {
        Component component = decode(e.componentJson, lookup);
        if (component == null) {
            // Plain-text fallback: the line is still worth showing.
            component = Component.literal(e.contentText != null ? e.contentText : "");
        }
        UUID uuid = null;
        if (e.senderUuid != null) {
            try {
                uuid = UUID.fromString(e.senderUuid);
            } catch (IllegalArgumentException ignored) {
                uuid = null;
            }
        }
        Component sender = decode(e.senderComponentJson, lookup);
        Component body = decode(e.bodyComponentJson, lookup);
        ChatMessage restored = new ChatMessage(component, e.own, e.system, e.quoteName, e.quoteText,
                uuid, e.senderName, e.profileName, e.contentText,
                sender == null ? null : RichText.of(sender), body == null ? null : RichText.of(body).linkifyUrls(), e.timestamp).retainPresentation(sender != null || body != null).withNativeMeta(e.nativeMeta);
        return com.atom.chat.chat.NativeMessageSync.loaded(restored,com.atom.chat.chat.NativeMessageBridge.tick()).withCard(e.card()).withBroadcastId(e.broadcastId()).withEntitySpeaker(e.entitySpeaker());
    }

    private static boolean uniqueWithin(String line, String part) {
        if (part == null || part.isEmpty()) return true;
        int first = line.indexOf(part);
        return first >= 0 && line.indexOf(part, first + 1) < 0;
    }

    public static String encodeNative(Component value){
        var registries=lookup(Minecraft.getInstance());
        return encode(value,registries==null?HolderLookup.Provider.create(java.util.stream.Stream.empty()):registries);
    }
    public static Component decodeNative(String value){
        var registries=lookup(Minecraft.getInstance());
        return decode(value,registries==null?HolderLookup.Provider.create(java.util.stream.Stream.empty()):registries);
    }

    private static String encode(Component value, HolderLookup.Provider lookup) {
        if (value == null || lookup == null) return null;
        try {
            return com.atom.chat.platform.ComponentJson.toJson(value, lookup);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static Component decode(String json, HolderLookup.Provider lookup) {
        if (json == null || lookup == null) return null;
        try {
            return com.atom.chat.platform.ComponentJson.fromJson(json, lookup);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    private static String peerKey(PlayerRef partner) {
        return partner.uuid() != null ? partner.uuid().toString() : partner.realName();
    }

    private static String recognitionKeyFor(Minecraft client) {
        if (client.getSingleplayerServer() != null) return com.atom.chat.chat.RecognitionServerKey.singleplayer(client.getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT));
        return client.getCurrentServer() == null ? null
                : com.atom.chat.chat.RecognitionServerKey.multiplayer(client.getCurrentServer().ip);
    }

    private static String keyFor(Minecraft client) {
        boolean singleplayer = client.getSingleplayerServer() != null;
        String levelName = null;
        if (singleplayer) {
            try {
                levelName = client.getSingleplayerServer().getWorldData().getLevelName();
            } catch (Exception ignored) {
                levelName = null;
            }
        }
        var server = client.getCurrentServer();
        return HistoryStore.keyFor(singleplayer, levelName, server == null ? null : server.ip);
    }

    private static HolderLookup.Provider lookup(Minecraft client) {
        if (client == null) {
            return null;
        }
        try {
            if (client.level != null) {
                return client.level.registryAccess();
            }
        } catch (Exception ignored) {
            // fall through
        }
        return null;
    }
}
