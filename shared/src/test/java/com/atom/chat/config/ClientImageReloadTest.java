package com.atom.chat.config;

import com.atom.chat.avatar.AvatarImage;
import com.atom.chat.avatar.AvatarStore;
import com.atom.chat.banner.BannerImage;
import com.atom.chat.banner.BannerStore;
import com.atom.chat.emote.EmoteImageCache;
import com.atom.chat.emote.EmoteStore;
import com.atom.chat.image.ClientImageFile;
import com.atom.chat.pack.PackBuilder;
import com.atom.chat.pack.PackKeys;
import com.atom.chat.pack.PackManifestFile;
import com.atom.chat.pack.ServerPack;
import com.atom.chat.pack.ServerPackStore;
import com.atom.chat.platform.Platform;
import com.atom.chat.ui.EmojiPanel;
import com.atom.chat.util.CacheDirs;
import io.github.humbleui.skija.Image;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import static org.junit.jupiter.api.Assertions.*;

class ClientImageReloadTest {
    @TempDir Path root;
    private final LinkedBlockingQueue<Runnable> client = new LinkedBlockingQueue<>();
    private Object provider, config, previousPack;
    private Path previousBanner, avatar, banner, sticker;
    private EmojiPanel panel;
    private final List<EmoteStore.Sticker> selections = new java.util.ArrayList<>();
    private final List<Path> pathUploads = new java.util.ArrayList<>();
    private AvatarStore store;
    private EmoteStore files;
    private EmoteImageCache cache;

