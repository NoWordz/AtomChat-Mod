package com.atom.chat.wallpaper;

import com.atom.chat.AtomChat;
import com.atom.chat.image.ImageBounds;
import com.atom.chat.util.DataMigration;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Codec;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.Data;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;

/** The active static panel wallpaper and its optional built-in generator marker. */
public final class WallpaperStore {
    private static final String[] EXTENSIONS = {".png", ".jpg", ".jpeg", ".webp"};
    private static final String BASE_NAME = "wallpaper";
    private static final String MARKER = "selected-preset.txt";
    // Keep the id-only marker readable by older versions. Its companion binds it to the exact PNG.
    private static final String MARKER_SOURCE = "selected-preset.identity";
    private static final String COMPOSITION = "composition.json";
    private static final Gson JSON = new Gson();

    public record Source(Path path, String identity, WallpaperComposition composition) {}

    record Active(Path path, String identity, String presetId, boolean retired, long revision, WallpaperComposition composition) {}
    static Active decodeSource() { return active; }
    private record Legacy(String id, int width, int height) {}
    private enum Outcome { FAILED, COMMITTED, REPLACED }
    private static volatile Legacy legacyCheck;

    private static Path dir;
    private static volatile Active active = new Active(null, null, "", false, 0, null);

    private WallpaperStore() {}

    public static long revision() { return active.revision(); }
    public static String presetId() { return active.presetId(); }
    /** Decode provenance is independent of an active preset's resize/regeneration identity. */
    public static boolean isGeneratedImage() {
        Active current = active;
        return current.retired() || !current.presetId().isEmpty();
    }

    /** Must be called from client init, before any UI reads the wallpaper. */
    public static synchronized void init(Path wallpaperDir) {
        WallpaperPresets.cancelPending();
        WallpaperPresets.releasePrepared();
        dir = wallpaperDir;
        scan(true);
    }

