package com.atom.chat.net;

import com.atom.chat.chat.MessageTemplate;
import com.atom.chat.chat.ServerTemplateStore;
import com.atom.chat.config.AdminProtocol;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.ClientHotReload;
import com.atom.chat.pack.ServerPack;
import com.atom.chat.pack.ServerPackStore;
import com.atom.chat.platform.Platform;
import com.atom.chat.util.CacheDirs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class PackReceptionTest {
    @TempDir Path root;
    private final Map<Field, Object> previous = new LinkedHashMap<>();
    private final List<PackMessage.C2S> packets = new ArrayList<>();
    private final LinkedBlockingQueue<Runnable> clientTasks = new LinkedBlockingQueue<>();
    private final List<String> grid = new ArrayList<>();
    private final LinkedBlockingQueue<Runnable> backgroundCallbacks = new LinkedBlockingQueue<>();
    private final AtomChatConfig config = new AtomChatConfig();

    private Field preserve(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        previous.put(field, field.get(null));
        return field;
    }

    @BeforeEach void setup() throws Exception {
        preserve(Platform.class, "provider");
        preserve(Host.class, "client");
        preserve(Net.class, "client");
        preserve(ServerTemplateStore.class, "rules");
        preserve(ServerPackStore.class, "current");
        preserve(ServerPackStore.class, "publicAvatar");
        preserve(AtomChatConfig.class, "instance").set(null, config);
        Platform.install(new Platform.Provider() {
            public Path gameDir() { return root; }
            public Path configDir() { return root.resolve("config"); }
            public boolean isModLoaded(String id) { return false; }
        });
        Host.installClientSide(new Host.ClientSide() {
            public void execute(Runnable task) { clientTasks.add(task); }
            public String serverAddress() { return "localhost:49262"; }
            public String levelName() { return null; }
        });
        Net.installClientSide(new Net.ClientSide() {
            public boolean canSendToServer(PackMessage.C2S message) { return true; }
            public void sendToServer(PackMessage.C2S message) { packets.add(message); }
        });
        ServerPackStore.clear();
        ConfigAdminClient.onDisconnect();
        config.serverPacksEnabled = false;
    }

    @AfterEach void restore() throws Exception {
        for (Runnable task; (task = backgroundCallbacks.poll()) != null;) task.run();
        ClientHotReload.detach(this);
        ClientHotReload.stop();
        PackSyncClient.onDisconnect();
        ConfigAdminClient.onDisconnect();
        for (var field : previous.entrySet()) field.getKey().set(null, field.getValue());
    }

    @Test void disabledJoinAndRepeatedOptInSubscribeOnceAndClearTemplatesOnOptOut() {
        List<String> admin = new ArrayList<>();
        Runnable tick = () -> {
            PackSyncClient.tick();
            ConfigAdminClient.updateReception(config.serverPacksEnabled, true, request -> admin.add(request.action()));
        };
        PackSyncClient.onJoin();
        ConfigAdminClient.onJoin();
        tick.run();
        assertTrue(packets.isEmpty());
        assertTrue(admin.isEmpty());
        config.serverPacksEnabled = true;
        tick.run();
        tick.run();
        assertEquals(List.of(new PackMessage.Hello()), packets);
        assertEquals(List.of("hello", "public_avatar_watch"), admin);
        assertTrue(ServerTemplateStore.install(List.of(new MessageTemplate("x", "X",
                MessageTemplate.Kind.PUBLIC, "{sender}: {message}", true))));
        config.serverPacksEnabled = false;
        tick.run();
        tick.run();
        assertTrue(ServerTemplateStore.rules().isEmpty());
        assertEquals(List.of("hello", "public_avatar_watch", "public_avatar_unwatch"), admin);
        config.serverPacksEnabled = true;
        tick.run();
        tick.run();
        assertEquals(2, Collections.frequency(admin, "hello"));
        assertEquals(2, Collections.frequency(admin, "public_avatar_watch"));
        assertEquals(List.of(new PackMessage.Hello(), new PackMessage.Hello()), packets);
    }

    @Test void legacyServerReceivesOnlySupportedPackMessagesAndLateAdminChannelRecovers() {
        var admin = new ArrayList<AdminProtocol.Request>();
        config.serverPacksEnabled = true;
        PackSyncClient.onJoin();
        ConfigAdminClient.onJoin();
        ConfigAdminClient.updateReception(true, false, admin::add);
        ConfigAdminClient.updateReception(true, false, admin::add);
        assertTrue(admin.isEmpty());
        assertEquals(List.of(new PackMessage.Hello()), packets);
        ConfigAdminClient.updateReception(true, true, admin::add);
        ConfigAdminClient.updateReception(true, true, admin::add);
        assertEquals(List.of("hello", "public_avatar_watch"), admin.stream().map(AdminProtocol.Request::action).toList());
        ConfigAdminClient.updateReception(true, false, admin::add);
        assertEquals(2, admin.size(), "lost channels cannot receive an unwatch message");
        ConfigAdminClient.updateReception(true, true, admin::add);
        assertEquals(2, admin.stream().filter(request -> request.action().equals("hello")).count());
        ConfigAdminClient.onDisconnect();
        PackSyncClient.onDisconnect();
        config.serverPacksEnabled = false;
        PackSyncClient.tick();
        config.serverPacksEnabled = true;
        PackSyncClient.tick();
        assertEquals(1, packets.size(), "no handshake from the title screen");
    }

    private void observeGrid() throws Exception {
        // Creating the shared parent after subscribing would also signal a local emote change.
        Files.createDirectories(CacheDirs.packsRoot());
        Thread client = Thread.currentThread();
        ClientHotReload.start(task -> {
            if (Thread.currentThread() == client) task.run();
            else backgroundCallbacks.add(task);
        });
        ClientHotReload.attach(this, () -> {
            assertSame(client, Thread.currentThread());
            grid.add(ServerPackStore.current().packHash());
        });
    }

    private void completeOnClient() throws Exception {
        var task = clientTasks.poll(5, TimeUnit.SECONDS);
        assertNotNull(task, "missing pack completion");
        task.run();
    }

    private PackMessage.Manifest manifest(byte[] image) {
        var files = image == null ? List.<ServerPack.FileEntry>of()
                : List.of(new ServerPack.FileEntry("wave.png", ServerPack.sha256Hex(image), image.length));
        String hash = ServerPack.hashOf(ServerPack.canonical(files, List.of(), "fixture", null));
        return PackMessage.manifestOf(new ServerPack(hash, files, List.of(), "fixture", null));
    }

    private void download(byte[] data) throws Exception {
        var incoming = manifest(data);
        int before = grid.size();
        PackSyncClient.onManifest(incoming);
        completeOnClient();
        assertEquals(new PackMessage.Need(List.of("wave.png")), packets.get(packets.size() - 1));
        PackSyncClient.onChunk(new PackMessage.Chunk("wave.png", 0, data.length, data));
        PackSyncClient.onDone(1);
        assertEquals(before, grid.size(), "the worker cannot publish the grid");
        completeOnClient();
        assertEquals(before + 1, grid.size());
        assertEquals(incoming.packHash(), grid.get(before));
        assertArrayEquals(data, Files.readAllBytes(ServerPackStore.current().emotesDir().resolve("wave.png")));
    }

    @Test void installedReplacedCachedAndClearedPacksNotifyTheAttachedGridOnClientThread() throws Exception {
        observeGrid();
        PackSyncClient.onJoin();
        config.serverPacksEnabled = true;
        PackSyncClient.tick();
        download(new byte[]{1,2,3});
        byte[] replaced = {4,5,6};
        download(replaced);
        PackSyncClient.onDisconnect();
        assertEquals("", grid.get(grid.size() - 1));
        PackSyncClient.onJoin();
        assertEquals(manifest(replaced).packHash(), grid.get(grid.size() - 1));
        int count = grid.size();
        PackSyncClient.onManifest(manifest(replaced));
        completeOnClient();
        assertEquals(count + 1, grid.size());
        var empty = manifest(null);
        PackSyncClient.onManifest(empty);
        completeOnClient();
        completeOnClient();
        assertEquals(empty.packHash(), grid.get(grid.size() - 1));
        assertEquals(0, ServerPackStore.current().emoteCount());
        PackSyncClient.onManifest(PackMessage.disabledManifest());
        assertEquals("", grid.get(grid.size() - 1));
        download(replaced);
        ServerPackStore.clear(); // The in-game switch clears the view before the next tick.
        config.serverPacksEnabled = false;
        PackSyncClient.tick();
        assertEquals("", grid.get(grid.size() - 1));
    }

    @Test void queuedCompletionCannotRestoreAnOptedOutGrid() throws Exception {
        observeGrid();
        config.serverPacksEnabled = true;
        PackSyncClient.onJoin();
        PackSyncClient.onManifest(manifest(null));
        completeOnClient();
        var pending = clientTasks.poll(5, TimeUnit.SECONDS);
        assertNotNull(pending);
        config.serverPacksEnabled = false;
        PackSyncClient.tick();
        int count = grid.size();
        pending.run();
        assertEquals(count, grid.size());
        assertFalse(ServerPackStore.current().isPresent());
    }
}
