package com.atom.chat.wallpaper;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.util.DataMigration;
import io.github.humbleui.skija.Image;
import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;

/** Native preview bitmaps owned by the settings screen, with disk reads and decode off the paint thread. */
public final class WallpaperThumbnails {
    private static final int MAX_SIDE = 384;
    private static final int MAX_ENTRIES = 36;
    private static final Map<Key, Entry> CACHE = new LinkedHashMap<>(16, .75F, true);
    private static final java.util.concurrent.Executor WORKER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "AtomChat-PresetThumbnail");
        thread.setDaemon(true);
        return thread;
    });

    private record Key(Path path, String identity) {}
    private static final class Entry {
        private Image image;
        void close() { if (image != null) image.close(); }
    }

    private WallpaperThumbnails() {}

    public static synchronized Image image(WallpaperStore.Source source) {
        if (source == null || source.path() == null) return null;
        var key = new Key(source.path(), source.identity());
        Entry present = CACHE.get(key);
        if (present != null) return present.image;
        var pending = new Entry();
        CACHE.put(key, pending);
        if (CACHE.size() > MAX_ENTRIES) {
            var oldest = CACHE.values().iterator();
            oldest.next().close();
            oldest.remove();
        }
        WORKER.execute(() -> load(key, pending));
        return null;
    }

    private static void load(Key key, Entry pending) {
        synchronized (WallpaperThumbnails.class) {
            if (CACHE.get(key) != pending) return;
        }
        Image image = null;
        try {
            DataMigration.noLinks(key.path());
            byte[] bytes = WallpaperStore.readThumbnailSource(key.path(), key.identity());
            image = WallpaperImage.downscale(Image.makeFromEncoded(bytes), MAX_SIDE);
        } catch (IOException | RuntimeException | LinkageError failure) {
            AtomChat.LOGGER.debug(AtomChatLog.message("resource", "Could not load preset wallpaper thumbnail"), failure);
        }
        synchronized (WallpaperThumbnails.class) {
            if (CACHE.get(key) == pending) pending.image = image;
            else if (image != null) image.close();
        }
    }

    public static synchronized void evict(WallpaperStore.Source source) {
        if (source == null || source.path() == null) return;
        Entry entry = CACHE.remove(new Key(source.path(), source.identity()));
        if (entry != null) entry.close();
    }

    public static synchronized void release() {
        CACHE.values().forEach(Entry::close);
        CACHE.clear();
        WallpaperPresets.releasePrepared();
        WallpaperImage.releasePrevious();
    }
}
