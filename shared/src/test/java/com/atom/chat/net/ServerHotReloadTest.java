package com.atom.chat.net;

import com.atom.chat.chat.MessageTemplate;
import com.atom.chat.config.*;
import com.atom.chat.pack.PublicChatAvatar;
import com.atom.chat.platform.Platform;
import com.atom.chat.util.CacheDirs;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

class ServerHotReloadTest {
    @TempDir Path root;
    private final Object server = new Object(), operator = new Object(), legacy = new Object();
    private final UUID first = UUID.randomUUID(), second = UUID.randomUUID();
    private final Map<UUID,Object> online = new HashMap<>();
    private final Map<Object,List<PackMessage.Manifest>> offers = new HashMap<>();
    private final BlockingQueue<Runnable> serverQueue = new LinkedBlockingQueue<>();
    private final Map<Field,Object> prior = new HashMap<>();
    private Path config;

    private void preserve(Class<?> owner, String name) throws Exception {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        prior.put(field, field.get(null));
    }

    @BeforeEach void start() throws Exception {
        preserve(Platform.class, "provider");
        preserve(AtomChatServerConfig.class, "instance");
        preserve(Net.class, "server");
        preserve(Host.class, "server");
        Platform.install(new Platform.Provider() {
            public Path configDir() { return root.resolve("config"); }
            public Path gameDir() { return root; }
            public boolean isModLoaded(String id) { return false; }
        });
        online.put(first, operator);
        online.put(second, legacy);
        Host.installServerSide(new Host.ServerSide() {
            public UUID playerId(Object player) { return player == operator ? first : second; }
            public String playerName(Object player) { return player == operator ? "Operator" : "Legacy"; }
            public Object playerById(Object origin, UUID id) { return origin == server ? online.get(id) : null; }
            public Object serverOf(Object player) { return server; }
            public String motd(Object origin) { return "Test"; }
            public boolean dedicatedServer() { return true; }
        });
        Net.installServerSide((player, message) -> {
            if (message instanceof PackMessage.Manifest offer)
                offers.computeIfAbsent(player, ignored -> new ArrayList<>()).add(offer);
        });
        config = AtomChatServerConfig.path();
        Files.createDirectories(config.getParent());
        Files.writeString(config, "{}");
        ServerHotReload.start(server, serverQueue::add);
        PackSyncServer.onHello(operator);
        PackSyncServer.onHello(legacy);
    }

    @AfterEach void stop() throws Exception {
        ServerHotReload.stop(server);
        for (var entry : prior.entrySet()) entry.getKey().set(null, entry.getValue());
    }

