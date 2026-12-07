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
    private static final String COMPOSITION = "composition.json";
    private static final Gson JSON = new Gson();

    public record Source(Path path, String identity, WallpaperComposition composition) {}

    private record Active(Path path, String identity, String presetId, boolean retired, long revision, WallpaperComposition composition) {}
    private enum Outcome { FAILED, COMMITTED, REPLACED }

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

    /** Re-scans the wallpaper directory and refreshes the cached content identity. */
    public static synchronized void refresh() {
        scan(false);
    }

    private static void scan(boolean readMarker) {
        Path path = null;
        String identity = null;
        String presetId = readMarker ? "" : active.presetId();
        boolean retired = !readMarker && active.retired();
        if (DataMigration.allowPersonalPath(dir) && Files.isDirectory(dir)) {
            try (var files = Files.list(dir)) {
                path = files.filter(WallpaperStore::isWallpaperName)
                        .filter(Files::isRegularFile)
                        .filter(DataMigration::allowPersonalPath)
                        .sorted().findFirst().orElse(null);
                // Active wallpaper decoding belongs to WallpaperImage. This scan only refreshes identity.
                if (path != null) identity = digest(readBounded(path));
            } catch (IOException ignored) {
                // A legacy image may need to be cleared even if it cannot be read.
            }
            if (readMarker) {
                Path marker = dir.resolve(MARKER);
                if (DataMigration.allowPersonalPath(marker) && Files.isRegularFile(marker)) {
                    try {
                        String stored = Files.readString(marker).trim();
                        boolean available = Arrays.stream(WallpaperPresets.presets()).anyMatch(p -> p.id().equals(stored));
                        if (path != null && available) presetId = stored;
                        // A retired source keeps its decode size but cannot regenerate.
                        else if (path != null && "graphite".equals(stored)) retired = true;
                        else Files.deleteIfExists(marker);
                    } catch (IOException ignored) { }
                }
            }
        }
        WallpaperComposition composition = presetId.isEmpty() && !retired && identity != null
                ? readComposition(dir.resolve(COMPOSITION), identity) : null;
        publish(path, identity, presetId, retired, composition);
    }

    private static WallpaperComposition readComposition(Path path, String identity) {
        if (!DataMigration.allowPersonalPath(path) || !Files.isRegularFile(path)) return null;
        try {
            if (Files.size(path) > 4096) throw new IOException("Wallpaper composition is too large");
            JsonObject metadata = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            if (identity.equals(metadata.get("source").getAsString())) {
                return JSON.fromJson(metadata.get("crop"), WallpaperComposition.class);
            }
        } catch (IOException | RuntimeException failure) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                    "resource", "Could not read wallpaper composition {}"), path, failure);
        }
        return null;
    }

    private static void publish(Path path, String identity, String presetId, boolean retired,
                                WallpaperComposition composition) {
        active = new Active(path, identity, presetId, retired, active.revision() + 1, composition);
    }

    public static Source currentSource() {
        Active current = active;
        return new Source(current.path(), current.identity(), current.composition());
    }

    public static WallpaperComposition composition() { return active.composition(); }

    /** The active wallpaper file, or null when the default background is in use. */
    public static Path current() { return active.path(); }

    public static boolean isSet() { return active.path() != null; }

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

    static synchronized boolean setPresetPng(String id, byte[] bytes, int generation) {
        return setPresetPng(id, bytes, generation, () -> true);
    }

    static synchronized boolean setPresetPng(String id, byte[] bytes, int generation, BooleanSupplier commitConfig) {
        return WallpaperPresets.isCurrentRequest(generation) && ImageBounds.rejection(bytes) == null
                && replace(bytes, ".png", id, commitConfig) != Outcome.FAILED;
    }

    /** Deletes the static wallpaper and reports whether an image was removed. */
    public static synchronized boolean clear() {
        return replace(null, null, null, () -> true) == Outcome.REPLACED;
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
        Path stage = null;
        var installed = new ArrayList<Path>();

        Map<Path, Path> displaced = new LinkedHashMap<>();
        boolean committed = false;
        try {
            Objects.requireNonNull(commitConfig);
            if (dir == null || Files.notExists(dir, LinkOption.NOFOLLOW_LINKS)) {
                if (bytes == null && active.path() == null) {
                    return commitWithoutFiles(commitConfig);
                }
                if (dir == null || bytes == null) return Outcome.FAILED;
            }
            DataMigration.noLinks(dir);
            if (bytes != null) Files.createDirectories(dir);
            Path destination = bytes == null ? null : dir.resolve(BASE_NAME + extension);
            Path marker = dir.resolve(MARKER);
            Path crop = dir.resolve(COMPOSITION);
            var previous = new ArrayList<Path>();
            try (var files = Files.list(dir)) {
                for (Path file : files.filter(WallpaperStore::isWallpaperName).toList()) {
                    DataMigration.noLinks(file);
                    if (Files.isRegularFile(file)) previous.add(file);
                }
            }
            boolean hadWallpaper = !previous.isEmpty();
            if (bytes == null && !hadWallpaper && active.path() == null) {
                return commitWithoutFiles(commitConfig);
            }
            if (checkReplaceable(marker)) previous.add(marker);
            if (checkReplaceable(crop)) previous.add(crop);
            if (destination != null) checkReplaceable(destination);

            String identity = null;
            if (bytes != null || !previous.isEmpty()) {
                stage = Files.createTempDirectory(dir, ".wallpaper-");
                Path stagedImage = stage.resolve("image");
                Path stagedMarker = stage.resolve("marker");
                Path stagedCrop = stage.resolve("crop");
                if (bytes != null) {
                    Files.write(stagedImage, bytes);
                    identity = digest(bytes);
                }
                if (generatedId != null) Files.writeString(stagedMarker, generatedId);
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
                if (bytes != null) {
                    moveIntoPlace(stagedImage, destination);
                    installed.add(destination);
                }
                if (generatedId != null) {
                    moveIntoPlace(stagedMarker, marker);
                    installed.add(marker);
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
            return Outcome.FAILED;
        } finally {
            if (!committed && (!installed.isEmpty() || !displaced.isEmpty())) {
                boolean restored = restore(displaced, installed);
                if (!restored) stage = null; // Leave recovery copies in place.
                // A background decode may have observed the tentative file.
                Active before = active;
                publish(before.path(), before.identity(), before.presetId(), before.retired(), before.composition());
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
        DataMigration.noLinks(file);
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return false;
        if (!Files.isRegularFile(file)) throw new IOException("Cannot replace wallpaper file: " + file);
        return true;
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

    private static byte[] readBounded(Path image) throws IOException {
        if (!Files.isRegularFile(image)) throw new IOException("Not a wallpaper file: " + image);
        try (var input = Files.newInputStream(image)) {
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
