package com.atom.chat.emote;

import com.atom.chat.AtomChat;
import com.atom.chat.config.ClientHotReload;
import com.atom.chat.image.ClientImageFile;
import com.atom.chat.image.ImageBounds;
import com.atom.chat.emote.EmoteStore.Sticker;
import com.atom.chat.image.ImageLoader;
import com.atom.chat.pack.ServerPack;
import com.atom.chat.pack.ServerPackStore;
import com.atom.chat.util.DataMigration;
import io.github.humbleui.skija.Image;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Lazily decodes emote files into Skia images, cached by file.
 *
 * <p>The grid shows a single static frame (0.2.7 decision): an animated GIF is
 * decoded to its first frame and every file is fitted to {@link #MAX_DIM}, so a
 * large sticker cannot pin full-resolution pixels behind a {@code s(44)} cell.
 * The sent message still animates — that path goes through the chat image
 * loader, not this cache.
 *
 * <p>Files that vanish (removed externally) are dropped on the next lookup and
 * files that fail to decode are remembered so we neither re-decode nor re-log
 * them every frame.
 */
public final class EmoteImageCache {
    /** Longest side kept for the grid; the cell is only {@code s(44)}. */
    public static final int MAX_DIM = 128;

    /**
     * Every entry owns a native image, so the cache is bounded and closes what
     * it drops. Unbounded it held a whole sticker folder (500 x 128x128x4 is
     * 32 MB) for the lifetime of the screen, and {@link #clear()} dropped the
     * references without closing them.
     */
    private static final int MAX_ENTRIES = 256;
    private final Map<File, Image> cache = new java.util.LinkedHashMap<>(64, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<File, Image> eldest) {
            if (size() <= MAX_ENTRIES) return false;
            eldest.getValue().close();
            return true;
        }
    };
    private final Set<File> failed = new HashSet<>();

    private final Set<File> loading = new HashSet<>();
    private Map<File, Sticker> versions = Map.of();
    private volatile long generation;
    private boolean managed;

    private static final class Batch {
        final Map<File, Sticker> versions = new HashMap<>();
        final Map<File, Image> ready = new HashMap<>();
        final List<File> local = new ArrayList<>(), server = new ArrayList<>();

        void close() { ready.values().forEach(Image::close); }
    }

    /** Capture the cap and connection on the client. The worker never touches the live cache. */
    public void refresh(EmoteStore store) {
        managed = true;
        long ticket = ++generation;
        var pack = ServerPackStore.current();
        Path server = pack.hasContent() ? pack.emotesDir() : null;
        if (!java.util.Objects.equals(store.serverDir(), server)) {
            // No stale hit targets between servers, even if the next folder cannot be read.
            store.serverList().forEach(this::invalidate);
            store.publish(server, store.list(), List.of());
        }
        int limit = store.limit();
        var previous = versions;
        ClientHotReload.prepareEmotes(store.dir(), () -> {
            if (generation != ticket) return null;
            Batch batch = new Batch();
            try {
                scan(store.dir(), batch.local, limit, previous, batch, ticket);
                scan(server, batch.server, EmoteStore.SERVER_MAX, previous, batch, ticket);
                return batch;
            } catch (IOException | RuntimeException failure) {
                batch.close();
                throw failure;
            }
        }, batch -> {
            if (generation != ticket || pack != ServerPackStore.current()) {
                batch.close();
                return;
            }
            for (var old : versions.entrySet()) {
                if (!old.getValue().equals(batch.versions.get(old.getKey()))) invalidate(old.getKey());
            }
            versions = Map.copyOf(batch.versions);
            loading.clear();
            failed.clear();
            cache.putAll(batch.ready);
            store.publish(server, batch.local, batch.server);
        }, Batch::close);
    }

    private void scan(Path directory, List<File> files, int limit, Map<File, Sticker> previous,
                      Batch batch, long ticket) throws IOException {
        for (File file : EmoteStore.scanChecked(directory)) {
            if (generation != ticket || Thread.currentThread().isInterrupted() || files.size() >= limit) break;
            Sticker old = previous.get(file);
            try {
                byte[] bytes = ClientImageFile.read(file.toPath());
                String hash = ServerPack.sha256Hex(bytes);
                Sticker accepted = old;
                if (old == null || !hash.equals(old.hash())) {
                    Image image = ClientImageFile.thumbnail(bytes, MAX_DIM);
                    int[] size = ImageBounds.read(bytes);
                    accepted = new Sticker(file.toPath(), hash, size[0], size[1], bytes.length);
                    if (batch.ready.size() < MAX_ENTRIES) batch.ready.put(file, image);
                    else image.close();
                }
                batch.versions.put(file, accepted);
                files.add(file);
            } catch (IOException | RuntimeException incomplete) {
                AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                        "resource", "Could not refresh sticker {}"), file, incomplete);
                if (old != null) {
                    files.add(file);
                    batch.versions.put(file, old);
                }
            }
        }
    }

    /** Capture the exact selection at click time, before any later refresh can change it. */
    public Sticker accepted(File file) {
        return versions.get(file);
    }

    /** Evicted thumbnails also reload off-thread. Never show bytes different from the accepted scan. */
    private void reload(File file) {
        Sticker expected = versions.get(file);
        if (expected == null || !loading.add(file)) return;
        long ticket = generation;
        ClientHotReload.prepareEmotes(file.toPath(), () -> {
            if (generation != ticket) return null;
            byte[] bytes = expected.readVerified();
            return ClientImageFile.thumbnail(bytes, MAX_DIM);
        }, image -> {
            if (generation != ticket) image.close();
            else {
                loading.remove(file);
                cache.put(file, image);
            }
        }, Image::close);
    }

    public Image image(File file) {
        if (file == null) {
            return null;
        }
        Image img = cache.get(file);
        if (img != null) {
            return img;
        }
        if (failed.contains(file)) {
            return null;
        }
        if (managed) {
            reload(file);
            return null;
        }
        var path = file.toPath();
        if (!DataMigration.allowPersonalPath(path)) return null;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            Image decoded = ImageLoader.decodeStatic(input.readNBytes(ImageLoader.MAX_SOURCE_BYTES + 1), MAX_DIM);
            if (decoded != null) {
                cache.put(file, decoded);
                return decoded;
            }
            failed.add(file);
            return null;
        } catch (Exception e) {
            failed.add(file);
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Emote decode failed: {}"), file.getName(), e);
            return null;
        }
    }

    /** Called after an emote file is deleted or replaced. */
    public void invalidate(File file) {
        if (file == null) {
            return;
        }
        Image dropped = cache.remove(file);
        if (dropped != null) dropped.close();
        failed.remove(file);
    }

    public void clear() {
        generation++;
        versions = Map.of();
        loading.clear();
        for (Image image : cache.values()) image.close();
        cache.clear();
        failed.clear();
    }
}
