package com.atom.chat.settings;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.platform.Platform;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.theme.AppearancePresetStore;
import com.atom.chat.theme.ThemeService;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.UiStagger;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.EncodedImageFormat;
import io.github.humbleui.skija.Surface;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsPresetStripTest {
    @TempDir
    Path tmp;

    private SettingsSectionPage page;
    private UiLayout layout;
    private final List<String> actions = new ArrayList<>();
    private java.lang.reflect.Field provider, configInstance;
    private Object previousProvider, previousConfig;

    @BeforeEach
    void setUp() throws Exception {
        provider = Platform.class.getDeclaredField("provider");
        configInstance = AtomChatConfig.class.getDeclaredField("instance");
        provider.setAccessible(true);
        configInstance.setAccessible(true);
        previousProvider = provider.get(null);
        previousConfig = configInstance.get(null);
        Platform.install(new Platform.Provider() {
            @Override public Path configDir() { return tmp.resolve("config"); }
            @Override public Path gameDir() { return tmp.resolve("game"); }
            @Override public boolean isModLoaded(String modId) { return false; }
        });
        AtomChatConfig.reload();
        AppearancePresetStore.init(tmp.resolve("appearance-presets"));
        page = new SettingsSectionPage();
        page.setActionHandler(actions::add);
        layout = UiLayout.ofDetail(10, 10, 520, 900);
    }

    @AfterEach void restoreState() throws Exception {
        provider.set(null, previousProvider);
        configInstance.set(null, previousConfig);
    }

    @Test
    void measuringAnUnpaintedAppearancePageStillAllowsPreviewPreparation() throws Exception {
        page.measureContent(layout, SettingsSection.APPEARANCE);
        var clearShapes = SkiaFontRenderer.class.getDeclaredMethod("clearTextShapeCache");
        var shapeBuilds = SkiaFontRenderer.class.getDeclaredMethod("shapedPlanBuilds");
        clearShapes.setAccessible(true);
        shapeBuilds.setAccessible(true);
        clearShapes.invoke(null);
        try {
            long before = (long) shapeBuilds.invoke(null);
            page.warmAppearanceTheme(layout);
            long warmed = (long) shapeBuilds.invoke(null);
            assertTrue(warmed > before, "returning before the previews draw must leave their preparation pending");
            page.warmAppearanceTheme(layout);
            assertEquals(warmed, shapeBuilds.invoke(null), "the preview is prepared once");
        } finally {
            clearShapes.invoke(null);
        }
    }

    @Test
    void transparentAppearancePreviewsSkipPaintingAndKeepTheirHitTransform() throws Exception {
        AtomChatConfig config = AtomChatConfig.get();
        config.animationEnabled = true;
        config.pageNavStyle = AtomChatConfig.PageNavStyle.SLIDE;
        var stripHitTests = SettingsSectionPage.class.getDeclaredField("stripHitTests");
        stripHitTests.setAccessible(true);
        long entered = 10_000L;
        page.markEntered(entered);

        try (Surface surface = Surface.makeRasterN32Premul(560, 940)) {
            Canvas canvas = surface.getCanvas();
            UiStagger.atFrame(entered, () ->
                    page.renderBody(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, config.accentColor));
            assertEquals(0L, stripHitTests.getLong(page), "zero-opacity preview strips must skip painting");
            UiLayout.Rect strip = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
            assertNotNull(strip);
            UiLayout.Rect painted = page.staggerHits().paintedBounds(strip);
            assertEquals(strip.x() + UiStagger.ITEM_STYLE_SLIDE_PX, painted.x(), 0.01F);

            UiStagger.atFrame(entered + 160L, () ->
                    page.renderBody(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, config.accentColor));
            assertEquals(3L, stripHitTests.getLong(page), "all three preview strips paint once they enter");
        }
    }

    @Test
    void aTransparentWallpaperStripStillScrollsBeforeASelection() throws Exception {
        AtomChatConfig config = AtomChatConfig.get();
        config.animationEnabled = true;
        long entered = 10_000L;
        page.markEntered(entered);
        UiLayout tall = UiLayout.ofDetail(10, 10, 520, 1800);
        List<SettingsSectionPage.Row> rows = page.rows(SettingsSection.APPEARANCE);
        int wallpaperRow = java.util.stream.IntStream.range(0, rows.size())
                .filter(i -> rows.get(i).kind() == SettingsSectionPage.RowKind.WALLPAPERS)
                .findFirst().orElseThrow();
        UiLayout.Rect rect = page.rowRect(SettingsSection.APPEARANCE, rows, wallpaperRow, 0, tall);
        float x = rect.x() + UiTokens.SETTINGS_ROW_PAD + UiTokens.THEME_CARD_W / 2;
        float y = rect.y() + UiTokens.s(28) + UiTokens.THEME_CARD_H / 2;
        assertTrue(page.themesUnderPointer(x, y, tall, SettingsSection.APPEARANCE, 0));
        float cardStride = UiTokens.THEME_CARD_W + UiTokens.THEME_CARD_GAP;
        page.wheelThemeStrip(-cardStride / UiTokens.s(60), rect);
        var pointerStrip = SettingsSectionPage.class.getDeclaredField("pointerStrip");
        pointerStrip.setAccessible(true);
        Object strip = pointerStrip.get(page);
        var scrollStarted = strip.getClass().getDeclaredField("animStart");
        scrollStarted.setAccessible(true);
        scrollStarted.setLong(strip, System.currentTimeMillis() - 1_000);

        try (Surface surface = Surface.makeRasterN32Premul(560, 1820)) {
            UiStagger.atFrame(entered, () ->
                    page.renderBody(surface.getCanvas(), tall, SettingsSection.APPEARANCE, -1, -1, 0, config.accentColor));
            assertTrue(page.themesPress(x, y, tall, SettingsSection.APPEARANCE, 0));
            page.endThemeStrip();
        }
        assertEquals(List.of("wallpaper_preset:" + com.atom.chat.wallpaper.WallpaperPresets.presets()[1].id()), actions);
    }

    @Test
    void releasingAcrossTheWallpaperCardEdgeDoesNotSelectThePressedPreset() throws Exception {
        UiLayout tall = UiLayout.ofDetail(10, 10, 520, 1800);
        var rows = page.rows(SettingsSection.APPEARANCE);
        int index = java.util.stream.IntStream.range(0, rows.size())
                .filter(i -> rows.get(i).kind() == SettingsSectionPage.RowKind.WALLPAPERS)
                .findFirst().orElseThrow();
        var rect = page.rowRect(SettingsSection.APPEARANCE, rows, index, 0, tall);
        float x = rect.x() + UiTokens.SETTINGS_ROW_PAD + UiTokens.THEME_CARD_W;
        float y = rect.y() + UiTokens.s(28) + UiTokens.THEME_CARD_H / 2;
        try (Surface surface = Surface.makeRasterN32Premul(560, 1820)) {
            page.renderBody(surface.getCanvas(), tall, SettingsSection.APPEARANCE, -1, -1, 0,
                    AtomChatConfig.get().accentColor);
            actions.clear();
            assertTrue(page.themesPress(x - 1, y, tall, SettingsSection.APPEARANCE, 0));
            assertTrue(actions.isEmpty());
            page.endThemeStrip(x + 1, y, tall);
            assertTrue(actions.isEmpty());

            assertTrue(page.themesPress(x - 1, y, tall, SettingsSection.APPEARANCE, 0));
            page.endThemeStrip(x - 1, y, tall);
            assertTrue(actions.stream().anyMatch(action -> action.startsWith("wallpaper_preset:")));
        }
    }

    @Test
    void wallpapersUseTheSameHorizontalStripGestureAndIndependentAction() throws Exception {
        assertTrue(page.rows(SettingsSection.APPEARANCE).stream().anyMatch(r -> r.kind().name().equals("WALLPAPERS")));
        UiLayout tall = UiLayout.ofDetail(0,0,480,1800);
        try(Surface surface=Surface.makeRasterN32Premul(480,1800)) {
            page.render(surface.getCanvas(),tall,SettingsSection.APPEARANCE,-1,-1,0,AtomChatConfig.get().accentColor);
            boolean selected=false;
            for(float y=tall.list.y();y<tall.list.bottom() && !selected;y+=UiTokens.s(4)) {
                for(float x=tall.list.x();x<tall.list.right() && !selected;x+=UiTokens.s(6)) {
                    actions.clear();
                    if(page.themesPress(x,y,tall,SettingsSection.APPEARANCE,0)) {
                        page.endThemeStrip();
                        selected=actions.contains("wallpaper_preset:cobalt");
                    }
                }
            }
            assertTrue(selected,"wallpaper cards must use the shared strip click routing");
        }
    }

    @Test
    void aSavedAppearanceExcludesTheDefaultThemeSelectionBorder() throws Exception {
        AtomChatConfig.reload();
        AtomChatConfig cfg = AtomChatConfig.get();
        cfg.animationEnabled = false;
        cfg.themeName = "";
        try (Surface surface = Surface.makeRasterN32Premul(560, 940);
             Bitmap bitmap = new Bitmap()) {
            bitmap.allocN32Pixels(560, 940);
            Canvas canvas = surface.getCanvas();
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, cfg.accentColor);
            UiLayout.Rect row = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
            assertNotNull(row);
            byte[] selectedDefault = readPixels(surface, bitmap);
            var saved = AppearancePresetStore.get().saveCurrent(cfg, null);
            assertTrue(saved.ok(), saved.error());
            assertTrue(AppearancePresetStore.get().apply(saved.preset().id(), cfg).ok());
            AtomChatConfig.reload();
            cfg = AtomChatConfig.get();
            assertEquals(saved.preset().id(), cfg.selectedAppearancePresetId);
            assertEquals(saved.preset().id(),
                    AppearancePresetStore.selected(AppearancePresetStore.get().list(), cfg).id());
            canvas.clear(0);
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, cfg.accentColor);
            byte[] savedSelected = readPixels(surface, bitmap);
            cfg.themeName = "custom"; // No matching built-in or saved snapshot: borderless reference.
            cfg.selectedAppearancePresetId = "";
            canvas.clear(0);
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, cfg.accentColor);
            byte[] borderless = readPixels(surface, bitmap);
            int x = Math.round(row.x() + UiTokens.SETTINGS_ROW_PAD);
            int y = Math.round(row.y() + UiTokens.s(28));
            int w = Math.round(UiTokens.THEME_CARD_W);
            int h = Math.round(UiTokens.THEME_CARD_H);
            assertTrue(differences(selectedDefault, borderless, x, y, w, h) > 20,
                    "the fixture must observe the default card selection edge");
            assertEquals(0, differences(savedSelected, borderless, x, y, w, h),
                    "applying a matching saved appearance removes the default selection edge");
        }
    }

    private static byte[] readPixels(Surface surface, Bitmap bitmap) {
        assertTrue(surface.readPixels(bitmap, 0, 0));
        return bitmap.readPixels();
    }

    @Test
    void explicitlyPickingDefaultWinsOverAnIdenticalSavedAppearance() throws Exception {
        AtomChatConfig cfg = AtomChatConfig.get();
        cfg.animationEnabled = false;
        ThemeService.apply(cfg, ThemeService.FROSTED);
        try (Surface surface = Surface.makeRasterN32Premul(560, 940);
             Bitmap bitmap = new Bitmap()) {
            bitmap.allocN32Pixels(560, 940);
            Canvas canvas = surface.getCanvas();
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, cfg.accentColor);
            var row = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
            assertNotNull(row);
            byte[] originalDefault = readPixels(surface, bitmap);
            var saved = AppearancePresetStore.get().saveCurrent(cfg, null);
            assertTrue(saved.ok(), saved.error());
            assertTrue(AppearancePresetStore.get().apply(saved.preset().id(), cfg).ok());
            AtomChatConfig.reload();
            cfg = AtomChatConfig.get();
            assertEquals(saved.preset().id(), cfg.selectedAppearancePresetId);
            ThemeService.apply(cfg, ThemeService.FROSTED);
            canvas.clear(0);
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, cfg.accentColor);

            assertEquals(0, differences(originalDefault, readPixels(surface, bitmap),
                    Math.round(row.x() + UiTokens.SETTINGS_ROW_PAD), Math.round(row.y() + UiTokens.s(28)),
                    Math.round(UiTokens.THEME_CARD_W), Math.round(UiTokens.THEME_CARD_H)),
                    "the explicit built-in selection restores the default card edge, even if a custom preset has identical values");
        }
    }

    private static int differences(byte[] a, byte[] b, int x, int y, int w, int h) {
        int count = 0;
        for (int py = y; py < y + h; py++) for (int px = x; px < x + w; px++) {
            int i = (py * 560 + px) * 4;
            for (int c = 0; c < 4; c++) if (a[i+c] != b[i+c]) { count++; break; }
        }
        return count;
    }

    @Test
    void customCardsApplyDeleteAndTheTrailingPlusSaves() throws Exception {
        AtomChatConfig config = new AtomChatConfig();
        config.accentColor = 0xFF123456;
        AppearancePresetStore.Result saved = AppearancePresetStore.get().saveCurrent(config, null);
        assertTrue(saved.ok(), saved.error());
        String id = saved.preset().id();

        try (Surface surface = Surface.makeRasterN32Premul(560, 940)) {
            Canvas canvas = surface.getCanvas();
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, 0xFF4A90E2);
            page.requestRevealLatestPreset();
            page.render(canvas, layout, SettingsSection.APPEARANCE, -1, -1, 0, 0xFF4A90E2);
            UiLayout.Rect rect = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
            assertNotNull(rect);
            float cardY = rect.y() + UiTokens.s(28) + UiTokens.THEME_CARD_H / 2.0F;
            float customX = findAction(rect, cardY, "theme_preset_apply:");
            assertEquals(List.of("theme_preset_apply:" + id), actions);

            actions.clear();
            findActionFrom(rect, rect.y() + UiTokens.s(38), customX, "theme_preset_delete:");
            assertEquals(List.of("theme_preset_delete:" + id), actions,
                    "the remove key wins over applying the card beneath it");

            actions.clear();
            findAction(rect, cardY, "theme_preset_save");
            assertEquals(List.of("theme_preset_save"), actions,
                    "the trailing + saves immediately and is always last");

            writePng(surface, "settings-presets-strip.png");
        }
    }

    @Test
    void everySettingsTabUsesTheConfirmedGroupHeadings() {
        assertGroupHeadings(SettingsSection.APPEARANCE, "theme",
                "atomchat.settings.group.appearance.presets",
                "atomchat.settings.group.appearance.bubbles",
                "atomchat.settings.group.appearance.wallpaper");
        assertGroupHeadings(SettingsSection.APPEARANCE, "colors",
                "atomchat.settings.group.appearance.message_colors",
                "atomchat.settings.group.appearance.ui_colors");
        assertGroupHeadings(SettingsSection.CHAT, "messages",
                "atomchat.settings.group.chat.input",
                "atomchat.settings.group.chat.messages_display",
                "atomchat.settings.group.chat.content");
        assertTrue(page.rows(SettingsSection.PRIVACY).stream().anyMatch(r ->
                r.kind() == SettingsSectionPage.RowKind.LABEL
                        && "atomchat.settings.group.privacy.blocked".equals(r.labelKey())));
        assertTrue(page.rows(SettingsSection.ABOUT).stream().anyMatch(r ->
                r.kind() == SettingsSectionPage.RowKind.LABEL
                        && "atomchat.settings.about.modinfo".equals(r.labelKey())));
    }

    @Test
    void mergedColourCardsKeepPerRowAndPerControlHoverIdentity() throws Exception {
        selectTab(SettingsSection.APPEARANCE, "colors");
        List<SettingsSectionPage.Row> rows = page.rows(SettingsSection.APPEARANCE);
        List<Integer> colourRows = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).kind() == SettingsSectionPage.RowKind.COLOR) colourRows.add(i);
        }
        assertTrue(colourRows.size() >= 2, "the merged card must contain several colour rows");

        UiLayout tall = UiLayout.ofDetail(10, 10, 520, 1480);
        try (Surface surface = Surface.makeRasterN32Premul(560, 1500);
             Bitmap bitmap = new Bitmap()) {
            bitmap.allocN32Pixels(560, 1500);
            page.render(surface.getCanvas(), tall, SettingsSection.APPEARANCE,
                    -1, -1, 0, 0xFF4A90E2);
            for (int row : List.of(colourRows.get(0), colourRows.get(1))) {
                ColourProbe probe = findColourHit(tall, rows.get(row));
                assertNotNull(probe, "the current color is hittable in row " + row);
                page.render(surface.getCanvas(), tall, SettingsSection.APPEARANCE,
                        -1, -1, 0, 0xFF4A90E2);
                assertTrue(surface.readPixels(bitmap, 0, 0));
                byte[] idle = bitmap.readPixels();
                for (int frame = 0; frame < 8; frame++) {
                    Thread.sleep(20L);
                    page.render(surface.getCanvas(), tall, SettingsSection.APPEARANCE,
                            probe.pointerX(), probe.pointerY(), 0, 0xFF4A90E2);
                }
                assertTrue(surface.readPixels(bitmap, 0, 0));
                byte[] hovered = bitmap.readPixels();
                assertTrue(regionChanged(idle, hovered, 560,
                                (int) probe.pointerX(), (int) probe.pointerY(), 24),
                        "hovering the color control in merged colour row " + row + " changes its local pixels");
            }
        }
    }

    private static boolean regionChanged(byte[] before, byte[] after, int width,
                                         int cx, int cy, int radius) {
        int changed = 0;
        for (int y = Math.max(0, cy - radius); y <= Math.min(after.length / 4 / width - 1, cy + radius); y++) {
            for (int x = Math.max(0, cx - radius); x <= Math.min(width - 1, cx + radius); x++) {
                int i = (y * width + x) * 4;
                if (before[i] != after[i] || before[i + 1] != after[i + 1]
                        || before[i + 2] != after[i + 2] || before[i + 3] != after[i + 3]) {
                    changed++;
                }
            }
        }
        return changed > 40;
    }


    private record ColourProbe(SettingsSectionPage.ColorHit hit, float pointerX, float pointerY) {
    }

    private ColourProbe findColourHit(UiLayout layout, SettingsSectionPage.Row target) {
        for (float y = layout.list.y(); y < layout.list.bottom(); y += UiTokens.s(5)) {
            for (float x = layout.list.x(); x < layout.list.right(); x += UiTokens.s(5)) {
                SettingsSectionPage.ColorHit hit = page.colorHit(x, y, layout,
                        SettingsSection.APPEARANCE, 0);
                if (hit != null && hit.color() == target.color()) {
                    return new ColourProbe(hit, x, y);
                }
            }
        }
        return null;
    }

    private void selectTab(SettingsSection section, String chip) {
        int index = java.util.stream.IntStream.range(0, page.chips(section).size())
                .filter(i -> page.chips(section).get(i).id().equals(chip)).findFirst().orElseThrow();
        page.selectChip(section, index);
    }

    private void assertGroupHeadings(SettingsSection section, String chip, String... keys) {
        selectTab(section, chip);
        List<String> labels = page.rows(section).stream()
                .filter(r -> r.kind() == SettingsSectionPage.RowKind.LABEL)
                .map(SettingsSectionPage.Row::labelKey).toList();
        for (String key : keys) {
            assertTrue(labels.contains(key), section + " is missing " + key + ": " + labels);
        }
    }

    private void press(float x, float y) {
        assertTrue(page.themesPress(x, y, layout, SettingsSection.APPEARANCE, 0),
                "press outside strip at " + x + "," + y);
        page.endThemeStrip();
    }

    private float findAction(UiLayout.Rect rect, float y, String prefix) {
        return findActionFrom(rect, y, rect.x(), prefix);
    }

    private float findActionFrom(UiLayout.Rect rect, float y, float fromX, String prefix) {
        for (float x = Math.max(rect.x(), fromX); x <= rect.right(); x += UiTokens.s(2)) {
            actions.clear();
            press(x, y);
            if (!actions.isEmpty() && actions.get(0).startsWith(prefix)) {
                return x;
            }
        }
        throw new AssertionError("no " + prefix + " action in the rendered strip");
    }

    private static void writePng(Surface surface, String name) throws Exception {
        Path dir = Path.of(System.getProperty("atomchat.repoRoot", "."),
                ".work/2026-10-19-settings/evidence/png");
        Files.createDirectories(dir);
        try (io.github.humbleui.skija.Image image = surface.makeImageSnapshot();
             Data data = image.encodeToData(EncodedImageFormat.PNG)) {
            Files.write(dir.resolve(name), data.getBytes());
        }
    }

    @Test
    void presetNameInputKeepsEditsAfterFailureAndEscNeverSaves() throws ReflectiveOperationException {
        com.atom.chat.testing.MinecraftTestBootstrap.ensureInitialized();
        var config = AtomChatConfig.get();
        config.animationEnabled = false;
        var draft = AppearancePresetStore.captureDraft(config, null, 300, 520,
                com.atom.chat.wallpaper.WallpaperComposition.Direction.PORTRAIT);
        List<String> attempts = new ArrayList<>();
        page.openSavePreset(draft, 1, name -> {
            attempts.add(name);
            return attempts.size() == 2;
        });
        var dialog = page.confirmation();
        var routed = new com.atom.chat.ui.ConfirmationInput(page::confirmation, x -> (float) x,
                y -> (float) y, () -> "海岸 Coast", text -> {});
        try (var surface = Surface.makeRasterN32Premul(520, 900)) {
            dialog.render(surface.getCanvas(), layout.rect(), -1, -1, 1000);
            assertNotNull(dialog.focusedTextBounds(), "focus starts in the picker-styled field");
            assertTrue(routed.onKey(86, 0, 2));
            assertTrue(routed.onKey(257, 0, 0));
            assertTrue(dialog.namedActive(), "write failure keeps the modal and name");
            routed.onChar('!', 0);
            routed.onKey(257, 0, 0);
            assertEquals(List.of("海岸 Coast", "海岸 Coast!"), attempts);
            assertTrue(!dialog.namedActive());

            page.openSavePreset(draft, 2, name -> { attempts.add(name); return true; });
            dialog.render(surface.getCanvas(), layout.rect(), -1, -1, 1000);
            routed.onChar('x', 0);
            routed.onKey(256, 0, 0);
            assertTrue(!dialog.namedActive());
            assertEquals(2, attempts.size());
        }
    }

    @Test
    void thumbnailPaintUsesEachSavedImageAndFallsBackWhenItsOwnSourceIsMissing() throws Exception {
        var store = AppearancePresetStore.get();
        var cfg = AtomChatConfig.get();
        cfg.panelOpacity = 1;
        cfg.panelBgColor = 0xFF18191A;
        var blue = saveTintedPreset(store, cfg, "blue.png", 0xFF164EB5);
        var orange = saveTintedPreset(store, cfg, "orange.png", 0xFFE76E26);
        var missing = saveTintedPreset(store, cfg, "gone.png", 0xFF3CCA44);
        Files.delete(missing.source().path());
        com.atom.chat.wallpaper.WallpaperThumbnails.release();
        try (var surface = Surface.makeRasterN32Premul(300, 100);
             var bitmap = new Bitmap()) {
            bitmap.allocN32Pixels(300, 100);
            int bluePixel = 0, orangePixel = 0, missingPixel = 0;
            long stop = System.nanoTime() + 2_000_000_000L;
            do {
                var canvas = surface.getCanvas();
                surface.getCanvas().clear(0);
                com.atom.chat.theme.AppearancePresetPreview.draw(canvas, new UiLayout.Rect(0, 0, 100, 100), blue);
                com.atom.chat.theme.AppearancePresetPreview.draw(canvas, new UiLayout.Rect(100, 0, 100, 100), orange);
                com.atom.chat.theme.AppearancePresetPreview.draw(canvas, new UiLayout.Rect(200, 0, 100, 100), missing);
                assertTrue(surface.readPixels(bitmap, 0, 0));
                bluePixel = bitmap.getColor(50, 26);
                orangePixel = bitmap.getColor(150, 26);
                missingPixel = bitmap.getColor(250, 26);
                if (bluePixel == 0xFF164EB5 && orangePixel == 0xFFE76E26) break;
                Thread.sleep(5);
            } while (System.nanoTime() < stop);
            assertEquals(0xFF164EB5, bluePixel);
            assertEquals(0xFFE76E26, orangePixel);
            assertEquals(cfg.panelBgColor, missingPixel);
        } finally {
            com.atom.chat.wallpaper.WallpaperThumbnails.release();
        }
    }

    private AppearancePresetStore.Preset saveTintedPreset(AppearancePresetStore store, AtomChatConfig cfg,
                                                           String fileName, int color) throws Exception {
        Path file = tmp.resolve(fileName);
        try (var surface = Surface.makeRasterN32Premul(64, 64)) {
            surface.getCanvas().clear(color);
            try (var image = surface.makeImageSnapshot(); var data = image.encodeToData(EncodedImageFormat.PNG)) {
                Files.write(file, data.getBytes());
            }
        }
        var source = new com.atom.chat.wallpaper.WallpaperStore.Source(file, null, null);
        var draft = AppearancePresetStore.captureDraft(cfg, source, 100, 100,
                com.atom.chat.wallpaper.WallpaperComposition.Direction.PORTRAIT);
        return store.save(draft, "Coast").preset();
    }
}
