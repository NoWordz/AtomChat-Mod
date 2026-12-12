package com.atom.chat.emote;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.IntSupplier;

/**
 * Emotes in two sources: the player's own folder at
 * {@code <gameDir>/atomchat/client/emotes/} (png/jpg/jpeg/gif; gif plays in the grid)
 * and, since 0.2.9, the emotes of a downloaded server pack.
 *
 * <p>The local half keeps the original rules — adding a file copies it in (the
 * source is kept), duplicates overwrite by name, sorted by name, capped at a
 * configurable maximum (0 keeps every sticker). The server half is a read-only
 * mirror of whatever the joined server offered, capped at {@link #SERVER_MAX}:
 * {@link #remove} refuses anything outside the local folder, so a server's
 * emote can never be deleted from the panel.
 *
 * <p>This class is deliberately pure {@code java.nio}: no Skia and no
 * Minecraft/Fabric imports, so the scan/sort/cap/add/remove logic is
 * unit-testable offline. Decoding files into Skia {@link io.github.humbleui.skija.Image}s
 * is the separate {@link EmoteImageCache} concern.
 */
public final class EmoteStore {
    /** Metadata of one accepted original. Upload workers must verify the actual bytes they send. */
    public record Sticker(Path file, String hash, int width, int height, int size) {
        public byte[] readVerified() throws IOException {
            com.atom.chat.util.DataMigration.noLinks(file);
            if (size <= 0 || size > com.atom.chat.image.ImageBounds.MAX_BYTES
                    || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) != size)
                throw new IOException("sticker_changed");
            byte[] bytes = new byte[size];
            try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                if (input.readNBytes(bytes, 0, size) != size || input.read() != -1)
                    throw new IOException("sticker_changed");
            }
            if (!hash.equals(com.atom.chat.pack.ServerPack.sha256Hex(bytes)))
                throw new IOException("sticker_changed");
            return bytes;
        }
    }

    /** A local cap at or below this keeps every sticker the player adds. */
    public static final int UNLIMITED = 0;
    /** Emotes a downloaded server pack may contribute; read-only. */
    public static final int SERVER_MAX = 32;

    private static final String[] EXTENSIONS = {".png", ".jpg", ".jpeg", ".gif"};

    private final Path dir;
    /**
     * Read at every scan, not captured once: a hand-edited config takes effect
     * the next time the panel rescans, even though the store outlives a
     * config reload.
     */
    private final IntSupplier localMax;
    private List<File> cached = Collections.emptyList();
    private Path serverDir;
    private List<File> serverCached = Collections.emptyList();

    public EmoteStore(Path dir) {
        this(dir, () -> UNLIMITED);
    }

    public EmoteStore(Path dir, IntSupplier localMax) {
        this(dir, localMax, true);
    }

    /** For a picker that refreshes when it first shows its sticker tab. */
    public static EmoteStore deferred(Path dir, IntSupplier localMax) {
        return new EmoteStore(dir, localMax, false);
    }

    private EmoteStore(Path dir, IntSupplier localMax, boolean scanInitially) {
        this.dir = dir;
        this.localMax = localMax == null ? () -> UNLIMITED : localMax;
        if (scanInitially) refresh();
    }

    public Path dir() {
        return dir;
    }

    /**
     * Points the read-only half at a downloaded server pack, or null for none.
     * The next scan picks it up.
     */
    public void setServerDir(Path dir) {
        this.serverDir = dir;
        refresh();
    }

    public Path serverDir() {
        return serverDir;
    }

    /** Server emotes, sorted by name and capped at {@value #SERVER_MAX}. Never null. */
    public List<File> serverList() {
        return serverCached;
    }

    public int serverCount() {
        return serverCached.size();
    }

    public static boolean isSupportedName(String name) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase();
        for (String ext : EXTENSIONS) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    /** Re-scans both folders, sorts by name and applies the two caps. */
    public void refresh() {
        int cap = localMax.getAsInt();
        cached = Collections.unmodifiableList(
                scan(dir, cap > UNLIMITED ? cap : Integer.MAX_VALUE));
        serverCached = serverDir == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(scan(serverDir, SERVER_MAX));
    }

    private static List<File> scan(Path source, int cap) {
        try {
            return scanChecked(source).stream().limit(cap).toList();
        } catch (IOException | SecurityException unavailable) {
            return List.of();
        }
    }

    /** Unlike a confirmed deletion, an unavailable directory must not replace a live grid. */
    static List<File> scanChecked(Path source) throws IOException {
        if (source == null) return List.of();
        com.atom.chat.util.DataMigration.noLinks(source);
        if (Files.notExists(source, LinkOption.NOFOLLOW_LINKS)) return List.of();
        BasicFileAttributes before = directoryAttributes(source);
        File[] listed = source.toFile().listFiles();
        if (listed == null) throw new IOException("Could not list " + source);
        List<File> files = new ArrayList<>();
        for (File file : listed) {
            if (!isSupportedName(file.getName())) continue;
            Path child = file.toPath();
            var attrs = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (attrs.isSymbolicLink() || attrs.isOther()) {
                com.atom.chat.util.DataMigration.allowPersonalPath(child);
            } else if (attrs.isRegularFile()) {
                files.add(file);
            }
        }
        com.atom.chat.util.DataMigration.noLinks(source);
        BasicFileAttributes after = directoryAttributes(source);
        if (!Objects.equals(before.fileKey(), after.fileKey())
                || !before.creationTime().equals(after.creationTime()))
            throw new IOException("Sticker directory has changed: " + source);
        files.sort(Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return files;
    }

    int limit() {
        int cap = localMax.getAsInt();
        return cap > UNLIMITED ? cap : Integer.MAX_VALUE;
    }

    void publish(Path server, List<File> local, List<File> remote) {
        serverDir = server;
        cached = List.copyOf(local);
        serverCached = List.copyOf(remote);
    }

    private static BasicFileAttributes directoryAttributes(Path source) throws IOException {
        BasicFileAttributes attrs = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attrs.isDirectory() || attrs.isOther()) throw new IOException("Sticker directory has changed");
        return attrs;
    }

    /** Current emotes, sorted by name. Never null. */
    public List<File> list() {
        return cached;
    }

    public int count() {
        return cached.size();
    }

    public boolean isFull() {
        int cap = localMax.getAsInt();
        return cap > UNLIMITED && cached.size() >= cap;
    }

    /** Copies {@code source} into the emote dir. False when full or invalid. */
    public boolean add(File source) {
        if (!copy(source)) return false;
        refresh();
        return true;
    }

    /** The panel schedules its own validated refresh after the copy. */
    public boolean copy(File source) {
        if (source == null || !source.isFile() || !isSupportedName(source.getName())) {
            return false;
        }
        if (isFull()) {
            return false;
        }
        try {
            if (!com.atom.chat.util.DataMigration.allowPersonalPath(dir)) return false;
            Files.createDirectories(dir);
            Path dest = dir.resolve(source.getName());
            if (!com.atom.chat.util.DataMigration.allowPersonalPath(dest)) return false;
            // Re-picking a file that already lives in the emote dir is a no-op.
            if (source.toPath().toAbsolutePath().normalize()
                    .equals(dest.toAbsolutePath().normalize())) {
                return true;
            }
            Files.copy(source.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Deletes one of the player's own emote files. Refuses anything outside the
     * local folder — which is what keeps a server's emotes read-only.
     */
    public boolean remove(File emote) {
        if (!delete(emote)) return false;
        refresh();
        return true;
    }

    public boolean delete(File emote) {
        if (emote == null) {
            return false;
        }
        Path emotePath = emote.toPath().toAbsolutePath().normalize();
        if (!emotePath.startsWith(dir.toAbsolutePath().normalize())) {
            return false;
        }
        try {
            if (!com.atom.chat.util.DataMigration.allowPersonalPath(emotePath)) return false;
            return emote.delete();
        } catch (Exception e) {
            return false;
        }
    }
}
