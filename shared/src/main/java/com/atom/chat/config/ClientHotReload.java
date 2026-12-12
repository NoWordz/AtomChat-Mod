package com.atom.chat.config;

import com.atom.chat.AtomChat;
import com.atom.chat.api.card.CardRuleEngine;
import com.atom.chat.avatar.AvatarImage;
import com.atom.chat.avatar.AvatarStore;
import com.atom.chat.banner.BannerImage;
import com.atom.chat.banner.BannerStore;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.platform.Platform;
import com.atom.chat.theme.AppearancePresetStore;
import com.atom.chat.theme.AppearancePresetStore.ImportIssue;
import com.atom.chat.util.CacheDirs;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.chat.wallpaper.WallpaperThumbnails;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Client lifetime, independent of chat screens and connections to individual worlds. */
public final class ClientHotReload {
    private static volatile ClientHotReload active;
    private final Executor client;
    private final java.util.function.BooleanSupplier nativeReady;
    private volatile boolean resourcesReady;
    private boolean systemFont;
    private boolean presetsChangedWhileWaiting;
    private final Path settings = Platform.configDir().resolve("atomchat/atomchat-client.json");
    private final Path rules = settings.resolveSibling("card_rules.json");
    private final Path data = CacheDirs.clientDataPath();
    private final Path presets = CacheDirs.presetsDir();
    private final Path wallpaper = CacheDirs.wallpaperDir();
    private final Path avatar = CacheDirs.avatarDir();
    private final Path banner = CacheDirs.bannerDir();
    private final Path emotes = CacheDirs.emotesDir();
    private final AtomicLong scanNumber = new AtomicLong();
    private final ConfigFileWatcher watcher;
    private Set<ImportIssue> reported = Set.of();
    private ImportIssue notification;
    // A stopped game may never drain its client queue. Exactly one side owns each prepared image.
    private final Set<Runnable> pendingImages = ConcurrentHashMap.newKeySet();
    private final AtomicLong avatarScan = new AtomicLong(), bannerScan = new AtomicLong();
    private final ExecutorService images = Executors.newSingleThreadExecutor(task -> {
        var worker = new Thread(task, "AtomChat-ClientImages");
        worker.setDaemon(true);
        return worker;
    });
    private Runnable refreshEmotes;
    private Object screen;

    private ClientHotReload(Executor client, java.util.function.BooleanSupplier nativeReady) {
        this.nativeReady = nativeReady;
        systemFont = AtomChatConfig.systemFontActive();
        this.client = client;
        watcher = new ConfigFileWatcher("ClientConfig", List.of(settings, rules, data, presets,
                wallpaper, avatar, banner, emotes), this::changed);
    }

    public static void start(Executor client) {
        start(client, com.atom.chat.render.SkiaSupport::available);
    }

    static void start(Executor client, java.util.function.BooleanSupplier nativeReady) {
        stop();
        ClientConfigSync.start();
        active = new ClientHotReload(client, nativeReady);
        AvatarStore.watch(active.avatar);
        pollResources();
    }

    /** Called on the client thread at startup and on every tick, including after a native retry. */
    public static void pollResources() {
        var self = active;
        if (self == null) return;
        if (!self.resourcesReady) {
            if (!self.nativeReady.getAsBoolean()) return;
            self.startResources();
        }
        boolean system = AtomChatConfig.systemFontActive();
        if (self.systemFont != system) {
            self.systemFont = system;
            com.atom.chat.render.NativeFontRenderer.invalidate();
        }
    }

    private synchronized void startResources() {
        if (resourcesReady || active != this) return;
        AppearancePresetStore.get().refresh();
        WallpaperStore.refresh();
        reloadProfileImage(true);
        reloadProfileImage(false);
        resourcesReady = true;
        if (presetsChangedWhileWaiting) {
            long number = scanNumber.incrementAndGet();
            images.execute(() -> scan(number, null));
        }
    }

    private synchronized boolean canDecode(boolean presetsChanged) {
        if (!resourcesReady) presetsChangedWhileWaiting |= presetsChanged;
        return resourcesReady && active == this;
    }

    public static void stop() {
        var old = active;
        active = null;
        if (old != null) {
            old.watcher.close();
            old.images.shutdownNow();
            for (var release : old.pendingImages) {
                if (old.pendingImages.remove(release)) release.run();
            }
            AvatarStore.watch(null);
            AvatarImage.release();
            BannerImage.release();
        }
        ClientConfigSync.stop();
    }

    public static void attach(Object owner, Runnable emotes) {
        var self = active;
        if (self == null) return;
        self.screen = owner;
        self.refreshEmotes = emotes;
    }

    public static void detach(Object owner) {
        var self = active;
        if (self == null || self.screen != owner) return;
        self.screen = null;
        self.refreshEmotes = null;
        ClientConfigSync.editing(false);
    }

    public static void editing(boolean active) { ClientConfigSync.editing(active); }
    public static boolean conflict() { return ClientConfigSync.takePrompt(); }
    public static void cancelPreview(AtomChatConfig config) { ClientConfigSync.cancelPreview(config); }

    /** The index belongs to the list on which the editor opened, not the replacement list. */
    public static boolean handlePhraseEdit(List<String> original, int index, String draft) {
        return ClientConfigSync.handlePhraseEdit(original, index, draft);
    }
    public static void discardDraft() { ClientConfigSync.discardDraft(); }
    public static boolean overwrite() { return ClientConfigSync.overwrite(); }