    private static java.lang.reflect.Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static byte[] png(int side) throws Exception {
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB), "png", bytes);
        return bytes.toByteArray();
    }

    @BeforeEach void setup() throws Exception {
        provider = field(Platform.class, "provider").get(null);
        config = field(AtomChatConfig.class, "instance").get(null);
        previousPack = ServerPackStore.current();
        ServerPackStore.clear();
        previousBanner = (Path) field(BannerStore.class, "dir").get(null);
        Platform.install(new Platform.Provider() {
            public Path gameDir() { return root; }
            public Path configDir() { return root.resolve("config"); }
            public boolean isModLoaded(String id) { return false; }
        });
        field(AtomChatConfig.class, "instance").set(null, new AtomChatConfig());
        avatar = Files.createDirectories(CacheDirs.avatarDir()).resolve("avatar.png");
        banner = Files.createDirectories(CacheDirs.bannerDir()).resolve("banner.png");
        sticker = Files.createDirectories(CacheDirs.emotesDir()).resolve("smile.png");
        replace(png(8));
        BannerStore.init(CacheDirs.bannerDir());
        // Gradle supplies Skija directly without running the AtomLib game initializer.
        ClientHotReload.start(client::add, () -> {
            try (var data = io.github.humbleui.skija.Data.makeFromBytes(new byte[]{1})) {
                return data != null;
            }
        });
        store = new AvatarStore(CacheDirs.avatarDir());
        panel = new EmojiPanel(new EmojiPanel.Host() {
            public void insert(String text) {}
            public void sendSticker(Path file) { pathUploads.add(file); }
            public void pickEmoteFile() {}
        });
        files = (EmoteStore) field(EmojiPanel.class, "emoteStore").get(panel);
        cache = (EmoteImageCache) field(EmojiPanel.class, "emoteImageCache").get(panel);
        ClientHotReload.attach(this, panel.bindStickerUpload(selections::add));
        field(EmojiPanel.class, "tab").set(panel, 2);
        panel.toggle();
        await(() -> ready(8));
    }

    @AfterEach void cleanup() throws Exception {
        ClientHotReload.detach(this);
        ClientHotReload.stop();
        if (panel != null) panel.dispose();
        client.forEach(Runnable::run);
        AvatarImage.release();
        BannerImage.release();
        BannerStore.init(previousBanner);
        field(ServerPackStore.class, "current").set(null, previousPack);
        field(Platform.class, "provider").set(null, provider);
        field(AtomChatConfig.class, "instance").set(null, config);
    }

    private boolean ready(int side) {
        Image a = AvatarImage.current(store.current()), b = BannerImage.current(BannerStore.current());
        Image e = files.count() == 1 ? cache.image(sticker.toFile()) : null;
        return a != null && b != null && e != null
                && a.getWidth() == side && b.getWidth() == side && e.getWidth() == side;
    }

    private void replace(byte[] bytes) throws Exception {
        Files.write(avatar, bytes);
        Files.write(banner, bytes);
        Files.write(sticker, bytes);
    }

    private void await(BooleanSupplier condition) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < until, "timed out waiting for image publication");
            var task = client.poll(30, TimeUnit.MILLISECONDS);
            if (task != null) task.run();
        }
    }

    @Test void truncatedReplacementRetainsAllThreeDisplayedImagesUntilRepair() throws Exception {
        Image a = AvatarImage.current(store.current()), b = BannerImage.current(BannerStore.current());
        Image e = cache.image(sticker.toFile());
        byte[] next = png(17);
        replace(Arrays.copyOf(next, next.length - 4));
        var refresh = client.poll(6, TimeUnit.SECONDS);
        assertNotNull(refresh);
        refresh.run();
        waitForReads();
        while (!client.isEmpty()) client.remove().run();
        assertAll(() -> assertSame(a, AvatarImage.current(store.current())),
                () -> assertSame(b, BannerImage.current(BannerStore.current())),
                () -> assertSame(e, cache.image(sticker.toFile())));
        replace(next);
        await(() -> ready(17));
        assertTrue(a.isClosed() && b.isClosed() && e.isClosed());
        Files.delete(avatar);
        Files.delete(banner);
        Files.delete(sticker);
        await(() -> !store.isSet() && !BannerStore.isSet() && files.count() == 0);
    }

    private void install(int side) throws Exception {
        Path packs = root.resolve("packs");
        String key = PackKeys.serverKey("test.example");
        byte[] bytes = png(side);
        var entry = new ServerPack.FileEntry("remote.png", ServerPack.sha256Hex(bytes), bytes.length);
        var pack = PackBuilder.fromFiles(List.of(entry), List.of(), "Server", "", null);
        PackManifestFile.install(packs, key, pack, Map.of(entry.name(), bytes));
        ServerPackStore.refresh(packs, key);
        ClientHotReload.serverEmotesChanged();
    }

    @Test void installedPackRefreshesOpenGridWithoutDroppingLocalImagesAndClearsOnDisconnect() throws Exception {
        var local = cache.image(sticker.toFile());
        install(11);
        await(() -> files.serverCount() == 1);
        var remote = files.serverList().get(0);
        var first = cache.image(remote);
        assertEquals(11, first.getWidth());
        install(18);
        await(() -> cache.image(remote) != first);
        assertTrue(first.isClosed());
        assertEquals(18, cache.image(remote).getWidth());
        assertSame(local, cache.image(sticker.toFile()));
        ServerPackStore.clear();
        ClientHotReload.serverEmotesChanged();
        await(() -> files.serverCount() == 0);
        assertSame(local, cache.image(sticker.toFile()));
    }

    private void waitForReads() throws Exception {
        var done = new CountDownLatch(1);
        ClientHotReload.prepareEmotes(root, () -> {
            done.countDown();
            return null;
        }, ignored -> {}, ignored -> {});
        assertTrue(done.await(10, TimeUnit.SECONDS));
    }

    private void queueProfileRefresh() throws Exception {
        var live = field(ClientHotReload.class, "active").get(null);
        ((ConfigFileWatcher) field(ClientHotReload.class, "watcher").get(live)).close();
        var changed = ClientHotReload.class.getDeclaredMethod("changed", Set.class);
        changed.setAccessible(true);
        changed.invoke(live, Set.of(avatar.getParent(), banner.getParent()));
    }

    @Test void clientPublishesPreparedPixelsWithoutRereadingFiles() throws Exception {
        replace(png(19));
        queueProfileRefresh();
        panel.localEmotesChanged();
        waitForReads();
        assertTrue(ready(8), "a worker cannot replace images before the client commits");
        replace(new byte[]{1});
        while (!client.isEmpty()) client.remove().run();
        assertTrue(ready(19));
    }

    @Test void stoppingClosesQueuedImagesEvenIfTheClientQueueNeverRuns() throws Exception {
        var pending = new java.util.concurrent.atomic.AtomicReference<Image>();
        ClientHotReload.prepareEmotes(root, () -> {
            var prepared = ClientImageFile.decode(png(5));
            pending.set(prepared);
            return prepared;
        }, image -> fail("stopped client published an image"), Image::close);
        waitForReads();
        assertFalse(pending.get().isClosed());
        ClientHotReload.stop();
        assertTrue(pending.get().isClosed());
        while (!client.isEmpty()) client.remove().run();
    }

    @Test void laterFailureAndDisposalRejectAnEarlierQueuedResult() throws Exception {
        replace(png(13));
        queueProfileRefresh();
        panel.localEmotesChanged();
        waitForReads();
        replace(new byte[]{1});
        queueProfileRefresh();
        panel.dispose();
        waitForReads();
        while (!client.isEmpty()) client.remove().run();
        assertEquals(8, AvatarImage.current(store.current()).getWidth());
        assertEquals(8, BannerImage.current(BannerStore.current()).getWidth());
        assertNull(cache.image(sticker.toFile()));
    }

    private void clickFirstSticker() throws Exception {
        var layout = com.atom.chat.ui.UiLayout.of(15, 15, 420, 780);
        var x = EmojiPanel.class.getDeclaredMethod("panelX", com.atom.chat.ui.UiLayout.class);
        var y = EmojiPanel.class.getDeclaredMethod("panelY", com.atom.chat.ui.UiLayout.class);
        var click = EmojiPanel.class.getDeclaredMethod("emotePanelClick",
                com.atom.chat.ui.UiLayout.class, float.class, float.class);
        x.setAccessible(true);
        y.setAccessible(true);
        click.setAccessible(true);
        click.invoke(panel, layout, (float) x.invoke(null, layout) + com.atom.lib.design.atomchat.UiTokens.EMOJI_PANEL_PAD + 5,
                (float) y.invoke(null, layout) + com.atom.lib.design.atomchat.UiTokens.EMOJI_TAB_H + 10);
    }

    @Test void rejectedReplacementNeverLeavesTheGridAsAnUncheckedPath() throws Exception {
        Image accepted = cache.image(sticker.toFile());
        byte[] replacement = png(19);
        Files.write(sticker, Arrays.copyOf(replacement, replacement.length - 4));
        panel.localEmotesChanged();
        waitForReads();
        while (!client.isEmpty()) client.remove().run();
        assertSame(accepted, cache.image(sticker.toFile()));
        clickFirstSticker();
        assertTrue(pathUploads.isEmpty(), "unverified upload would read the rejected replacement " + pathUploads);
        assertEquals(1, selections.size());
        var old = selections.get(0);
        assertEquals(8, old.width());
        assertEquals(sticker, old.file());
        assertThrows(java.io.IOException.class, old::readVerified);

        Files.write(sticker, replacement);
        panel.toggle();
        await(() -> cache.image(sticker.toFile()) != accepted);
        clickFirstSticker();
        assertEquals(2, selections.size());
        assertThrows(java.io.IOException.class, old::readVerified, "a queued click must not follow a later acceptance");
        assertEquals(19, selections.get(1).width());
        assertArrayEquals(replacement, selections.get(1).readVerified());
    }

    @Test void incompleteStickerCannotHideHealthyAdditionsOrSurviveARealDeletion() throws Exception {
        Image old = cache.image(sticker.toFile());
        Files.write(sticker, new byte[]{1});
        Path added = Files.write(sticker.resolveSibling("other.png"), png(9));
        await(() -> files.count() == 2);
        assertSame(old, cache.image(sticker.toFile()));
        assertEquals(9, cache.image(added.toFile()).getWidth());
        Files.delete(sticker);
        await(() -> files.count() == 1);
        assertEquals(List.of(added.toFile()), files.list());
        assertTrue(old.isClosed());
    }

    @Test void truncatedContainersAndBadChunkChecksumsAreRejected() throws Exception {
        byte[] bad = png(9);
        bad[bad.length - 13] ^= 1;
        assertThrows(java.io.IOException.class, () -> ClientImageFile.decode(bad));
        try (var input = getClass().getResourceAsStream("/atomchat/animated_3frames.gif")) {
            byte[] gif = input.readAllBytes();
            try (Image first = ClientImageFile.decode(gif)) {
                assertTrue(first.getWidth() > 0);
            }
            assertThrows(java.io.IOException.class, () -> ClientImageFile.decode(Arrays.copyOf(gif, gif.length - 1)));
        }
        try (Image original = ClientImageFile.decode(png(13));
             var data = original.encodeToData(io.github.humbleui.skija.EncodedImageFormat.WEBP, 80)) {
            byte[] webp = data.getBytes();
            try (Image frame = ClientImageFile.decode(webp)) {
                assertEquals(13, frame.getWidth());
            }
            assertThrows(java.io.IOException.class, () -> ClientImageFile.decode(Arrays.copyOf(webp, webp.length - 1)));
        }
        try (var input = getClass().getResourceAsStream("/com/atom/chat/config/sample-emote.jpg")) {
            byte[] jpeg = input.readAllBytes();
            try (Image frame = ClientImageFile.decode(jpeg)) {
                assertTrue(frame.getHeight() > 0);
            }
            assertThrows(java.io.IOException.class, () -> ClientImageFile.decode(Arrays.copyOf(jpeg, jpeg.length - 1)));
        }
    }
}