    public static boolean isSupportedName(String name) {
        if (name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        for (String ext : EXTENSIONS) {
            if (lower.endsWith(ext)) return true;
        }
        return false;
    }

    /** Called by the resource watcher, never by a paint pass. Ignore echoes of our own commits. */
    public static void refresh() {
        scan(false);
    }

    private static void scan(boolean initial) {
        Path directory;
        Active before;
        synchronized (WallpaperStore.class) {
            directory = dir;
            before = active;
        }
        Path path = null;
        String identity = null;
        String presetId = "";
        boolean retired = false;
        WallpaperComposition composition = null;
        int[] dimensions = null;
        Legacy legacy = null;
        try {
            if (directory != null && !Files.notExists(directory, LinkOption.NOFOLLOW_LINKS)) {
                DataMigration.noLinks(directory);
                try (var files = Files.list(directory)) {
                    path = files.filter(WallpaperStore::isWallpaperName)
                            .filter(Files::isRegularFile).sorted().findFirst().orElse(null);
                }
                if (path != null) {
                    DataMigration.noLinks(path);
                    byte[] bytes = readBounded(path);
                    identity = digest(bytes);
                    if (!initial && !identity.equals(before.identity()) && !decodesPixels(bytes)) {
                        throw new IOException("Incomplete wallpaper image: " + path);
                    }
                    dimensions = ImageBounds.read(bytes);
                    Path marker = directory.resolve(MARKER);
                    DataMigration.noLinks(marker);
                    if (Files.isRegularFile(marker)) {
                        if (Files.size(marker) > 128) throw new IOException("Invalid wallpaper marker");
                        String stored = Files.readString(marker).trim();
                        if (Arrays.stream(WallpaperPresets.presets()).anyMatch(p -> p.id().equals(stored))) {
                            Path binding = directory.resolve(MARKER_SOURCE);
                            DataMigration.noLinks(binding);
                            if (Files.notExists(binding, LinkOption.NOFOLLOW_LINKS)) {
                                if (path.equals(directory.resolve(BASE_NAME + ".png"))
                                        && dimensions[0] <= WallpaperViewport.MAX_SIDE
                                        && dimensions[1] <= WallpaperViewport.MAX_SIDE) {
                                    legacy = new Legacy(stored, dimensions[0], dimensions[1]);
                                }
                            } else if (matchesGeneratedSource(binding, stored, identity)) {
                                presetId = stored;
                            }
                        } else if ("graphite".equals(stored)) {
                            retired = true;
                        } else if (!initial) {
                            throw new IOException("Unknown wallpaper marker");
                        }
                    }
                    if (presetId.isEmpty() && !retired) {
                        composition = readComposition(directory.resolve(COMPOSITION), identity);
                    }
                }
            }
        } catch (IOException | RuntimeException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                    "resource", "Could not read wallpaper in {}"), directory, failure);
            if (!initial) return;
            // Keep the clear action for unreadable legacy images, never for an unsafe path.
            if (identity == null && path != null && !DataMigration.allowPersonalPath(path)) path = null;
        }
        synchronized (WallpaperStore.class) {
            if (!initial && (before != active || !Objects.equals(directory, dir))) return;
            if (!initial && Objects.equals(path, before.path()) && Objects.equals(identity, before.identity())
                    && Objects.equals(composition, before.composition()) && presetId.equals(before.presetId())
                    && retired == before.retired()) return;
            if (!initial) WallpaperPresets.cancelPending();
            publish(path, identity, presetId, retired, composition);
            legacyCheck = legacy;
            if (!presetId.isEmpty()) WallpaperPresets.restored(presetId, dimensions[0], dimensions[1]);
        }
    }

    static boolean needsLegacyCheck() { return legacyCheck != null; }

    /** Defer Skija until the UI is available. Never render, encode or read a full image under the store lock. */
    static void verifyLegacy() {
        Legacy check;
        Active source;
        Path directory;
        synchronized (WallpaperStore.class) {
            check = legacyCheck;
            if (check == null) return;
            legacyCheck = null;
            source = active;
            directory = dir;
        }
        try {
            byte[] original = WallpaperPresets.legacyPng(check.id(), check.width(), check.height());
            if (!source.identity().equals(digest(original))) return;
            Path marker = directory.resolve(MARKER);
            Path binding = directory.resolve(MARKER_SOURCE);
            DataMigration.noLinks(marker);
            DataMigration.noLinks(source.path());
            if (Files.size(marker) > 128 || !check.id().equals(Files.readString(marker).trim())
                    || !Arrays.equals(original, readBounded(source.path(), LinkOption.NOFOLLOW_LINKS))) return;
            synchronized (WallpaperStore.class) {
                if (source != active || WallpaperPresets.loading()) return;
                Files.writeString(binding, check.id() + " " + source.identity(), StandardOpenOption.CREATE_NEW);
                publish(source.path(), source.identity(), check.id(), false, null);
                WallpaperPresets.restored(check.id(), check.width(), check.height());
            }
        } catch (IOException | RuntimeException | LinkageError failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                    "resource", "Could not verify legacy wallpaper {}, keeping the original image"), source.path(), failure);
        }
    }

    private static boolean matchesGeneratedSource(Path binding, String id, String identity) throws IOException {
        try (var input = Files.newInputStream(binding, LinkOption.NOFOLLOW_LINKS)) {
            byte[] value = input.readNBytes(129);
            return Arrays.equals(value, (id + " " + identity).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    private static WallpaperComposition readComposition(Path path, String identity) throws IOException {
        DataMigration.noLinks(path);
        if (!Files.isRegularFile(path)) return null;
        try {
            if (Files.size(path) > 4096) throw new IOException("Wallpaper composition is too large");
            JsonObject metadata = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            if (identity.equals(metadata.get("source").getAsString())) {
                return JSON.fromJson(metadata.get("crop"), WallpaperComposition.class);
            }
        } catch (RuntimeException failure) {
            throw new IOException("Could not read wallpaper composition " + path, failure);
        }
        return null;
    }

    private static void publish(Path path, String identity, String presetId, boolean retired,
                                WallpaperComposition composition) {
        legacyCheck = null;
        if (presetId.isEmpty()) WallpaperPresets.forget();
        WallpaperImage.offer(-1, null);
        active = new Active(path, identity, presetId, retired, active.revision() + 1, composition);
    }

    public static Source currentSource() {
        Active current = active;
        return new Source(current.path(), current.identity(), current.composition());
    }

    public static WallpaperComposition composition() { return active.composition(); }

    /** The active wallpaper file, or null when the default background is in use. */
    public static Path current() { return active.path(); }

    public static boolean isSet() { return active.path() != null || WallpaperPresets.loading(); }

    /** Matches the cached content identity, or the absence of a static file for a null identity. */
    public static boolean matchesCurrent(String identity) {
        Active current = active;
        return identity == null ? current.path() == null : identity.equals(current.identity());
    }

    public static boolean matchesCurrent(String identity, WallpaperComposition composition) {
        Active current = active;
        boolean sameImage = identity == null ? current.path() == null : identity.equals(current.identity());
        return sameImage && Objects.equals(composition, current.composition());
    }

    public static boolean set(Path source) {
        return source != null && replaceWithConfig(source, () -> true);
    }

    public static boolean setPng(byte[] bytes) {
        return replacePngWithConfig(bytes, () -> true);
    }

    static synchronized Path directory() { return dir; }

    record Prepared(Path stage, String identity, Source resizeSource) {
        void discard() { discardStage(stage); }
    }

    /** Large writes and hashing stay off the client thread and outside the store monitor. */
    static Prepared preparePreset(Path directory, String id, byte[] bytes, Source resizeSource) {
        if (directory == null) throw new IllegalStateException("Wallpaper store is not initialized");
        String rejection = ImageBounds.rejection(bytes);
        if (rejection != null) throw new IllegalArgumentException("Invalid generated wallpaper: " + rejection);
        Path stage = null;
        try {
            DataMigration.noLinks(directory);
            Files.createDirectories(directory);
            stage = Files.createTempDirectory(directory, ".wallpaper-");
            Files.write(stage.resolve("image"), bytes, StandardOpenOption.CREATE_NEW);
            Files.writeString(stage.resolve("marker"), id, StandardOpenOption.CREATE_NEW);
            String identity = digest(bytes);
            Files.writeString(stage.resolve("binding"), id + " " + identity, StandardOpenOption.CREATE_NEW);
            return new Prepared(stage, identity, resizeSource);
        } catch (IOException failure) {
            discardStage(stage);
            throw new UncheckedIOException(failure);
        } catch (RuntimeException failure) {
            discardStage(stage);
            throw failure;
        }
    }

    static synchronized boolean installPreset(String id, Prepared prepared, BooleanSupplier commitConfig) {
        return replace(null, ".png", id, null, commitConfig, prepared, prepared.identity()) != Outcome.FAILED;
    }

    /** Deletes the static wallpaper and reports whether an image was removed. */
    public static synchronized boolean clear() {
        com.atom.chat.theme.AppearancePresetStore.supersede();
        boolean pending = WallpaperPresets.loading();
        Outcome result = replace(null, null, null, () -> true);
        return result == Outcome.REPLACED || pending && result == Outcome.COMMITTED;
    }

    /**
     * Stages a validated static copy or clears the static file when source is null.
     * A false or throwing config commit restores the previous files and marker.
     * The callback only commits configuration, and its caller owns any live config rollback.
     */
    public static synchronized boolean replaceWithConfig(Path source, BooleanSupplier commitConfig) {
        return replaceWithConfig(source, null, commitConfig);
    }

    public static synchronized boolean replaceWithConfig(Path source, WallpaperComposition composition,
                                                         BooleanSupplier commitConfig) {
        if (source == null) return composition == null && replace(null, null, null, commitConfig) != Outcome.FAILED;
        if (source.getFileName() == null || !isSupportedName(source.getFileName().toString())) return false;
        String name = source.getFileName().toString();
        String extension = name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        try {
            return replace(readValidated(source), extension, null, composition, commitConfig) != Outcome.FAILED;
        } catch (IOException | RuntimeException failure) {
            return false;
        }
    }

    /**
     * Immutable snapshot for one preset application. Only the validator can construct it.
     * Keep this out of the preset list: it owns the full original, including animated frames.
     */
    public static final class ValidatedImage {
        private final byte[] bytes;
        private final String extension;
        private final String identity;

        private ValidatedImage(byte[] bytes, String extension, String identity) {
            this.bytes = bytes;
            this.extension = extension;
            this.identity = identity;
        }

        public String identity() { return identity; }

        private Path staged;
        private io.github.humbleui.skija.Image raster;

        /** Called only by the preset preparation worker before publication. */
        public void stage() throws IOException {
            Path folder = directory();
            if (folder == null) throw new IOException("Wallpaper directory is unavailable");
            DataMigration.noLinks(folder);
            Files.createDirectories(folder);
            staged = Files.createTempFile(folder, ".incoming-", ".tmp");
            try {
                // The I/O worker and the raster worker share immutable validated bytes.
                // Only the I/O worker waits, including on failure so discard owns the result.
                var decode = bytes.length <= 4 * WallpaperImage.MAX_DIM * WallpaperImage.MAX_DIM
                        && !WallpaperImage.cached(identity)
                        ? java.util.concurrent.CompletableFuture.supplyAsync(
                                () -> WallpaperImage.raster(bytes, WallpaperImage.MAX_DIM), WallpaperImage.DECODE)
                        : null;
                try {
                    Files.write(staged, bytes, LinkOption.NOFOLLOW_LINKS);
                } finally {
                    if (decode != null) raster = decode.join();
                }
            } catch (IOException | RuntimeException failure) {
                discard();
                throw failure;
            }
        }

        public void discard() {
            if (raster != null) raster.close();
            raster = null;
            if (staged == null) return;
            try {
                Files.deleteIfExists(staged);
            } catch (IOException | SecurityException error) {
                AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource",
                        "Cannot remove prepared wallpaper {}"), staged, error);
            }
            staged = null;
        }
    }

    // Only a successful full pixel decode can populate this bounded cache. Always re-read the
    // original and compute its SHA-256; neither a manifest nor a file timestamp proves validity.
    private static final java.util.Map<String, Boolean> VALID_PRESETS = java.util.Collections.synchronizedMap(
            new LinkedHashMap<>(64, .75F, true) {
                @Override protected boolean removeEldestEntry(Map.Entry<String, Boolean> entry) {
                    return size() > 64;
                }
            });

    /** A null expected identity is for manifests predating wallpaperIdentity. */
    public static ValidatedImage validateImage(Path image, String expectedIdentity) throws IOException {
        if (image == null || image.getFileName() == null || !isSupportedName(image.getFileName().toString())) {
            throw new IOException("Unsupported preset wallpaper: " + image);
        }
        DataMigration.noLinks(image);
        byte[] bytes = readBounded(image, LinkOption.NOFOLLOW_LINKS);
        String identity = digest(bytes);
        if (expectedIdentity != null && !identity.equals(expectedIdentity)) {
            throw new IOException("Preset wallpaper identity mismatch: " + image);
        }
        if (VALID_PRESETS.get(identity) == null) {
            if (!decodesPixels(bytes)) throw new IOException("Cannot decode preset wallpaper: " + image);
            VALID_PRESETS.put(identity, Boolean.TRUE);
        }
        String name = image.getFileName().toString();
        return new ValidatedImage(bytes, name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT), identity);
    }

    /** Commit only the validated bytes. A missing snapshot is never a request to clear the wallpaper. */
    public static synchronized boolean replaceValidatedWithConfig(ValidatedImage image,
            WallpaperComposition composition, BooleanSupplier commitConfig) {
        boolean installed = image != null && replace(image.bytes, image.extension, null, composition, commitConfig, null,
                image.identity, image.staged) != Outcome.FAILED;
        if (installed && image.raster != null && image.identity.equals(active.identity())) {
            WallpaperImage.offer(active.revision(), image.raster);
            image.raster = null;
        }
        return installed;
    }

    /** Reads and validates an image selected for composition before the editor decodes it. */
    public static byte[] readCropSource(Path source) throws IOException {
        if (source == null || source.getFileName() == null || !isSupportedName(source.getFileName().toString())) {
            throw new IOException("Unsupported wallpaper file");
        }
        return readValidated(source);
    }

    /** Installs the exact bytes used for editing and both view compositions in one transaction. */
    public static synchronized boolean replaceCrop(byte[] bytes, String fileName, WallpaperComposition composition,
                                                   BooleanSupplier commitConfig) {
        if (composition == null || !isSupportedName(fileName) || ImageBounds.rejection(bytes) != null) return false;
        String extension = fileName.substring(fileName.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        return decodesPixels(bytes) && replace(bytes, extension, null, composition, commitConfig) != Outcome.FAILED;
    }

    /** Transaction variant for the cropper's encoded PNG. */
    public static synchronized boolean replacePngWithConfig(byte[] bytes, BooleanSupplier commitConfig) {
        return ImageBounds.rejection(bytes) == null && decodesPixels(bytes)
                && replace(bytes, ".png", null, commitConfig) != Outcome.FAILED;
    }

    private static Outcome replace(byte[] bytes, String extension, String generatedId, BooleanSupplier commitConfig) {
        return replace(bytes, extension, generatedId, null, commitConfig);
    }

    private static Outcome replace(byte[] bytes, String extension, String generatedId, WallpaperComposition composition,
                                   BooleanSupplier commitConfig) {
        return replace(bytes, extension, generatedId, composition, commitConfig, null, null);
    }

    private static Outcome replace(byte[] bytes, String extension, String generatedId, WallpaperComposition composition,
                                   BooleanSupplier commitConfig, Prepared prepared, String identity) {
        return replace(bytes, extension, generatedId, composition, commitConfig, prepared, identity, null);
    }

    private static Outcome replace(byte[] bytes, String extension, String generatedId, WallpaperComposition composition,
                                   BooleanSupplier commitConfig, Prepared prepared, String identity, Path incoming) {
        Path stage = prepared == null ? null : prepared.stage();
        boolean clearing = bytes == null && prepared == null;
        var installed = new ArrayList<Path>();

        Map<Path, Path> displaced = new LinkedHashMap<>();
        boolean committed = false;
        try {
            Objects.requireNonNull(commitConfig);
            if (dir == null || Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) {
                if (clearing && active.path() == null) {
                    return commitWithoutFiles(commitConfig);
                }
                if (dir == null || clearing) return Outcome.FAILED;
            }
            DataMigration.noLinks(dir);
            if (bytes != null) Files.createDirectories(dir);
            Path destination = clearing ? null : dir.resolve(BASE_NAME + extension);
            Path marker = dir.resolve(MARKER);
            Path binding = dir.resolve(MARKER_SOURCE);
            Path crop = dir.resolve(COMPOSITION);
            var previous = new ArrayList<Path>();
            try (var files = Files.list(dir)) {
                for (Path file : files.filter(WallpaperStore::isWallpaperName).toList()) {
                    if (!Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS) && checkReplaceable(file)) previous.add(file);
                }
            }
            boolean hadWallpaper = !previous.isEmpty();
            if (clearing && !hadWallpaper && active.path() == null) {
                return commitWithoutFiles(commitConfig);
            }
            if (checkReplaceable(marker)) previous.add(marker);
            if (checkReplaceable(binding)) previous.add(binding);
            if (checkReplaceable(crop)) previous.add(crop);
            if (destination != null && !previous.contains(destination)) checkReplaceable(destination);

            if (!clearing || !previous.isEmpty()) {
                if (stage == null) stage = Files.createTempDirectory(dir, ".wallpaper-");
                Path stagedImage = stage.resolve("image");
                Path stagedMarker = stage.resolve("marker");
                Path stagedBinding = stage.resolve("binding");
                Path stagedCrop = stage.resolve("crop");
                if (incoming != null) {
                    if (!dir.equals(incoming.getParent()) || !checkReplaceable(incoming)) return Outcome.FAILED;
                    moveIntoPlace(incoming, stagedImage);
                    if (!matchesValidated(stagedImage, bytes)) {
                        throw new IOException("Prepared wallpaper was modified");
                    }
                } else if (bytes != null) {
                    Files.write(stagedImage, bytes);
                    if (identity == null) identity = digest(bytes);
                }
                if (prepared != null) {
                    var attrs = Files.readAttributes(stage, java.nio.file.attribute.BasicFileAttributes.class,
                            LinkOption.NOFOLLOW_LINKS);
                    if (!attrs.isDirectory() || attrs.isOther() || attrs.isSymbolicLink()
                            || !checkReplaceable(stagedImage) || !checkReplaceable(stagedMarker)
                            || !checkReplaceable(stagedBinding)) {
                        throw new IOException("Invalid staged wallpaper: " + stage);
                    }
                }
                if (composition != null) {
                    JsonObject metadata = new JsonObject();
                    metadata.addProperty("source", identity);
                    metadata.add("crop", JSON.toJsonTree(composition));
                    Files.writeString(stagedCrop, JSON.toJson(metadata));
                }
                for (Path file : previous) {
                    Path backup = stage.resolve("previous-" + displaced.size());
                    moveIntoPlace(file, backup);
                    displaced.put(file, backup);
                }
                if (prepared != null && prepared.resizeSource() != null) {
                    // Resize runs on the worker. Check the actual displaced bytes, even if the
                    // watcher has not seen an atomic file replacement yet. Roll back on mismatch.
                    Source source = prepared.resizeSource();
                    Path original = displaced.get(source.path());
                    if (original == null || !source.identity().equals(digest(readBounded(original)))) {
                        throw new IOException("Wallpaper changed while resizing: " + source.path());
                    }
                }
                if (!clearing) {
                    moveIntoPlace(stagedImage, destination);
                    installed.add(destination);
                }
                if (generatedId != null) {
                    moveIntoPlace(stagedMarker, marker);
                    installed.add(marker);
                    moveIntoPlace(stagedBinding, binding);
                    installed.add(binding);
                }
                if (composition != null) {
                    moveIntoPlace(stagedCrop, crop);
                    installed.add(crop);
                }
            }

            if (!commitConfig.getAsBoolean()) return Outcome.FAILED;
            committed = true;
            if (generatedId == null) WallpaperPresets.cancelPending();
            publish(destination, identity, generatedId == null ? "" : generatedId, false, composition);
            return hadWallpaper ? Outcome.REPLACED : Outcome.COMMITTED;
        } catch (IOException | RuntimeException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                    "resource", "Could not install wallpaper in {}"), dir, failure);
            return Outcome.FAILED;
        } finally {
            if (!committed && (!installed.isEmpty() || !displaced.isEmpty())) {
                boolean restored = restore(displaced, installed);
                if (!restored) stage = null; // Leave recovery copies in place.
                // A decoder that started during the transaction may have rejected the tentative bytes.
                // Keep an already displayed image if the exact file was restored.
                if (!restored || !WallpaperImage.hasDecoded(active.revision())) {
                    Active before = active;
                    publish(before.path(), before.identity(), before.presetId(), before.retired(), before.composition());
                }
            }
            discardStage(stage);
        }
    }

    private static Outcome commitWithoutFiles(BooleanSupplier commitConfig) {
        if (!commitConfig.getAsBoolean()) return Outcome.FAILED;
        WallpaperPresets.cancelPending();
        return Outcome.COMMITTED;
    }

    private static boolean isWallpaperName(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.startsWith(BASE_NAME) && isSupportedName(name);
    }

    private static boolean checkReplaceable(Path file) throws IOException {
        // replace() already verified the parent chain once. Inspect each direct child
        // without following links, including the files inside the private staging directory.
        try {
            var attrs = Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            if (attrs.isRegularFile() && !attrs.isOther() && !attrs.isSymbolicLink()) return true;
            throw new IOException("Cannot replace wallpaper file: " + file);
        } catch (java.nio.file.NoSuchFileException absent) {
            return false;
        }
    }

    private static boolean restore(Map<Path, Path> displaced, java.util.List<Path> files) {
        boolean restored = true;
        for (Path installed : files) {
            if (displaced.containsKey(installed)) continue;
            try {
                Files.deleteIfExists(installed);
            } catch (IOException failure) {
                restored = false;
                AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Could not remove tentative wallpaper file {}"), installed, failure);
            }
        }
        for (var entry : displaced.entrySet()) {
            try {
                moveIntoPlace(entry.getValue(), entry.getKey());
            } catch (IOException failure) {
                restored = false;
                AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Could not restore wallpaper file {} from {}"), entry.getKey(), entry.getValue(), failure);
            }
        }
        return restored;
    }

    private static void discardStage(Path stage) {
        if (stage == null) return;
        try (var files = Files.newDirectoryStream(stage)) {
            for (Path file : files) Files.deleteIfExists(file);
        } catch (IOException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Could not clean up wallpaper staging directory {}"), stage, failure);
        }
        try {
            Files.deleteIfExists(stage);
        } catch (IOException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("resource", "Could not remove wallpaper staging directory {}"), stage, failure);
        }
    }

    /** Copies validated bytes to a new file and returns their content identity. */
    public static String copyValidated(Path source, Path target) throws IOException {
        byte[] bytes = readValidated(source);
        Files.write(target, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        return digest(bytes);
    }

    public static String validatedIdentity(Path image) throws IOException {
        return digest(readValidated(image));
    }

    static byte[] readThumbnailSource(Path image, String expectedIdentity) throws IOException {
        byte[] bytes = readBounded(image);
        if (expectedIdentity != null && !expectedIdentity.equals(digest(bytes))) {
            throw new IOException("Wallpaper no longer matches saved thumbnail");
        }
        return bytes;
    }

    private static byte[] readValidated(Path image) throws IOException {
        byte[] bytes = readBounded(image);
        if (!decodesPixels(bytes)) throw new IOException("Cannot decode wallpaper pixels: " + image);
        return bytes;
    }

    /** Compare to the already validated in-memory bytes without a second image-sized allocation. */
    static boolean matchesValidated(Path path, byte[] expected) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return false;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            byte[] block = new byte[Math.min(65536, expected.length)];
            for (int offset = 0; offset < expected.length; ) {
                int length = Math.min(block.length, expected.length - offset);
                if (input.readNBytes(block, 0, length) != length
                        || !java.util.Arrays.equals(block, 0, length, expected, offset, offset + length)) return false;
                offset += length;
            }
            return input.read() == -1;
        }
    }

    private static byte[] readBounded(Path image, LinkOption... options) throws IOException {
        if (!Files.isRegularFile(image, options)) throw new IOException("Not a wallpaper file: " + image);
        try (var input = Files.newInputStream(image, options)) {
            byte[] bytes = input.readNBytes(ImageBounds.MAX_BYTES + 1);
            if (ImageBounds.rejection(bytes) != null) throw new IOException("Invalid wallpaper image: " + image);
            return bytes;
        }
    }

    private static boolean decodesPixels(byte[] bytes) {
        try (Data data = Data.makeFromBytes(bytes); Codec codec = Codec.makeFromData(data); Bitmap bitmap = new Bitmap()) {
            var info = codec.getImageInfo();
            int width = info.getWidth();
            int height = info.getHeight();
            if (width <= 0 || height <= 0 || (long) width * height > ImageBounds.MAX_PIXELS
                    || !bitmap.allocN32Pixels(width, height, info.getColorAlphaType() == ColorAlphaType.OPAQUE)) {
                return false;
            }
            // Codec reports partial input as an error. An encoded Image can open lazily with the same input.
            codec.readPixels(bitmap);
            return true;
        } catch (RuntimeException invalidImage) {
            return false;
        }
    }

    private static String digest(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void moveIntoPlace(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (java.nio.file.AtomicMoveNotSupportedException unsupported) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