    private void await(BooleanSupplier ready) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!ready.getAsBoolean() && System.nanoTime() < deadline) {
            var publish = serverQueue.poll(100, TimeUnit.MILLISECONDS);
            if (publish != null) publish.run();
        }
        assertTrue(ready.getAsBoolean(), "watcher did not publish the expected change");
    }

    private void send(Object player, boolean permitted, AdminProtocol.Request request) {
        for (var chunk : AdminProtocol.chunks(AdminProtocol.JSON.toJson(request)))
            ConfigAdminServer.receive(player, chunk, permitted);
    }

    private AdminProtocol.Request save(int version, String name) throws Exception {
        var settings = new AtomChatServerConfig();
        settings.packName = name;
        var assets = ServerHotReload.assets();
        return new AdminProtocol.Request("save", version, ServerResources.fingerprint(assets),
                ServerConfigValues.of(settings), assets, null);
    }

    @SuppressWarnings("unchecked")
    private List<AdminProtocol.Reply> replies(UUID player) throws Exception {
        var field = ConfigAdminServer.class.getDeclaredField("OUTGOING");
        field.setAccessible(true);
        var outgoing = (Map<UUID,Queue<AdminProtocol.Chunk>>) field.get(null);
        var receiver = new AdminProtocol.Receiver();
        List<AdminProtocol.Reply> result = new ArrayList<>();
        for (var chunk : outgoing.getOrDefault(player, new ArrayDeque<>())) {
            String json = receiver.offer(chunk, System.currentTimeMillis());
            if (json != null) result.add(AdminProtocol.JSON.fromJson(json, AdminProtocol.Reply.class));
        }
        return result;
    }

    @Test void pushesOnlyNegotiatedChannelsAndRejectsStaleAndUnauthorizedSaves() throws Exception {
        List<Boolean> media = new ArrayList<>();
        ServerHotReload.mediaHello(legacy, () -> media.add(AtomChatServerConfig.get().hostingEnabled));
        send(operator, false, new AdminProtocol.Request("hello", 0, null, null, null, null));
        int original = ConfigRevision.get();
        var external = new AtomChatServerConfig();
        external.packName = "external";
        external.phrases = List.of("hello");
        external.hostingEnabled = false;
        external.templates = List.of(new MessageTemplate("public", "Public", MessageTemplate.Kind.PUBLIC,
                "{sender}: {message}", true));
        String json = AdminProtocol.JSON.toJson(external);
        Files.move(Files.writeString(root.resolve("replacement"), json), config,
                StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        send(operator, true, save(original, "during debounce"));
        assertEquals(json, Files.readString(config));
        await(() -> ConfigRevision.get() != original);
        assertEquals(original + 1, ConfigRevision.get());
        for (var player : List.of(operator, legacy)) {
            assertEquals(2, offers.get(player).size());
            var offer = offers.get(player).get(1);
            assertEquals("external", offer.serverName());
            assertEquals(List.of("hello"), offer.phrases());
        }
        assertEquals(List.of(true, false), media);
        assertTrue(ConfigAdminServer.isTemplatePeer(operator));
        assertFalse(ConfigAdminServer.isTemplatePeer(legacy));
        assertEquals(external.templates, AtomChatServerConfig.get().templates);
        assertTrue(replies(second).isEmpty());
        var updates = replies(first).stream().filter(r -> "templates".equals(r.action())).toList();
        assertEquals(2, updates.size());
        assertEquals(external.templates, updates.get(1).templates());
        assertEquals(Integer.toString(original + 1), updates.get(1).error());
        assertNull(updates.get(1).snapshot());
        send(operator, true, save(original, "stale"));
        send(legacy, false, save(original + 1, "permission lost"));
        assertEquals(json, Files.readString(config));
        assertEquals("permission", replies(second).get(0).error());
        assertNull(replies(second).get(0).snapshot());
        var overwrite = save(original + 1, "my draft");
        send(legacy, true, save(original + 1, "other admin"));
        send(operator, true, overwrite);
        assertEquals("other admin", AtomChatServerConfig.get().packName);
        send(operator, true, save(ConfigRevision.get(), "my draft"));
        assertEquals("my draft", AtomChatServerConfig.get().packName);
        var echo = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(echo);
        echo.run();
        assertEquals(original + 3, ConfigRevision.get());
        assertEquals(4, offers.get(operator).size());
        online.remove(second);
        Files.writeString(config, "{\"packEnabled\":false}");
        await(() -> !AtomChatServerConfig.get().packEnabled);
        assertFalse(offers.get(operator).get(4).enabled());
        assertEquals(4, offers.get(legacy).size());
        Object replacement = new Object();
        online.put(second, replacement);
        PackSyncServer.onHello(replacement);
        assertFalse(offers.get(replacement).get(0).enabled());
    }

    private static byte[] png(int size) throws Exception {
        var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    @Test void acceptsDirectoryChangesWithoutPublishingHalfAnImage() throws Exception {
        var image = Files.createDirectories(CacheDirs.serverEmotesDir()).resolve("wave.png");
        var original = png(8);
        Files.write(image, original);
        await(() -> PackSyncServer.peek(server).files().size() == 1);
        var asset = ServerHotReload.assets().get(0);
        int revision = ConfigRevision.get();
        Files.write(image, Arrays.copyOf(original, original.length - 12));
        var broken = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(broken);
        broken.run();
        assertEquals(revision, ConfigRevision.get());
        assertArrayEquals(original, ServerHotReload.bytes(asset));
        assertEquals(2, offers.get(legacy).size());
        Files.write(image, png(10));
        await(() -> ConfigRevision.get() > revision);
        assertNotEquals(asset.hash(), ServerHotReload.assets().get(0).hash());
        Files.delete(image);
        await(() -> PackSyncServer.peek(server).files().isEmpty());
        byte[] icon = png(64);
        Files.write(root.resolve("server-icon.png"), icon);
        await(() -> Arrays.equals(icon, PackSyncServer.peek(server).icon()));
        var watch = new AdminProtocol.Request("public_avatar_watch", 0, null, null, null, null);
        send(operator, false, watch);
        String avatar = PublicChatAvatar.save(CacheDirs.publicChatAvatar(), "", png(96));
        await(() -> {
            try { return avatar.equals(ServerHotReload.avatarRevision()); }
            catch (Exception failure) { throw new AssertionError(failure); }
        });
        assertArrayEquals(icon, PackSyncServer.peek(server).icon());
        var avatars = replies(first).stream().filter(reply -> "public_avatar".equals(reply.action())).toList();
        assertEquals(2, avatars.size());
        assertEquals(watch.requestId(), avatars.get(1).requestId());
        assertEquals(avatar, avatars.get(1).asset().hash());
        assertTrue(replies(second).isEmpty());
        Files.delete(CacheDirs.publicChatAvatar());
        await(() -> {
            try { return ServerHotReload.avatar() == null; }
            catch (Exception failure) { throw new AssertionError(failure); }
        });
        assertNull(replies(first).get(replies(first).size()-1).asset());
    }

    @Test void configDeletionAndPartialWritesBlockSavingUntilRecovery() throws Exception {
        var original = ConfigRevision.get();
        Files.writeString(config, "{\"packName\":\"keep\"}");
        await(() -> ConfigRevision.get() != original);
        Files.delete(config);
        send(operator, true, save(ConfigRevision.get(), "overwrite"));
        assertFalse(Files.exists(config));
        var missing = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(missing);
        missing.run();
        Files.writeString(config, "{");
        var broken = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(broken);
        broken.run();
        send(operator, true, save(ConfigRevision.get(), "overwrite"));
        assertEquals("{", Files.readString(config));
        assertEquals("keep", AtomChatServerConfig.get().packName);
        assertEquals(original + 1, ConfigRevision.get());
        Files.writeString(config, "{\"packName\":\"restored\"}");
        await(() -> ConfigRevision.get() == original + 2);
        assertEquals("restored", AtomChatServerConfig.get().packName);
        assertEquals(3, offers.get(legacy).size());
    }

    @Test void legacyConfigWriteDoesNotSuppressPendingEmotePublication() throws Exception {
        var emote = Files.createDirectories(CacheDirs.serverEmotesDir()).resolve("wave.png");
        Files.write(emote, png(3));
        var publish = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(publish);
        assertTrue(AtomChatServerConfig.saveCurrent(save(ConfigRevision.get(), "legacy").values()));
        ServerHotReload.saved(null);
        publish.run();
        assertEquals("legacy", AtomChatServerConfig.get().packName);
        assertEquals("wave.png", PackSyncServer.peek(server).files().get(0).name());
        Files.delete(emote);
        ServerHotReload.rescan();
        assertTrue(PackSyncServer.peek(server).files().isEmpty());
    }

    @Test void stoppedWorldCannotPublishQueuedUpdates() throws Exception {
        Files.writeString(config, "{\"packName\":\"stale\"}");
        var pending = serverQueue.poll(5, TimeUnit.SECONDS);
        assertNotNull(pending);
        var active = ServerHotReload.class.getDeclaredField("active");
        var watcher = ServerHotReload.class.getDeclaredField("watcher");
        var worker = ConfigFileWatcher.class.getDeclaredField("worker");
        for (var field : List.of(active, watcher, worker)) field.setAccessible(true);
        Thread thread = (Thread) worker.get(watcher.get(active.get(null)));
        assertTrue(thread.isAlive());
        ServerHotReload.stop(server);
        thread.join(5_000);
        assertFalse(thread.isAlive());
        assertTrue(PackSyncServer.syncStates(server).isEmpty());
        Files.writeString(config, "{\"packName\":\"next\"}");
        ServerHotReload.start(server, serverQueue::add);
        pending.run();
        assertEquals("next", AtomChatServerConfig.get().packName);
        assertTrue(PackSyncServer.syncStates(server).isEmpty());
    }
}
