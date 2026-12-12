package com.atom.chat.theme;

import com.atom.chat.api.ui.AppearanceUi;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.image.ImageBounds;
import com.atom.chat.util.DataMigration;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.chat.wallpaper.WallpaperComposition;
import com.atom.chat.wallpaper.WallpaperComposition.Direction;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Automatically numbered appearance definitions owned by the client.
 *
 * <p>The manifest is an explicit whitelist: twelve colours plus the layout,
 * opacity, card, corner, motion and page-navigation values. Chat, privacy,
 * audio, identity and history are never serialised. New presets own their
 * static image or record a dynamic wallpaper ID or an empty background.</p>
 *
 * <p>Each directory has a UUID identity unrelated to its display number. The
 * smallest free positive number is assigned on save, and deleting a preset
 * never renumbers its neighbours. Listing validates every manifest on its
 * first scan and ignores damaged entries. Applying re-reads and validates the
 * selected manifest before touching live state.</p>
 */
public final class AppearancePresetStore {
    public static final int MAX_PRESETS = 32;
    public static final long MAX_WALLPAPER_BYTES = ImageBounds.MAX_BYTES;

    private static final int LEGACY_SCHEMA = 1;
    private static final int SCHEMA = 2;
    private static final String MANIFEST = "preset.json";
    private static final String WALLPAPER = "wallpaper";
    private static final Gson JSON = new Gson();
    private static final Pattern ID = Pattern.compile(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private static volatile AppearancePresetStore shared;

    private enum ApplyMode { SNAPSHOT, LEGACY_PRESET, PRESET, RESTORE }

    public record Snapshot(int accentColor, int ownBubbleColor, int bubbleTextColor,
                           int otherBubbleColor, int otherBubbleTextColor,
                           int panelBgColor, int textPrimaryColor, int textSecondaryColor,
                           int cardColor, int panelOutlineColor,
                           int secondaryCapsuleBg, int secondaryCapsuleText,
                           float panelOpacity, float panelWidth, float panelHeight, boolean panelWidthAutomatic, boolean panelHeightAutomatic,
                           float uiScale, float contentScale, float cardTint, float cardBlurStrength,
                           float cornerRadius, boolean blurEnabled, boolean panelOutline, float panelOutlineWidth,
                           boolean animationEnabled, String pageNavStyle, String themeName,
                           String bubbleStyle, Float panelBlurStrength) {
        public static Snapshot capture(AtomChatConfig config) {
            return capture(config, null, false);
        }

        private static Snapshot capture(AtomChatConfig config, Snapshot expected, boolean raw) {
            boolean keepWidth = expected != null && config.halfScreenMode;
            float cardBlur = raw ? config.cardBlurStrength : config.storedCardBlurStrength();
            Float panelBlur = raw ? config.blurStrength : config.storedBlurStrength();
            if (expected != null && expected.panelBlurStrength == null) panelBlur = null;
            return new Snapshot(config.accentColor, config.ownBubbleColor, config.bubbleTextColor,
                    config.otherBubbleColor, config.otherBubbleTextColor,
                    config.panelBgColor, config.textPrimaryColor, config.textSecondaryColor,
                    config.cardColor, config.panelOutlineColor,
                    config.secondaryCapsuleBg, config.secondaryCapsuleText,
                    config.panelOpacity, keepWidth ? expected.panelWidth : config.panelWidth, config.panelHeight,
                    keepWidth ? expected.panelWidthAutomatic : config.panelWidthAutomatic, config.panelHeightAutomatic,
                    config.uiScale, config.contentScale, config.cardTint, cardBlur,
                    config.cornerRadius, config.blurEnabled,
                    config.panelOutline, raw ? config.panelOutlineWidth : config.effectivePanelOutlineWidth(),
                    config.animationEnabled, enumName(config.pageNavStyle),
                    raw || config.themeName != null ? config.themeName : "",
                    enumName(raw ? config.bubbleStyle : config.effectiveBubbleStyle()), panelBlur);
        }

        private static String enumName(Enum<?> value) {
            return value == null ? null : value.name();
        }

        public void applyTo(AtomChatConfig config) {
            copyTo(config, ApplyMode.SNAPSHOT);
        }

        private void copyTo(AtomChatConfig config, ApplyMode mode) {
            boolean restore = mode == ApplyMode.RESTORE;
            boolean keepEffects = (mode == ApplyMode.SNAPSHOT || mode == ApplyMode.LEGACY_PRESET)
                    && config.performanceModeEnabled();
            config.accentColor = accentColor;
            config.ownBubbleColor = ownBubbleColor;
            config.bubbleTextColor = bubbleTextColor;
            config.otherBubbleColor = otherBubbleColor;
            config.otherBubbleTextColor = otherBubbleTextColor;
            config.panelBgColor = panelBgColor;
            config.textPrimaryColor = textPrimaryColor;
            config.textSecondaryColor = textSecondaryColor;
            config.cardColor = cardColor;
            config.panelOutlineColor = panelOutlineColor;
            config.secondaryCapsuleBg = secondaryCapsuleBg;
            config.secondaryCapsuleText = secondaryCapsuleText;
            config.panelOpacity = panelOpacity;
            if (restore || !config.halfScreenMode) {
                config.panelWidth = panelWidth;
                config.panelWidthAutomatic = panelWidthAutomatic;
            }
            config.panelHeight = panelHeight;
            config.panelHeightAutomatic = panelHeightAutomatic;
            config.uiScale = uiScale;
            config.contentScale = contentScale;
            config.cardTint = cardTint;
            config.cornerRadius = cornerRadius;
            if (restore) {
                config.panelOutline = panelOutline;
                config.panelOutlineWidth = panelOutlineWidth;
            } else {
                config.setPanelOutlineWidth(panelOutlineWidth);
            }
            if (!keepEffects) {
                config.cardBlurStrength = cardBlurStrength;
                config.blurEnabled = blurEnabled;
                config.animationEnabled = animationEnabled;
                config.pageNavStyle = pageNavStyle == null ? null : AtomChatConfig.PageNavStyle.valueOf(pageNavStyle);
            }
            if (panelBlurStrength != null && mode != ApplyMode.SNAPSHOT) {
                config.blurStrength = panelBlurStrength;
            }
            config.themeName = themeName;
            config.bubbleStyle = bubbleStyle == null ? null : AtomChatConfig.BubbleStyle.valueOf(bubbleStyle);
        }
    }

    /** A missing manifest key preserves the live value. An explicit null selects the built-in part. */
    private record Choice(boolean specified, String id) {
        private static Choice of(String id) { return new Choice(true, id); }

        private static Choice read(JsonObject appearance, String key) {
            if (!appearance.has(key)) return new Choice(false, null);
            return of(appearance.get(key).isJsonNull() ? null : string(appearance, key));
        }

        private boolean valid() { return id == null || AppearanceUi.validId(id); }
        private boolean matches(String current) { return !specified || Objects.equals(id, current); }

        private void write(JsonObject appearance, String key) {
            appearance.addProperty(key, id);
        }
    }

    private record Parts(Choice bubble, Choice outline, Choice avatar, Choice dynamic) {
        private static Parts capture(AtomChatConfig config) {
            return new Parts(Choice.of(config.bubbleAppearanceId), Choice.of(config.panelOutlineAppearanceId),
                    Choice.of(config.avatarFrameAppearanceId), Choice.of(config.dynamicWallpaperAppearanceId));
        }

        private static Parts read(JsonObject appearance) {
            return new Parts(Choice.read(appearance, "bubbleAppearanceId"),
                    Choice.read(appearance, "panelOutlineAppearanceId"), Choice.read(appearance, "avatarFrameAppearanceId"),
                    Choice.read(appearance, "dynamicWallpaperAppearanceId"));
        }

        private boolean valid() { return bubble.valid() && outline.valid() && avatar.valid() && dynamic.valid(); }

        private boolean matches(AtomChatConfig config) {
            return bubble.matches(config.bubbleAppearanceId) && outline.matches(config.panelOutlineAppearanceId)
                    && avatar.matches(config.avatarFrameAppearanceId) && dynamic.matches(config.dynamicWallpaperAppearanceId);
        }

        private void applyTo(AtomChatConfig config) {
            if (bubble.specified()) config.bubbleAppearanceId = bubble.id();
            if (outline.specified()) config.panelOutlineAppearanceId = outline.id();
            if (avatar.specified()) config.avatarFrameAppearanceId = avatar.id();
            if (dynamic.specified()) config.dynamicWallpaperAppearanceId = dynamic.id();
        }

        private void write(JsonObject appearance) {
            bubble.write(appearance, "bubbleAppearanceId");
            outline.write(appearance, "panelOutlineAppearanceId");
            avatar.write(appearance, "avatarFrameAppearanceId");
            dynamic.write(appearance, "dynamicWallpaperAppearanceId");
        }
    }

    private record WallpaperChoice(boolean specified, String extension, WallpaperStore.Source source) {}

    public record Draft(Snapshot snapshot, Parts parts, WallpaperStore.Source source,
                        float aspect, Direction direction) {
        public Draft {
            if (!Float.isFinite(aspect) || aspect <= 0) throw new IllegalArgumentException("Invalid preset aspect");
        }
    }

    public record Preset(String id, int order, int number, Snapshot snapshot, Parts parts,
                         WallpaperChoice wallpaper, boolean legacy, String name, float previewAspect,
                         Direction previewDirection) {
        public WallpaperStore.Source source() { return wallpaper.source(); }
        public boolean hasWallpaper() { return wallpaper.extension() != null || parts.dynamic().id() != null; }
        public String wallpaperExtension() { return wallpaper.extension(); }
        public Float panelBlurStrength() { return snapshot.panelBlurStrength(); }

        private boolean matches(AtomChatConfig config, Snapshot live) {
            if (!parts.matches(config) || (wallpaper.specified() && !WallpaperStore.matchesCurrent(
                    wallpaper.source().identity(), wallpaper.source().composition()))) {
                return false;
            }
            Snapshot actual = config.halfScreenMode || snapshot.panelBlurStrength() == null
                    ? Snapshot.capture(config, snapshot, false) : live;
            return snapshot.equals(actual);
        }
    }

    public record Result(boolean ok, String error, Preset preset) {
        public static Result success(Preset preset) {
            return new Result(true, "", preset);
        }

        public static Result failure(String error) {
            return new Result(false, error, null);
        }
    }

    private final Path dir;
    private List<Preset> cache;

    public AppearancePresetStore(Path dir) {
        this.dir = dir;
    }

    /** Startup can precede AtomLib native preparation. Never lazily decode from a paint in that interval. */
    public static synchronized void register(Path dir) {
        var store = new AppearancePresetStore(dir);
        store.cache = List.of();
        shared = store;
    }

    public static synchronized AppearancePresetStore init(Path dir) {
        shared = new AppearancePresetStore(dir);
        shared.refresh();
        return shared;
    }

    public static AppearancePresetStore get() {
        AppearancePresetStore store = shared;
        return store != null ? store : new AppearancePresetStore(null);
    }

    public synchronized List<Preset> list() {
        return cache == null ? refresh() : cache;
    }

    /** Disk validation belongs to refresh/write boundaries, never a warm paint. */
    public synchronized List<Preset> refresh() {
        cache = DataMigration.allowPersonalPath(dir) ? List.copyOf(loadAll()) : List.of();
        return cache;
    }

    /** Explicit theme choices take priority. Older configs inferred a preset from its values. */
    public static Preset selected(List<Preset> presets, AtomChatConfig config) {
        String selectedId = config.selectedAppearancePresetId;
        if (presets.isEmpty() || "".equals(selectedId)) return null;
        if (selectedId != null) {
            for (Preset preset : presets) {
                if (selectedId.equals(preset.id())) {
                    return preset.legacy() || preset.matches(config, Snapshot.capture(config)) ? preset : null;
                }
            }
            return null;
        }
        Snapshot live = Snapshot.capture(config);
        for (Preset preset : presets) {
            if (preset.matches(config, live)) return preset;
        }
        return null;
    }

    public static Draft captureDraft(AtomChatConfig config, WallpaperStore.Source source, float width, float height,
                                     Direction direction) {
        Parts parts = Parts.capture(config);
        return new Draft(Snapshot.capture(config), parts, parts.dynamic().id() == null ? source : null,
                width / height, direction);
    }

    /** Captures the live appearance under the smallest free positive number. */
    public synchronized Result saveCurrent(AtomChatConfig config, Path wallpaperSource) {
        Snapshot snapshot = Snapshot.capture(config);
        Parts parts = Parts.capture(config);
        WallpaperStore.Source source = wallpaperSource == null || parts.dynamic().id() != null ? null
                : new WallpaperStore.Source(wallpaperSource, null, null);
        return save(new Draft(snapshot, parts, source, inferredAspect(snapshot), null), null);
    }

    public synchronized int nextNumber() {
        boolean[] used = new boolean[MAX_PRESETS + 1];
        for (Preset preset : list()) {
            if (preset.number() > 0 && preset.number() < used.length) used[preset.number()] = true;
        }
        int number = 1;
        while (number < used.length && used[number]) number++;
        return number;
    }

    public synchronized Result save(Draft draft, String name) {
        if (!DataMigration.allowPersonalPath(dir)) {
            return Result.failure("unavailable");
        }
        List<Preset> current = list();
        if (current.size() >= MAX_PRESETS) {
            return Result.failure("too_many");
        }
        if (!validSnapshot(draft.snapshot()) || !draft.parts().valid()) return Result.failure("invalid_snapshot");
        Path wallpaperSource = draft.source() == null ? null : draft.source().path();
        String extension = wallpaperSource == null ? null : extensionOf(wallpaperSource);
        if (wallpaperSource != null && (extension == null || !WallpaperStore.isSupportedName(extension))) {
            return Result.failure("invalid_wallpaper");
        }
        int number = nextNumber();
        int order = current.stream().mapToInt(Preset::order).max().orElse(0) + 1;
        String id = UUID.randomUUID().toString();
        return write(id, order, number, draft, normalizedName(name), extension);
    }

    private static String normalizedName(String name) {
        return name == null ? "" : name.strip();
    }

    private static float inferredAspect(Snapshot snapshot) {
        return Math.max(1, snapshot.panelWidth()) / Math.max(1, snapshot.panelHeight());
    }

    public synchronized Result apply(String id, AtomChatConfig config) {
        supersede();
        return apply(id, config, null);
    }

    private synchronized Result apply(String id, AtomChatConfig config, Preset confirmed) {
        if (!validId(id) || dir == null || !DataMigration.allowPersonalPath(dir.resolve(id))) {
            return Result.failure("invalid_id");
        }
        CheckedImage checked = new CheckedImage();
        Preset preset = read(dir.resolve(id), id, checked);
        if (preset == null || confirmed != null && !confirmed.equals(preset)) {
            return Result.failure("invalid_preset");
        }
        return commitSelection(preset, checked, config);
    }

    private static final java.util.concurrent.atomic.AtomicLong CHOICES = new java.util.concurrent.atomic.AtomicLong();

    /** A later choice also supersedes work detached from a screen that has already closed. */
    public static void supersede() { CHOICES.incrementAndGet(); }

    private record Before(Snapshot appearance, Parts parts, String selected, long wallpaper) {
        static Before capture() {
            var cfg = AtomChatConfig.get();
            return new Before(Snapshot.capture(cfg, null, true), Parts.capture(cfg),
                    cfg.selectedAppearancePresetId, WallpaperStore.revision());
        }
    }

    private static final java.util.concurrent.Executor PREPARATION =
            com.atom.chat.util.ColdWorker.serial("AtomChat-PresetIO");

    public final class Selection {
        private final long number = CHOICES.incrementAndGet();
        private final Before before = Before.capture();
        private final Preset selected;
        private final java.util.concurrent.CompletableFuture<CheckedImage> preparation;
        private final java.util.concurrent.atomic.AtomicBoolean consumed = new java.util.concurrent.atomic.AtomicBoolean();

        private Selection(String id) {
            selected = list().stream().filter(item -> item.id().equals(id)).findFirst().orElse(null);
            preparation = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                if (selected == null || number != CHOICES.get()) return null;
                var checked = new CheckedImage();
                Preset loaded = read(dir.resolve(id), id, checked);
                if (!selected.equals(loaded) || number != CHOICES.get()) return null;
                try {
                    if (checked.image != null) checked.image.stage();
                    return checked;
                } catch (IOException failure) {
                    throw new java.io.UncheckedIOException(failure);
                }
            }, PREPARATION).exceptionally(failure -> {
                com.atom.chat.AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                        "resource", "Could not prepare appearance preset {}"), id, failure);
                return null;
            });
        }

        public boolean ready() { return preparation.isDone(); }

        public void cancel() {
            if (consumed.compareAndSet(false, true)) preparation.thenAccept(Selection::release);
        }

        public void onReady(Runnable apply, java.util.concurrent.Executor client) {
            preparation.thenRunAsync(apply, client).exceptionally(failure -> {
                cancel();
                com.atom.chat.AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                        "resource", "Could not finish queued appearance selection"), failure);
                return null;
            });
        }

        private static void release(CheckedImage checked) {
            if (checked != null && checked.image != null) checked.image.discard();
        }

        public boolean commit() {
            if (!consumed.compareAndSet(false, true)) return false;
            CheckedImage checked = preparation.join();
            try {
                synchronized (AppearancePresetStore.this) {
                    return checked != null && get() == AppearancePresetStore.this && number == CHOICES.get()
                            && before.equals(Before.capture()) && list().contains(selected)
                            && commitSelection(selected, checked, AtomChatConfig.get()).ok();
                }
            } finally {
                release(checked);
            }
        }
    }

    public Selection prepareSelection(String id) { return new Selection(id); }

    private Result commitSelection(Preset preset, CheckedImage checked, AtomChatConfig config) {
        String id = preset.id();
        boolean[] configAttempted = {false};
        BooleanSupplier commit = () -> {
            configAttempted[0] = true;
            return commitPreset(preset, config);
        };
        try {
            boolean saved;
            if (checked.image != null) {
                saved = WallpaperStore.replaceValidatedWithConfig(checked.image, preset.source().composition(), commit);
            } else if (preset.wallpaper().specified()) {
                saved = WallpaperStore.replaceWithConfig(null, preset.source().composition(), commit);
            } else {
                synchronized (WallpaperStore.class) {
                    saved = commit.getAsBoolean();
                }
            }
            if (!saved) return Result.failure(configAttempted[0] ? "config_io" : "wallpaper_io");
            if (cache != null) {
                cache = cache.stream().map(entry -> id.equals(entry.id()) ? preset : entry).toList();
            }
            return Result.success(preset);
        } catch (RuntimeException failure) {
            return Result.failure("apply_io");
        }
    }

    private boolean commitPreset(Preset preset, AtomChatConfig config) {
        Snapshot previous = Snapshot.capture(config, null, true);
        Parts previousParts = Parts.capture(config);
        String previousSelection = config.selectedAppearancePresetId;
        boolean saved = false;
        try {
            preset.snapshot().copyTo(config, preset.legacy() ? ApplyMode.LEGACY_PRESET : ApplyMode.PRESET);
            preset.parts().applyTo(config);
            config.selectedAppearancePresetId = preset.id();
            saved = AtomChatConfig.saveWithConflictRetry(config,
                    () -> apply(preset.id(), AtomChatConfig.get(), preset).ok());
            return saved;
        } finally {
            if (!saved) {
                previous.copyTo(config, ApplyMode.RESTORE);
                previousParts.applyTo(config);
                config.selectedAppearancePresetId = previousSelection;
            }
        }
    }

    public synchronized Result delete(String id) {
        if (!validId(id) || dir == null || !DataMigration.allowPersonalPath(dir.resolve(id))) {
            return Result.failure("invalid_id");
        }
        Preset existing = read(dir.resolve(id), id, null);
        if (existing == null) {
            return Result.failure("not_found");
        }
        try {
            deleteTree(dir.resolve(id));
            com.atom.chat.wallpaper.WallpaperThumbnails.evict(existing.source());
            refresh();
            return Result.success(existing);
        } catch (IOException e) {
            refresh();
            return Result.failure("io");
        }
    }

    private Result write(String id, int order, int number, Draft draft, String name, String extension) {
        Path stage = null;
        try {
            Path target = dir.resolve(id);
            DataMigration.noLinks(target);
            Files.createDirectories(dir);
            stage = Files.createTempDirectory(dir, ".stage-");
            Path image = extension == null ? null : target.resolve(WALLPAPER + extension);
            WallpaperStore.Source selected = draft.source();
            String identity = image == null ? null
                    : WallpaperStore.copyValidated(selected.path(), stage.resolve(WALLPAPER + extension));
            if (image != null && selected.identity() != null && !selected.identity().equals(identity)) {
                throw new IOException("Wallpaper changed after the preset preview was opened");
            }
            WallpaperComposition composition = image == null ? null : selected.composition();
            WallpaperStore.Source saved = new WallpaperStore.Source(image, identity, composition);
            Files.writeString(stage.resolve(MANIFEST),
                    toJson(id, order, number, draft, name, extension, saved), StandardCharsets.UTF_8);
            move(stage, target);
            Preset preset = new Preset(id, order, number, draft.snapshot(), draft.parts(),
                    new WallpaperChoice(true, extension, saved), false, name, draft.aspect(),
                    draft.direction() != null ? draft.direction() : directionForAspect(draft.aspect()));
            var updated = new ArrayList<>(list());
            updated.add(preset);
            cache = List.copyOf(updated);
            return Result.success(preset);
        } catch (IOException failure) {
            deleteTreeQuietly(stage);
            return Result.failure("io");
        }
    }

    public record ImportIssue(String key, String label) {}
    public record Scan(List<Preset> before, List<Preset> cards, List<ImportIssue> issues,
                       List<FileState> unfinished) {}
    public record FileState(Path path, long size, java.nio.file.attribute.FileTime modified) {
        static FileState capture(Path file) {
            try {
                var attrs = Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS);
                return new FileState(file, attrs.size(), attrs.lastModifiedTime());
            } catch (IOException unavailable) {
                return new FileState(file, -1, null);
            }
        }
    }

    private static final class CheckedImage {
        WallpaperStore.ValidatedImage image;
        String expectedIdentity;
        Path file;
        String label;
    }

    /** Scan on the watcher thread; a concurrent in-game save wins over a stale scan. */
    public Scan scanExternal() {
        List<Preset> before = list();
        List<ImportIssue> issues = new ArrayList<>();
        List<FileState> unfinished = new ArrayList<>();
        if (!DataMigration.allowPersonalPath(dir)) return new Scan(before, before, List.of(), List.of());
        List<Preset> cards = loadAll(before, issues, unfinished);
        return new Scan(before, cards == null ? before : List.copyOf(cards), List.copyOf(issues),
                List.copyOf(unfinished));
    }

    public synchronized boolean publish(Scan scan) {
        if (cache != scan.before()) return false;
        if (!cache.equals(scan.cards())) cache = scan.cards();
        return true;
    }

    private List<Preset> loadAll() {
        return loadAll(cache == null ? List.of() : cache, null, null);
    }

    private List<Preset> loadAll(List<Preset> previous, List<ImportIssue> issues, List<FileState> unfinished) {
        List<Preset> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            return out;
        }
        try (Stream<Path> entries = Files.list(dir)) {
            entries.filter(path -> Files.isDirectory(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                    .forEach(path -> {
                        String id = path.getFileName().toString();
                        if (id.startsWith(".")) return;
                        if (!validId(id)) {
                            if (issues != null) issues.add(new ImportIssue("folder", id));
                            return;
                        }
                        CheckedImage checked = new CheckedImage();
                        Preset preset = read(path, id, checked);
                        if (preset == null) {
                            if (issues == null) {
                                if (checked.file != null) {
                                    // Keep a previously verified preview of the declared image.
                                    // A legacy entry with no digest cannot establish a match for corrupt bytes.
                                    boolean absent = Files.notExists(checked.file, java.nio.file.LinkOption.NOFOLLOW_LINKS);
                                    previous.stream().filter(old -> old.id().equals(id) && (absent
                                            || checked.expectedIdentity != null
                                            && checked.expectedIdentity.equals(old.source().identity())))
                                            .findFirst().ifPresent(out::add);
                                }
                                return;
                            }
                            Path file = checked.file != null ? checked.file : path.resolve(MANIFEST);
                            boolean missing = Files.notExists(file, java.nio.file.LinkOption.NOFOLLOW_LINKS);
                            String reason = checked.file == null ? (missing ? "missing" : "manifest")
                                    : (missing ? "wallpaper" : "image");
                            issues.add(new ImportIssue(reason, checked.label == null ? id : checked.label));
                            unfinished.add(FileState.capture(file));
                            unfinished.add(FileState.capture(path));
                            // A disappearing manifest removes its entry. A damaged replacement does
                            // not evict an existing preview. Applying it still rechecks the disk.
                            if (checked.file != null || !missing) {
                                previous.stream().filter(old -> old.id().equals(id)).findFirst().ifPresent(out::add);
                            }
                            return;
                        }
                        out.add(preset);
                    });
        } catch (IOException | java.io.UncheckedIOException failure) {
            com.atom.chat.AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message(
                    "resource", "Could not list appearance presets at {}"), dir, failure);
            if (issues != null) {
                issues.add(new ImportIssue("directory", ""));
                return null;
            }
            return List.of();
        }
        out.sort(Comparator.comparingInt(Preset::order)
                .thenComparingInt(Preset::number).thenComparing(Preset::id));
        return out;
    }

    private static Preset read(Path presetDir, String id, CheckedImage checked) {
        Path manifest = presetDir.resolve(MANIFEST);
        if (!DataMigration.allowPersonalPath(manifest)) return null;
        if (!Files.isRegularFile(manifest)) {
            return null;
        }
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(manifest, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject root = parsed.getAsJsonObject();
            int schema = integer(root, "schema");
            if ((schema != LEGACY_SCHEMA && schema != SCHEMA) || !id.equals(string(root, "id"))) {
                return null;
            }
            int number = integer(root, "number");
            if (number <= 0 || number > MAX_PRESETS) {
                return null;
            }
            int order = integer(root, "order");
            if (order <= 0) {
                return null;
            }
            JsonObject a = object(root, "appearance");
            Float panelBlurStrength = a.has("blurStrength") ? number(a, "blurStrength") : null;
            Snapshot snapshot = new Snapshot(
                    color(a, "accentColor"), color(a, "ownBubbleColor"),
                    color(a, "bubbleTextColor"), color(a, "otherBubbleColor"),
                    color(a, "otherBubbleTextColor"), color(a, "panelBgColor"),
                    color(a, "textPrimaryColor"), color(a, "textSecondaryColor"),
                    color(a, "cardColor"), color(a, "panelOutlineColor"),
                    color(a, "secondaryCapsuleBg"), color(a, "secondaryCapsuleText"),
                    number(a, "panelOpacity"), number(a, "panelWidth"), number(a, "panelHeight"),
                    a.has("panelWidthAutomatic") && bool(a, "panelWidthAutomatic"),
                    a.has("panelHeightAutomatic") && bool(a, "panelHeightAutomatic"),
                    number(a, "uiScale"), number(a, "contentScale"), number(a, "cardTint"),
                    a.has("cardBlurStrength") ? number(a, "cardBlurStrength") : 0F,
                    number(a, "cornerRadius"), bool(a, "blurEnabled"), bool(a, "panelOutline"),
                    a.has("panelOutlineWidth") ? number(a, "panelOutlineWidth") : (bool(a, "panelOutline") ? 2F : 0F),
                    bool(a, "animationEnabled"), string(a, "pageNavStyle"),
                    string(a, "themeName"),
                    a.has("bubbleStyle") ? string(a, "bubbleStyle") : "CLASSIC", panelBlurStrength);
            Parts parts = Parts.read(a);
            if (!validSnapshot(snapshot) || !parts.valid()) return null;

            boolean legacy = schema == LEGACY_SCHEMA;
            if (!legacy && root.has("wallpaper") && !parts.dynamic().specified()) return null;
            String extension = root.has("wallpaper") && !root.get("wallpaper").isJsonNull()
                    ? string(root, "wallpaper").toLowerCase(Locale.ROOT) : null;
            String identity = null;
            Path image = null;
            WallpaperComposition composition = root.has("composition")
                    ? JSON.fromJson(root.get("composition"), WallpaperComposition.class) : null;
            if (extension == null && composition != null) return null;
            if (extension != null) {
                if (!WallpaperStore.isSupportedName(extension) || extension.charAt(0) != '.'
                        || extension.indexOf('.', 1) != -1) return null;
                image = presetDir.resolve(WALLPAPER + extension);
                if (!legacy) {
                    if (parts.dynamic().id() != null) return null;
                    if (root.has("wallpaperIdentity")) {
                        identity = string(root, "wallpaperIdentity");
                        if (!identity.matches("[0-9a-f]{64}")) return null;
                    }
                    if (checked != null) {
                        checked.file = image;
                        checked.expectedIdentity = identity;
                        if (root.has("name")) checked.label = normalizedName(string(root, "name"));
                        checked.image = WallpaperStore.validateImage(image, identity);
                        identity = checked.image.identity();
                        checked.file = null;
                    } else if (identity == null) {
                        identity = WallpaperStore.validateImage(image, null).identity();
                    }
                }
            }
            // Schema 1 wrote null by default and treated historical static copies as independent.
            boolean replaceWallpaper = !legacy && (root.has("wallpaper") || parts.dynamic().id() != null);
            float aspect = root.has("previewAspect") ? number(root, "previewAspect") : inferredAspect(snapshot);
            if (!Float.isFinite(aspect) || aspect <= 0) return null;
            Direction direction = root.has("previewDirection") ? Direction.valueOf(string(root, "previewDirection"))
                    : directionForAspect(aspect);
            String name = root.has("name") ? normalizedName(string(root, "name")) : "";
            return new Preset(id, order, number, snapshot, parts,
                    new WallpaperChoice(replaceWallpaper, extension, new WallpaperStore.Source(image, identity, composition)),
                    legacy, name, aspect, direction);
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static boolean validSnapshot(Snapshot s) {
        if (s == null) return false;
        if (!finite(s.panelOpacity(), 0F, 1F)
                || !finite(s.panelWidth(), 1F, 16384F)
                || !finite(s.panelHeight(), 1F, 16384F)
                || !finite(s.uiScale(), 0.75F, 1.5F)
                || !finite(s.contentScale(), 0.8F, 1.5F)
                || !finite(s.cardTint(), 0F, 1F)
                || !finite(s.cardBlurStrength(), 0F, 3F)
                || !finite(s.cornerRadius(), 0F, AtomChatConfig.MAX_CORNER_RADIUS)
                || !finite(s.panelOutlineWidth(), 0F, 6F)
                || (s.panelBlurStrength() != null && !finite(s.panelBlurStrength(), 0.25F, 3F))) {
            return false;
        }
        try {
            AtomChatConfig.PageNavStyle.valueOf(s.pageNavStyle());
            AtomChatConfig.BubbleStyle.valueOf(s.bubbleStyle());
        } catch (RuntimeException e) {
            return false;
        }
        return s.themeName() != null && s.themeName().length() <= 128;
    }

    private static boolean finite(float value, float min, float max) {
        return Float.isFinite(value) && value >= min && value <= max;
    }

    private static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    private static String extensionOf(Path path) {
        if (path.getFileName() == null) return "";
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot).toLowerCase(Locale.ROOT);
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException(key);
        }
        return value.getAsString();
    }

    private static int integer(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException(key);
        return value.getAsInt();
    }

    private static int color(JsonObject object, String key) {
        return integer(object, key);
    }

    private static float number(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException(key);
        return value.getAsFloat();
    }

    private static boolean bool(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException(key);
        return value.getAsBoolean();
    }

    private static JsonObject object(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || !value.isJsonObject()) throw new IllegalArgumentException(key);
        return value.getAsJsonObject();
    }

    private static Direction directionForAspect(float aspect) {
        return Direction.of(aspect, 1F, Direction.PORTRAIT);
    }

    private static String toJson(String id, int order, int number, Draft draft, String name,
                                 String extension, WallpaperStore.Source source) {
        Snapshot s = draft.snapshot();
        Parts parts = draft.parts();
        JsonObject root = new JsonObject();
        root.addProperty("schema", SCHEMA);
        root.addProperty("id", id);
        root.addProperty("order", order);
        root.addProperty("number", number);
        root.addProperty("wallpaper", extension);
        if (!name.isEmpty()) root.addProperty("name", name);
        if (draft.direction() != null) {
            root.addProperty("previewAspect", draft.aspect());
            root.addProperty("previewDirection", draft.direction().name());
            if (source.identity() != null) root.addProperty("wallpaperIdentity", source.identity());
        }
        if (source.composition() != null) root.add("composition", JSON.toJsonTree(source.composition()));
        JsonObject a = new JsonObject();
        a.addProperty("accentColor", s.accentColor());
        a.addProperty("ownBubbleColor", s.ownBubbleColor());
        a.addProperty("bubbleTextColor", s.bubbleTextColor());
        a.addProperty("otherBubbleColor", s.otherBubbleColor());
        a.addProperty("otherBubbleTextColor", s.otherBubbleTextColor());
        a.addProperty("panelBgColor", s.panelBgColor());
        a.addProperty("textPrimaryColor", s.textPrimaryColor());
        a.addProperty("textSecondaryColor", s.textSecondaryColor());
        a.addProperty("cardColor", s.cardColor());
        a.addProperty("panelOutlineColor", s.panelOutlineColor());
        a.addProperty("secondaryCapsuleBg", s.secondaryCapsuleBg());
        a.addProperty("secondaryCapsuleText", s.secondaryCapsuleText());
        a.addProperty("panelOpacity", s.panelOpacity());
        a.addProperty("panelWidth", s.panelWidth());
        a.addProperty("panelHeight", s.panelHeight());
        a.addProperty("panelHeightAutomatic", s.panelHeightAutomatic());
        a.addProperty("panelWidthAutomatic", s.panelWidthAutomatic());
        a.addProperty("uiScale", s.uiScale());
        a.addProperty("contentScale", s.contentScale());
        a.addProperty("cardTint", s.cardTint());
        a.addProperty("cardBlurStrength", s.cardBlurStrength());
        a.addProperty("blurStrength", s.panelBlurStrength());
        a.addProperty("cornerRadius", s.cornerRadius());
        a.addProperty("blurEnabled", s.blurEnabled());
        a.addProperty("panelOutline", s.panelOutline());
        a.addProperty("panelOutlineWidth", s.panelOutlineWidth());
        a.addProperty("animationEnabled", s.animationEnabled());
        a.addProperty("pageNavStyle", s.pageNavStyle());
        a.addProperty("themeName", s.themeName());
        a.addProperty("bubbleStyle", s.bubbleStyle());
        parts.write(a);
        root.add("appearance", a);
        return root.toString();
    }

    private static void move(Path from, Path to) throws IOException {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(from, to);
        }
    }

    private static void deleteTree(Path root) throws IOException {
        if (root == null || !Files.exists(root)) return;
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path p : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static void deleteTreeQuietly(Path root) {
        try { deleteTree(root); } catch (IOException ignored) { }
    }
}
