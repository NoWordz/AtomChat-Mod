package com.atom.chat.settings;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.render.CardBackdrop;
import com.atom.chat.theme.AppearancePresetStore;
import com.atom.chat.wallpaper.WallpaperImage;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.chat.theme.ThemeService;
import com.atom.chat.ui.ThemeReveal;
import com.atom.chat.ui.UiLayout;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Surface;
import com.atom.lib.design.atomchat.UiTokens;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

class ThemeRevealSelectionTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path tmp;
    private Object provider, previousConfig, store;
    private java.lang.reflect.Field platform, config, presets;

    @org.junit.jupiter.api.BeforeEach void prepare() throws Exception {
        platform = com.atom.chat.platform.Platform.class.getDeclaredField("provider");
        config = AtomChatConfig.class.getDeclaredField("instance");
        presets = com.atom.chat.theme.AppearancePresetStore.class.getDeclaredField("shared");
        platform.setAccessible(true);
        config.setAccessible(true);
        presets.setAccessible(true);
        provider = platform.get(null);
        previousConfig = config.get(null);
        store = presets.get(null);
        com.atom.chat.platform.Platform.install(new com.atom.chat.platform.Platform.Provider() {
            public java.nio.file.Path configDir() { return tmp.resolve("config"); }
            public java.nio.file.Path gameDir() { return tmp.resolve("game"); }
            public boolean isModLoaded(String id) { return false; }
        });
        config.set(null, new AtomChatConfig());
        com.atom.chat.theme.AppearancePresetStore.init(tmp.resolve("presets"));
        WallpaperStore.init(tmp.resolve("wallpaper"));
    }

    @org.junit.jupiter.api.AfterEach void restore() throws Exception {
        WallpaperImage.release();
        WallpaperStore.init(null);
        platform.set(null, provider);
        config.set(null, previousConfig);
        presets.set(null, store);
    }

    private static final int OLD = 0xFF304050;
    private static final int NEW = 0xFFE0A010;
    private static final UiLayout.Rect PANEL = new UiLayout.Rect(0, 0, 240, 160);

    private static int pixel(Surface surface, int x, int y) {
        try (var bitmap = new Bitmap()) {
            assertTrue(bitmap.allocN32Pixels(1, 1));
            assertTrue(surface.readPixels(bitmap, x, y));
            return bitmap.getColor(0, 0);
        }
    }

    private static void paint(ThemeReveal reveal, Surface surface, int color) {
        var canvas = surface.getCanvas();
        canvas.clear(0);
        int save = canvas.getSaveCount();
        UiLayout.Rect panel = reveal.active() ? reveal.frame().panel() : PANEL;
        if (reveal.painting()) {
            reveal.paint(canvas, surface, panel, 1, c -> reveal.tint(c, panel, color));
        } else {
            reveal.tint(canvas, panel, color);
        }
        assertEquals(save, canvas.getSaveCount());
    }

    @Test void onlyThePrivateSnapshotUsesLayerBlendingOnGl() {
        try (var reveal = new ThemeReveal(r -> r); var surface = Surface.makeRasterN32Premul(240, 160)) {
            var canvas = surface.getCanvas();
            int translucent = 0x80224488;
            canvas.clear(0);
            reveal.tint(canvas, PANEL, translucent);
            int ordinary = pixel(surface, 100, 80);
            canvas.clear(0);
            reveal.select(new UiLayout.Rect(20, 60, 40, 40), () -> true);
            reveal.paint(canvas, surface, PANEL, 1, layer -> {
                assertNotSame(canvas, layer);
                assertTrue(reveal.capturing());
                reveal.tint(layer, PANEL, translucent);
            });
            assertFalse(reveal.capturing());
            assertEquals(ordinary, pixel(surface, 100, 80));
            long now = System.nanoTime();
            reveal.advance(now, PANEL, 1);
            reveal.advance(now + 200_000_000L, PANEL, 1);
            reveal.paint(canvas, surface, PANEL, 1, layer -> {
                assertSame(canvas, layer);
                assertFalse(reveal.capturing());
                reveal.tint(layer, PANEL, NEW);
            });
            assertEquals(NEW, pixel(surface, 40, 80));
        }
    }

    @Test void closingDuringPreparationDoesNotJoinAndANewerAppearanceWins() throws Exception {
        var library = AppearancePresetStore.get();
        var cfg = AtomChatConfig.get();
        var file = tmp.resolve("pick.png");
        try (var source = Surface.makeRasterN32Premul(12, 12);
             var image = source.makeImageSnapshot(); var bytes = image.encodeToData()) {
            Files.write(file, bytes.getBytes());
        }
        var card = library.saveCurrent(cfg, file).preset();
        assertNotNull(card);
        var original = cfg.accentColor;
        var completion = new java.util.concurrent.LinkedBlockingQueue<Runnable>();
        var feedback = new java.util.ArrayList<Boolean>();
        var reveal = new ThemeReveal(r -> r);
        // Preparation needs directory() on the worker, so it cannot finish before the monitor is released.
        synchronized (WallpaperStore.class) {
            reveal.selectPreset(PANEL, card.id(), feedback::add, completion::add);
            reveal.beginFrame();
            assertFalse(reveal.painting());
            assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), reveal::close);
            assertTrue(feedback.isEmpty());
            cfg.accentColor ^= 0x00001111;
        }
        var callback = completion.poll(5, java.util.concurrent.TimeUnit.SECONDS);
        assertNotNull(callback);
        callback.run();
        assertEquals(java.util.List.of(false), feedback);
        assertNotEquals(original, cfg.accentColor);
        assertFalse(WallpaperStore.isSet());
        var first = library.prepareSelection(card.id());
        var second = library.prepareSelection(card.id());
        assertFalse(first.commit());
        WallpaperStore.clear();
        assertFalse(second.commit());
        assertFalse(WallpaperStore.isSet());
        var last = library.prepareSelection(card.id());
        assertTrue(last.commit());
        assertFalse(last.commit());
        assertTrue(WallpaperStore.isSet());
        try (var files = Files.list(tmp.resolve("wallpaper"))) {
            assertTrue(files.noneMatch(path -> path.getFileName().toString().startsWith(".incoming-")));
        }
    }

    @Test void realStripRejectsDragAndUsesScrolledCardCenterIncludingPageMotion() {
        var page = new SettingsSectionPage();
        var layout = UiLayout.ofDetail(10, 10, 520, 900);
        var section = SettingsSection.APPEARANCE;
        var row = page.themesRowRect(layout, section, 0);
        float stride = UiTokens.THEME_CARD_W + UiTokens.THEME_CARD_GAP;
        float x = row.x() + UiTokens.SETTINGS_ROW_PAD + 5;
        float y = row.y() + UiTokens.s(28) + 5;
        try (var reveal = page.connectThemeReveal(r -> new UiLayout.Rect(r.x() + 6, r.y() + 8, r.w(), r.h()));
             var surface = Surface.makeRasterN32Premul(560, 940)) {
            assertTrue(page.themesPress(x, y, layout, section, 0));
            page.dragThemeStrip(x - stride, y, row);
            page.endThemeStrip(x, y, layout);
            assertFalse(reveal.painting());
            page.staggerHits().add(row, 3, 4, 1);
            assertTrue(page.themesPress(x, y, layout, section, 0));
            page.endThemeStrip(x, y, layout);
            assertTrue(reveal.painting());
            reveal.paint(surface.getCanvas(), surface, layout.rect(), 1, c -> reveal.tint(c, layout.rect(), OLD));
            assertTrue(reveal.active());
            assertEquals(ThemeService.presets()[0].id(), AtomChatConfig.get().themeName);
            assertEquals(x - 5 + UiTokens.THEME_CARD_W / 2 + 9, reveal.frame().cx(), 0.001);
            assertEquals(y - 5 + UiTokens.THEME_CARD_H / 2 + 12, reveal.frame().cy(), 0.001);
        }
    }

    @Test void firstMiddleAndLastPixelsAndInterruptedRevealUseTheActualComposite() {
        try (var reveal = new ThemeReveal(r -> r); var surface = Surface.makeRasterN32Premul(240, 160)) {
            var card = new UiLayout.Rect(20, 60, 40, 40);
            reveal.select(card, () -> true);
            paint(reveal, surface, OLD);
            long now = System.nanoTime();
            reveal.advance(now, PANEL, 1);
            paint(reveal, surface, NEW);
            assertEquals(OLD, pixel(surface, 40, 80));
            assertEquals(OLD, pixel(surface, 200, 80));
            reveal.advance(now + 160_000_000L, PANEL, 1);
            paint(reveal, surface, NEW);
            assertEquals(NEW, pixel(surface, 40, 80));
            assertEquals(OLD, pixel(surface, 200, 80));
            assertEquals(Math.hypot(200, 80) / 2, reveal.frame().radius(), .001);
            reveal.select(new UiLayout.Rect(180, 60, 40, 40), () -> true);
            paint(reveal, surface, NEW);
            reveal.advance(now + 170_000_000L, PANEL, 1);
            paint(reveal, surface, 0xFFDDCCFF);
            assertEquals(NEW, pixel(surface, 40, 80));
            assertEquals(OLD, pixel(surface, 200, 80));
            reveal.advance(now + 490_000_000L, PANEL, 1);
            assertFalse(reveal.painting());
            paint(reveal, surface, 0xFFDDCCFF);
            assertEquals(0xFFDDCCFF, pixel(surface, 40, 80));
            assertEquals(0xFFDDCCFF, pixel(surface, 200, 80));
        }
    }

    @Test void densityCornersAndInputFollowOnePhysicalPanelDuringResize() {
        try (var reveal = new ThemeReveal(r -> r); var surface = Surface.makeRasterN32Premul(240, 160)) {
            reveal.select(new UiLayout.Rect(20, 60, 40, 40), () -> true);
            paint(reveal, surface, OLD);
            float initialRadius = reveal.frame().corner();
            AtomChatConfig.get().cornerRadius = 0;
            var destination = new UiLayout.Rect(20, 30, 180, 140);
            long now = System.nanoTime();
            reveal.advance(now, destination, 2);
            reveal.advance(now + 160_000_000L, destination, 2);
            var frame = reveal.frame();
            assertEquals(1.5F, frame.density());
            assertEquals(20, frame.panel().x() * frame.density(), .001);
            assertEquals(30, frame.panel().y() * frame.density(), .001);
            assertEquals(300, frame.panel().w() * frame.density(), .001);
            assertEquals(220, frame.panel().h() * frame.density(), .001);
            assertEquals(40, frame.cx() * frame.density(), .001);
            assertEquals(frame.cx(), reveal.pointer(20, 2), .001);
            assertEquals(initialRadius / 2, frame.corner() * frame.density(), .001);
            reveal.advance(now + 320_000_000L, destination, 2);
            assertFalse(reveal.active());
            assertEquals(20, reveal.pointer(20, 2));
        }
    }

    @Test void closeFailureAndMotionGatesDoNotLeaveAStaleLayerOrDeferredAction() {
        var calls = new java.util.ArrayList<String>();
        try (var reveal = new ThemeReveal(r -> r); var surface = Surface.makeRasterN32Premul(240, 160)) {
            reveal.select(PANEL, () -> calls.add("superseded"));
            reveal.select(PANEL, () -> false);
            paint(reveal, surface, OLD);
            assertFalse(reveal.painting());
            assertTrue(calls.isEmpty());
            AtomChatConfig.get().animationEnabled = false;
            reveal.select(PANEL, () -> calls.add("disabled"));
            assertEquals(java.util.List.of("disabled"), calls);
            assertFalse(reveal.painting());
            AtomChatConfig.get().animationEnabled = true;
            AtomChatConfig.get().graphicsQuality = com.atom.chat.config.GraphicsQuality.PERFORMANCE;
            reveal.select(PANEL, () -> calls.add("performance"));
            assertFalse(reveal.painting());
            AtomChatConfig.get().graphicsQuality = com.atom.chat.config.GraphicsQuality.ULTRA;
            reveal.select(PANEL, () -> calls.add("running"));
            paint(reveal, surface, OLD);
            assertTrue(reveal.active());
            reveal.select(PANEL, () -> calls.add("closing"));
            reveal.close();
            assertFalse(reveal.painting());
        }
        assertEquals(java.util.List.of("disabled", "performance", "running", "closing"), calls);
    }

    @Test void customCardCommitAndDecodedWallpaperRevealTogetherThenReturnToNoWallpaper() throws Exception {
        var page = new SettingsSectionPage();
        var feedback = new java.util.ArrayList<String>();
        var host = (SettingsActions.Host) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{SettingsActions.Host.class}, (proxy, method, args) -> {
                    return switch (method.getName()) {
                        case "sectionPage" -> page;
                        case "avatarStore" -> null;
                        case "feedback" -> { feedback.add((String) args[0]); yield null; }
                        default -> throw new AssertionError(method);
                    };
                });
        new SettingsActions(host);
        var cfg = AtomChatConfig.get();
        cfg.panelOpacity = 1;
        var store = AppearancePresetStore.get();
        var file = tmp.resolve("custom.png");
        try (var source = Surface.makeRasterN32Premul(16, 16)) {
            source.getCanvas().clear(NEW);
            try (var image = source.makeImageSnapshot(); var png = image.encodeToData()) {
                Files.write(file, png.getBytes());
            }
        }
        ThemeService.apply(cfg, ThemeService.MINIMAL.id());
        var custom = store.saveCurrent(cfg, file);
        assertTrue(custom.ok(), custom.error());
        ThemeService.apply(cfg, ThemeService.RAVEN.id());
        var plain = store.saveCurrent(cfg, null);
        assertTrue(plain.ok(), plain.error());
        cfg.halfScreenMode = true;
        var layout = UiLayout.ofDetail(0, 0, 2400, 900, true);
        var row = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
        float stride = UiTokens.THEME_CARD_W + UiTokens.THEME_CARD_GAP;
        float x = row.x() + UiTokens.SETTINGS_ROW_PAD + (1 + ThemeService.presets().length) * stride + 6;
        float y = row.y() + UiTokens.s(28) + UiTokens.THEME_CARD_H / 2;
        try (var reveal = page.connectThemeReveal(r -> PANEL);
             var surface = Surface.makeRasterN32Premul(240, 160)) {
            assertTrue(page.themesPress(x, y, layout, SettingsSection.APPEARANCE, 0));
            page.endThemeStrip(x, y, layout);
            paint(reveal, surface, OLD);
            assertEquals(custom.preset().id(), cfg.selectedAppearancePresetId);
            assertEquals(ThemeService.MINIMAL.id(), cfg.themeName);
            assertTrue(WallpaperStore.isSet());
            assertTrue(reveal.active());
            assertEquals(0, reveal.frame().corner());
            long now = System.nanoTime();
            reveal.advance(now, PANEL, 1);
            assertEquals(0, reveal.frame().radius());
            var wallpaper = WallpaperImage.current(WallpaperStore.current());
            long until = now + 2_000_000_000L;
            while (wallpaper == null && System.nanoTime() < until) {
                Thread.sleep(5);
                wallpaper = WallpaperImage.current(WallpaperStore.current());
            }
            assertNotNull(wallpaper);
            reveal.advance(now, PANEL, 1);
            reveal.advance(now + 160_000_000L, PANEL, 1);
            var decoded = wallpaper;
            var canvas = surface.getCanvas();
            canvas.clear(0);
            reveal.paint(canvas, surface, PANEL, 1, layer -> {
                reveal.tint(layer, PANEL, cfg.panelBgColor);
                CardBackdrop.drawWallpaper(layer, decoded, PANEL, cfg.panelOpacity);
                try (var paint = new io.github.humbleui.skija.Paint().setColor(cfg.accentColor)) {
                    layer.drawRect(io.github.humbleui.types.Rect.makeXYWH(0, 90, 240, 12), paint);
                }
            });
            assertEquals(NEW, pixel(surface, 120, 80));
            assertEquals(cfg.accentColor, pixel(surface, 120, 96));
            assertEquals(OLD, pixel(surface, 12, 80));
            assertEquals(OLD, pixel(surface, 12, 96));
            // The live side must keep consuming new image samples under the same clip.
            try (var next = Surface.makeRasterN32Premul(16, 16)) {
                next.getCanvas().clear(0xFF206080);
                try (var sample = next.makeImageSnapshot()) {
                    reveal.advance(now + 180_000_000L, PANEL, 1);
                    canvas.clear(0);
                    reveal.paint(canvas, surface, PANEL, 1, layer ->
                            CardBackdrop.drawWallpaper(layer, sample, PANEL, cfg.panelOpacity));
                    assertEquals(0xFF206080, pixel(surface, 120, 80));
                    assertEquals(OLD, pixel(surface, 12, 80));
                }
            }
            reveal.advance(now + 320_000_000L, PANEL, 1);
            assertFalse(reveal.painting());
            assertTrue(page.themesPress(x + stride, y, layout, SettingsSection.APPEARANCE, 0));
            page.endThemeStrip(x + stride, y, layout);
            reveal.paint(canvas, surface, PANEL, 1, layer ->
                    CardBackdrop.drawWallpaper(layer, decoded, PANEL, cfg.panelOpacity));
            assertEquals(plain.preset().id(), cfg.selectedAppearancePresetId);
            assertFalse(WallpaperStore.isSet());
            WallpaperImage.current(null);
            reveal.advance(now, PANEL, 1);
            reveal.advance(now + 160_000_000L, PANEL, 1);
            paint(reveal, surface, cfg.panelBgColor);
            assertEquals(cfg.panelBgColor, pixel(surface, 120, 80));
            assertEquals(NEW, pixel(surface, 12, 80));
            assertEquals(java.util.List.of("atomchat.feedback.presetApplied", "atomchat.feedback.presetApplied"), feedback);
            cfg.animationEnabled = false;
            var disabled = store.saveCurrent(cfg, null);
            assertTrue(disabled.ok(), disabled.error());
            cfg.animationEnabled = true;
            float last = x + 2 * stride;
            assertTrue(page.themesPress(last, y, layout, SettingsSection.APPEARANCE, 0));
            page.endThemeStrip(last, y, layout);
            assertFalse(reveal.painting());
            assertFalse(cfg.animationEnabled);
            assertEquals(disabled.preset().id(), cfg.selectedAppearancePresetId);
        }
    }

    @Test void decodeFailureReleasesOutgoingPixelsAndTheNextRevealStillWorks() throws Exception {
        try (var reveal = new ThemeReveal(r -> r); var surface = Surface.makeRasterN32Premul(240, 160)) {
            try (var image = surface.makeImageSnapshot(); var png = image.encodeToData()) {
                assertTrue(WallpaperStore.setPng(png.getBytes()));
            }
            Files.delete(WallpaperStore.current());
            reveal.select(PANEL, () -> true);
            paint(reveal, surface, OLD);
            long now = System.nanoTime();
            reveal.advance(now, PANEL, 1);
            assertTrue(reveal.active());
            reveal.advance(now + 2_100_000_000L, PANEL, 1);
            assertFalse(reveal.painting());
            WallpaperStore.clear();
            reveal.select(PANEL, () -> true);
            paint(reveal, surface, OLD);
            assertTrue(reveal.active());
            AtomChatConfig.get().animationEnabled = false;
            reveal.advance(now, PANEL, 1);
            assertFalse(reveal.painting());
        }
    }

    @Test void failedBuiltInSaveLeavesTheSelectedThemeIntact() throws Exception {
        AtomChatConfig cfg = AtomChatConfig.get();
        cfg.animationEnabled = false;
        ThemeService.apply(cfg, ThemeService.FROSTED);
        cfg.selectedAppearancePresetId = "old";
        var previous = com.atom.chat.theme.AppearancePresetStore.Snapshot.capture(cfg);
        var path = tmp.resolve("config/atomchat/atomchat-client.json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, "{broken");
        var page = new SettingsSectionPage();
        var layout = com.atom.chat.ui.UiLayout.ofDetail(10, 10, 520, 900);
        var rect = page.themesRowRect(layout, SettingsSection.APPEARANCE, 0);
        float x = rect.x() + UiTokens.SETTINGS_ROW_PAD + UiTokens.THEME_CARD_W + UiTokens.THEME_CARD_GAP + 5;
        float y = rect.y() + UiTokens.s(28) + 5;
        assertTrue(page.themesPress(x, y, layout, SettingsSection.APPEARANCE, 0));
        page.endThemeStrip(x, y, layout);
        assertEquals("old", cfg.selectedAppearancePresetId);
        assertEquals(previous, com.atom.chat.theme.AppearancePresetStore.Snapshot.capture(cfg));
    }
}