    public static ImportIssue takeIssue() {
        var self = active;
        if (self == null) return null;
        ImportIssue issue = self.notification;
        self.notification = null;
        return issue;
    }

    private void onClient(Runnable task) {
        client.execute(() -> { if (active == this) task.run(); });
    }

    private static boolean includes(Set<Path> paths, Path path) {
        return paths.contains(path.toAbsolutePath().normalize());
    }

    private void changed(Set<Path> paths) {
        if (this != active) return;
        if (includes(paths, settings) || includes(paths, data)) {
            int oldCap = AtomChatConfig.get().emoteMax;
            ClientConfigSync.refresh(this::onClient);
            onClient(() -> {
                if (oldCap != AtomChatConfig.get().emoteMax && refreshEmotes != null) refreshEmotes.run();
            });
        }
        if (includes(paths, rules)) CardRuleEngine.reload();
        boolean presetsChanged = includes(paths, presets);
        if (!canDecode(presetsChanged)) return;
        if (presetsChanged) scan(scanNumber.incrementAndGet(), null);
        if (includes(paths, wallpaper)) WallpaperStore.refresh();
        if (includes(paths, avatar)) reloadProfileImage(true);
        if (includes(paths, banner)) reloadProfileImage(false);
        if (includes(paths, emotes)) onClient(this::notifyEmotes);
    }

    private void notifyEmotes() {
        if (refreshEmotes != null) refreshEmotes.run();
    }

    /** Called after a verified pack installation or removal, including disconnect. */
    public static void serverEmotesChanged() {
        var self = active;
        if (self != null) self.onClient(self::notifyEmotes);
    }

    private record Prepared(Path path, io.github.humbleui.skija.Image image) {
        void discard() { if (image != null) image.close(); }
    }

    private void reloadProfileImage(boolean portrait) {
        AtomicLong sequence = portrait ? avatarScan : bannerScan;
        long number = sequence.incrementAndGet();
        long revision = portrait ? AvatarStore.revision() : BannerStore.revision();
        Path directory = portrait ? avatar : banner;
        prepare(directory, () -> {
            if (sequence.get() != number) return null;
            Path file = portrait ? AvatarStore.scanExternal(directory) : BannerStore.scanExternal(directory);
            return new Prepared(file, portrait ? AvatarImage.prepare(file) : BannerImage.prepare(file));
        }, result -> {
            if (sequence.get() != number || revision != (portrait ? AvatarStore.revision() : BannerStore.revision())) {
                result.discard();
            } else if (portrait) {
                AvatarImage.publish(result.path(), result.image());
                AvatarStore.publish(directory, result.path());
            } else {
                BannerImage.publish(result.path(), result.image());
                BannerStore.publish(result.path());
            }
        }, Prepared::discard);
    }

    public static <T> void prepareEmotes(Path source, Callable<T> read, Consumer<T> publish, Consumer<T> discard) {
        var self = active;
        if (self != null) self.prepare(source, read, publish, discard);
    }

    private <T> void prepare(Path source, Callable<T> read, Consumer<T> publish, Consumer<T> discard) {
        try {
            images.execute(() -> {
                if (active != this) return;
                try {
                    T result = read.call();
                    if (result == null) return;
                    Runnable release = () -> discard.accept(result);
                    pendingImages.add(release);
                    if (active != this) {
                        if (pendingImages.remove(release)) release.run();
                        return;
                    }
                    try {
                        client.execute(() -> {
                            if (!pendingImages.remove(release)) return;
                            if (active == this) publish.accept(result);
                            else release.run();
                        });
                    } catch (RejectedExecutionException stopped) {
                        if (pendingImages.remove(release)) release.run();
                        throw stopped;
                    }
                } catch (Exception failure) {
                    if (active == this) AtomChat.LOGGER.warn(AtomChatLog.message(
                            "resource", "Keeping previous images after failed refresh of {}"), source, failure);
                }
            });
        } catch (RejectedExecutionException stopped) {
            if (active == this) throw stopped;
        }
    }

    private void scan(long number, AppearancePresetStore.Scan previous) {
        if (active != this || scanNumber.get() != number) return;
        var store = AppearancePresetStore.get();
        var scan = store.scanExternal();
        // A folder copied by Explorer can become visible before its manifest or image arrives.
        if (!scan.issues().isEmpty() && (previous == null || !previous.issues().equals(scan.issues())
                || !previous.unfinished().equals(scan.unfinished()))) {
            java.util.concurrent.CompletableFuture.delayedExecutor(1200, TimeUnit.MILLISECONDS)
                    .execute(() -> scan(number, scan));
            return;
        }
        onClient(() -> {
            if (scanNumber.get() != number || !store.publish(scan)) return;
            for (var old : scan.before()) {
                if (!scan.cards().contains(old)) WallpaperThumbnails.evict(old.source());
            }
            var errors = new LinkedHashSet<>(scan.issues());
            var fresh = errors.stream().filter(issue -> !reported.contains(issue)).toList();
            reported = errors;
            if (errors.isEmpty()) notification = null;
            if (!fresh.isEmpty()) {
                notification = fresh.size() == 1 ? fresh.get(0) : new ImportIssue("batch", Integer.toString(fresh.size()));
                for (var issue : fresh) AtomChat.LOGGER.warn(AtomChatLog.message(
                        "resource", "Preset import {}: {}"), issue.key(), issue.label());
            }
        });
    }
}
