package com.atom.chat.wallpaper;

import com.atom.chat.render.CardBackdrop;
import com.atom.chat.ui.UiLayout;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Surface;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class WallpaperImmediateTest {
    @TempDir Path tmp;
    private ExecutorService worker;
    private Path dir;

    @BeforeEach void start() throws Exception {
        var field = WallpaperPresets.class.getDeclaredField("WORKER");
        field.setAccessible(true);
        worker = (ExecutorService) field.get(null);
        dir = tmp.resolve("wallpaper");
        WallpaperStore.init(dir);
        WallpaperPresets.viewport(320, 512, 100);
        WallpaperPresets.viewport(320, 512, 400);
        drain();
    }

    private void drain() throws Exception {
        worker.submit(() -> {}).get(10, TimeUnit.SECONDS);
    }

    @AfterEach void stop() throws Exception {
        WallpaperStore.init(null);
        drain();
        WallpaperImage.release();
    }

    @Test void everyColdSelectionDrawsTheOriginalBeforeAnyWorkerCanRun() throws Exception {
        var gate = new CountDownLatch(1);
        worker.submit(() -> { gate.await(); return null; });
        try {
            for (var preset : WallpaperPresets.presets()) {
                WallpaperPresets.apply(preset.id());
                assertEquals(preset.id(), WallpaperPresets.selectedId());
                assertTrue(WallpaperStore.isSet(), "blur must already be disabled");
                assertNull(WallpaperStore.current(), "the old file transaction has not run");
                assertFrame(preset.id(), 320, 512);
            }
        } finally {
            gate.countDown();
        }
        drain();
        assertEquals("silk", WallpaperStore.presetId());
        assertFrame("silk", 320, 512);
        assertArrayEquals(WallpaperPresets.renderPng("silk", 320, 512), Files.readAllBytes(WallpaperStore.current()));
        WallpaperStore.init(dir);
        assertFrame("silk", 320, 512);
    }

    @Test void readyRasterSurvivesPublicationAndRejectedConfigRestoresTheLastChoice() throws Exception {
        WallpaperPresets.apply("chalk");
        drain();
        var original = Files.readAllBytes(WallpaperStore.current());
        var callbacks = new LinkedBlockingQueue<Runnable>();
        WallpaperPresets.apply("fluid", callbacks::add, () -> false);
        var commit = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(commit);
        assertFrame("fluid", 320, 512);
        commit.run();
        assertEquals("atomchat.feedback.wallpaperPresetFailed", WallpaperPresets.error());
        assertFrame("chalk", 320, 512);
        assertEquals("chalk", Files.readString(dir.resolve("selected-preset.txt")));
        assertArrayEquals(original, Files.readAllBytes(WallpaperStore.current()));
        WallpaperStore.init(dir);
        assertEquals("chalk", WallpaperStore.presetId(), "rollback must restore the original binding");
        WallpaperPresets.apply("planes", callbacks::add, () -> true);
        commit = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(commit);
        Image ready = WallpaperImage.current(WallpaperStore.current());
        assertNotNull(ready);
        assertEquals(512, ready.getHeight());
        commit.run();
        assertSame(ready, WallpaperImage.current(WallpaperStore.current()), "no PNG round-trip or gap");
        assertEquals("", WallpaperPresets.error());
    }

    @Test void clearDuringFirstSelectionReportsSuccessAndRecordedFrameKeepsItsChoice() throws Exception {
        var gate = new CountDownLatch(1);
        worker.submit(() -> { gate.await(); return null; });
        try (var recorder = new io.github.humbleui.skija.PictureRecorder();
             var playback = Surface.makeRasterN32Premul(320, 512);
             var expected = Surface.makeRasterN32Premul(320, 512)) {
            WallpaperPresets.apply("silk");
            var canvas = recorder.beginRecording(io.github.humbleui.types.Rect.makeWH(320, 512));
            var panel = new UiLayout.Rect(0, 0, 320, 512);
            CardBackdrop.drawWallpaper(canvas, WallpaperImage.current(null), panel, 1);
            try (var picture = recorder.finishRecordingAsPicture();
                 var reference = Image.makeFromEncoded(WallpaperPresets.renderPng("silk", 320, 512))) {
                WallpaperPresets.apply("planes");
                assertFrame("planes", 320, 512);
                assertTrue(WallpaperStore.clear());
                assertNull(WallpaperImage.current(null));
                playback.getCanvas().drawPicture(picture);
                CardBackdrop.drawWallpaper(expected.getCanvas(), reference, panel, 1);
                try (Image actual = playback.makeImageSnapshot(); Image original = expected.makeImageSnapshot()) {
                    assertArrayEquals(pixels(original), pixels(actual));
                }
            }
        } finally {
            gate.countDown();
        }
        drain();
        assertFalse(WallpaperStore.isSet());
    }

    @Test void preparedImagesRetainAllPixelsAcrossUnevenBandBoundaries() throws Exception {
        for (int[] size : new int[][]{{320, 512}, {704, 320}, {576, 1024}}) {
            int w = size[0], h = size[1];
            for (var preset : WallpaperPresets.presets()) {
                byte[] reference = WallpaperPresets.renderPng(preset.id(), w, h);
                try (var bitmap = new Bitmap()) {
                    WallpaperRaster.render(bitmap, preset, w, h, 3);
                    try (var image = Image.makeFromBitmap(bitmap); var encoded = image.encodeToData()) {
                        assertNotNull(encoded);
                        assertArrayEquals(reference, encoded.getBytes(), preset.id() + " " + w + "x" + h);
                    }
                }
            }
        }
    }

    @Test void stagedBytesMustMatchEvenAcrossBlocksAndAtEof() throws Exception {
        Files.createDirectories(dir);
        var path = dir.resolve("staged-check");
        byte[] content = new byte[131073];
        new java.util.Random(7).nextBytes(content);
        Files.write(path, content);
        assertTrue(WallpaperStore.matchesValidated(path, content));
        content[65536] ^= 1;
        assertFalse(WallpaperStore.matchesValidated(path, content));
        content[65536] ^= 1;
        assertFalse(WallpaperStore.matchesValidated(path, java.util.Arrays.copyOf(content, content.length - 1)));
        assertFalse(WallpaperStore.matchesValidated(path, java.util.Arrays.copyOf(content, content.length + 1)));
    }

    private Image awaitStatic() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        Image image;
        while ((image = WallpaperImage.current(WallpaperStore.current())) == null && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertNotNull(image);
        return image;
    }

    @Test void stagedPixelsAreReadyAtCommitAndMatchTheOriginalDraw() throws Exception {
        for (int width : new int[]{320, 1025, 1080}) {
            var file = tmp.resolve("choice.png");
            var bytes = WallpaperPresets.renderPng("fluid", width, 512);
            Files.write(file, bytes);
            var checked = WallpaperStore.validateImage(file, null);
            try {
                checked.stage();
                assertTrue(WallpaperStore.replaceValidatedWithConfig(checked, null, () -> true));
                var image = WallpaperImage.current(WallpaperStore.current());
                assertNotNull(image, "no second load after a staged commit");
                assertNotNull(image.peekPixels(), "no deferred decode in draw");
                try (var baseline = WallpaperImage.downscale(Image.makeFromEncoded(bytes), WallpaperImage.MAX_DIM);
                     var target = Surface.makeRasterN32Premul(image.getWidth(), image.getHeight())) {
                    assertEquals(baseline.getWidth(), image.getWidth());
                    assertEquals(baseline.getHeight(), image.getHeight());
                    try (var bm = new Bitmap()) {
                        assertTrue(bm.allocN32Pixels(image.getWidth(), image.getHeight()));
                        target.getCanvas().clear(0);
                        target.getCanvas().drawImage(baseline, 0, 0);
                        assertTrue(target.readPixels(bm, 0, 0));
                        byte[] expected = bm.readPixels();
                        target.getCanvas().clear(0);
                        target.getCanvas().drawImage(image, 0, 0);
                        assertTrue(target.readPixels(bm, 0, 0));
                        assertArrayEquals(expected, bm.readPixels());
                    }
                    assertArrayEquals(pixels(baseline), pixels(image));
                }
            } finally {
                checked.discard();
            }
        }
    }

    @Test void clearingBeforeFirstFrameClosesTheUnclaimedRaster() throws Exception {
        var file = tmp.resolve("pending.png");
        Files.write(file, WallpaperPresets.renderPng("fluid", 320, 512));
        var checked = WallpaperStore.validateImage(file, null);
        try {
            checked.stage();
            assertTrue(WallpaperStore.replaceValidatedWithConfig(checked, null, () -> true));
            var field = WallpaperImage.class.getDeclaredField("prepared");
            field.setAccessible(true);
            var image = (Image) field.get(null);
            assertNotNull(image);
            assertTrue(WallpaperStore.clear());
            assertTrue(image.isClosed());
            assertNull(field.get(null));
        } finally {
            checked.discard();
        }
    }

    @Test void stagedPixelsCannotSurviveRollbackOrExternalReplacement() throws Exception {
        var file = tmp.resolve("choice.png");
        Files.write(file, WallpaperPresets.renderPng("planes", 320, 512));
        var other = WallpaperPresets.renderPng("fluid", 320, 512);
        assertTrue(WallpaperStore.setPng(other));
        var original = awaitStatic();
        for (boolean success : new boolean[]{false, true}) {
            var checked = WallpaperStore.validateImage(file, null);
            try {
                checked.stage();
                assertEquals(success, WallpaperStore.replaceValidatedWithConfig(checked, null, () -> success));
                if (success) assertTrue(WallpaperStore.setPng(other));
                assertSame(original, WallpaperImage.current(WallpaperStore.current()));
            } finally {
                checked.discard();
            }
        }
    }

    @Test void alternatingStaticImagesReuseOnlyTheirExactContentAndReleaseOnClose() throws Exception {
        byte[] first = WallpaperPresets.renderPng("fluid", 320, 512);
        byte[] second = WallpaperPresets.renderPng("planes", 320, 512);
        assertTrue(WallpaperStore.setPng(first));
        Image a = awaitStatic();
        assertTrue(WallpaperStore.setPng(second));
        Image b = awaitStatic();
        assertNotSame(a, b);
        assertFalse(a.isClosed());
        assertTrue(WallpaperStore.setPng(first));
        assertSame(a, WallpaperImage.current(WallpaperStore.current()));
        WallpaperThumbnails.release();
        assertTrue(b.isClosed());
        assertFalse(a.isClosed());
        assertTrue(WallpaperStore.setPng(second));
        WallpaperImage.duringExit(WallpaperStore.current());
        assertTrue(a.isClosed());
        WallpaperImage.release();
    }

    @Test void visibleStripPreparesOriginalsAndReleasesThemOnClose() throws Exception {
        for (var preset : WallpaperPresets.presets()) WallpaperPresets.preview(preset.id());
        for (int i = 0; i <= WallpaperPresets.presets().length; i++) drain();
        var gate = new CountDownLatch(1);
        worker.submit(() -> { gate.await(); return null; });
        try {
            WallpaperPresets.apply("fluid");
            Image original = WallpaperImage.current(null);
            assertNotNull(original);
            assertEquals(320, original.getWidth());
            assertEquals(512, original.getHeight());
            assertFrame("fluid", 320, 512);
            WallpaperThumbnails.release();
            assertFrame("fluid", 320, 512);
            WallpaperPresets.apply("planes");
            assertTrue(WallpaperImage.isDirect(WallpaperImage.current(null)));
            assertFrame("planes", 320, 512);
        } finally {
            gate.countDown();
        }
        drain();
        assertEquals("planes", WallpaperStore.presetId());
    }

    @Test void resizingDoesNotCommitTheOldSizeOrOverrideANewerCustomChoice() throws Exception {
        var callbacks = new LinkedBlockingQueue<Runnable>();
        WallpaperPresets.apply("chalk", callbacks::add, () -> true);
        var before = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(before);
        WallpaperPresets.viewport(510, 318, 1000);
        WallpaperPresets.viewport(510, 318, 1300);
        var after = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(after);
        before.run();
        assertNull(WallpaperStore.current());
        assertFrame("chalk", 512, 320);
        after.run();
        assertArrayEquals(WallpaperPresets.renderPng("chalk", 512, 320), Files.readAllBytes(WallpaperStore.current()));
        WallpaperPresets.apply("silk", callbacks::add, () -> fail("stale"));
        var stale = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(stale);
        var custom = WallpaperPresets.renderPng("planes", 100, 50);
        assertTrue(WallpaperStore.setPng(custom));
        stale.run();
        drain();
        assertArrayEquals(custom, Files.readAllBytes(WallpaperStore.current()));
        assertEquals("", WallpaperPresets.selectedId());
        try (var files = Files.list(dir)) {
            assertEquals(java.util.List.of("wallpaper.png"), files.map(p -> p.getFileName().toString()).toList());
        }
    }

    @Test void blockedDiskRollsBackAndRetryRecovers() throws Exception {
        Files.createDirectories(dir.resolve("wallpaper.png"));
        WallpaperPresets.apply("strata", Runnable::run, () -> fail("must not commit"));
        drain();
        assertFalse(WallpaperStore.isSet());
        assertNull(WallpaperImage.current(WallpaperStore.current()));
        assertEquals("atomchat.feedback.wallpaperPresetFailed", WallpaperPresets.error());
        Files.delete(dir.resolve("wallpaper.png"));
        WallpaperPresets.apply("ribbons");
        drain();
        assertFrame("ribbons", 320, 512);
        assertEquals("", WallpaperPresets.error());
    }

    @Test void invalidExternalReplacementKeepsLastGoodPixelsAndRecoveryCancelsPendingSave() throws Exception {
        WallpaperPresets.apply("chalk");
        drain();
        Path path = WallpaperStore.current();
        var original = Files.readAllBytes(path);
        var revision = WallpaperStore.revision();
        WallpaperStore.refresh();
        assertEquals(revision, WallpaperStore.revision(), "self writes must not invalidate the frame");
        Files.write(path, java.util.Arrays.copyOf(original, original.length / 2));
        WallpaperStore.refresh();
        assertEquals(revision, WallpaperStore.revision());
        assertFrame("chalk", 320, 512);
        var callbacks = new LinkedBlockingQueue<Runnable>();
        WallpaperPresets.apply("silk", callbacks::add, () -> fail("stale selection"));
        var stale = callbacks.poll(10, TimeUnit.SECONDS);
        assertNotNull(stale);
        var custom = WallpaperPresets.renderPng("planes", 160, 256);
        Files.write(path, custom);
        Files.delete(dir.resolve("selected-preset.txt"));
        WallpaperStore.refresh();
        stale.run();
        assertEquals("", WallpaperPresets.selectedId());
        assertFalse(WallpaperPresets.loading());
        assertArrayEquals(custom, Files.readAllBytes(path));
    }

    @Test void externalWallpaperWithAnOldMarkerSurvivesResizeAndRestart() throws Exception {
        WallpaperPresets.apply("chalk");
        drain();
        assertEquals("chalk", WallpaperStore.presetId());
        var custom = WallpaperPresets.renderPng("silk", 127, 153);
        Path path = WallpaperStore.current();
        Files.write(path, custom);
        WallpaperStore.refresh();
        resize(640, 384, 2000);
        assertArrayEquals(custom, Files.readAllBytes(path), "stale marker must not regenerate on resize");
        assertEquals("", WallpaperStore.presetId());
        WallpaperStore.init(dir);
        resize(320, 512, 3000);
        assertArrayEquals(custom, Files.readAllBytes(path));
        assertFalse(WallpaperStore.isGeneratedImage());
    }

    @Test void anOfflineReplacementCannotInheritTheGeneratedMarker() throws Exception {
        WallpaperPresets.apply("fluid");
        drain();
        Path path = WallpaperStore.current();
        WallpaperStore.init(null);
        var replacement = WallpaperPresets.renderPng("planes", 320, 512);
        Files.write(path, replacement);
        WallpaperStore.init(dir);
        resize(512, 320, 4000);
        assertArrayEquals(replacement, Files.readAllBytes(path));
        assertEquals("", WallpaperStore.presetId());
    }

    @Test void resizeCannotOvertakeTheWatcherOnExternalReplacement() throws Exception {
        WallpaperPresets.apply("chalk");
        drain();
        Path path = WallpaperStore.current();
        var replacement = WallpaperPresets.renderPng("planes", 320, 512);
        Files.write(path, replacement);
        resize(512, 320, 5000);
        assertArrayEquals(replacement, Files.readAllBytes(path));
        WallpaperStore.refresh();
        assertEquals("", WallpaperStore.presetId());
    }

    @Test void replacementBeforeFirstMigrationNeverAcquiresTheOldPresetIdentity() throws Exception {
        Files.createDirectories(dir);
        Path image = dir.resolve("wallpaper.png");
        Files.write(image, WallpaperPresets.renderPng("cobalt", 320, 512));
        Files.writeString(dir.resolve("selected-preset.txt"), "cobalt");
        // Same dimensions and a valid built-in image, but not the one named by the marker.
        byte[] replacement = WallpaperPresets.renderPng("silk", 320, 512);
        Files.write(image, replacement);
        WallpaperStore.init(dir);
        resize(512, 320, 9000);
        assertArrayEquals(replacement, Files.readAllBytes(image));
        assertEquals("", WallpaperStore.presetId());
        assertFalse(Files.exists(dir.resolve("selected-preset.identity")));
        WallpaperStore.init(dir);
        resize(640, 384, 10000);
        assertEquals("", WallpaperStore.presetId());
        assertArrayEquals(replacement, Files.readAllBytes(image));
    }

    @Test void authenticLegacyImagesBindOnceAtTheirOriginalSize() throws Exception {
        Files.createDirectories(dir);
        Path path = dir.resolve("wallpaper.png");
        Path binding = dir.resolve("selected-preset.identity");
        for (var preset : WallpaperPresets.presets()) {
            Files.deleteIfExists(binding);
            byte[] original = WallpaperPresets.legacyPng(preset.id(), 320, 512);
            Files.write(path, original);
            Files.writeString(dir.resolve("selected-preset.txt"), preset.id());
            WallpaperStore.init(dir);
            resize(320, 512, 1000);
            assertEquals(preset.id(), WallpaperStore.presetId());
            assertTrue(Files.isRegularFile(binding));
            assertArrayEquals(original, Files.readAllBytes(path));
            WallpaperStore.init(dir);
            assertEquals(preset.id(), WallpaperStore.presetId(), "restart must reuse a validated binding");
        }
    }

    @Test void unverifiedLegacyImageCannotRedrawWhileTheCpuWorkerIsBusy() throws Exception {
        Files.createDirectories(dir);
        byte[] original = WallpaperPresets.renderPng("fluid", 320, 512);
        Path image = Files.write(dir.resolve("wallpaper.png"), original);
        Files.writeString(dir.resolve("selected-preset.txt"), "fluid");
        var gate = new CountDownLatch(1);
        worker.submit(() -> { gate.await(); return null; });
        try {
            WallpaperStore.init(dir);
            WallpaperPresets.viewport(320, 512, 1000);
            assertEquals("", WallpaperStore.presetId());
            assertFalse(Files.exists(dir.resolve("selected-preset.identity")));
            assertArrayEquals(original, Files.readAllBytes(image));
            assertTrue(WallpaperStore.clear());
        } finally {
            gate.countDown();
        }
        drain();
        assertFalse(Files.exists(dir.resolve("selected-preset.identity")));
        assertFalse(WallpaperStore.isSet());
    }

    @Test void oldIdOnlyMarkerCannotReattachAfterRefreshAndRestart() throws Exception {
        Files.createDirectories(dir);
        Path path = dir.resolve("wallpaper.png");
        Files.write(path, WallpaperPresets.renderPng("planes", 320, 512));
        Files.writeString(dir.resolve("selected-preset.txt"), "planes");
        WallpaperStore.init(dir);
        resize(320, 512, 1000);
        assertEquals("planes", WallpaperStore.presetId());
        var replacement = WallpaperPresets.renderPng("chalk", 320, 512);
        var swap = Files.write(tmp.resolve("external.png"), replacement);
        Files.move(swap, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        WallpaperStore.refresh();
        assertEquals("", WallpaperStore.presetId());
        WallpaperStore.init(dir);
        assertEquals("", WallpaperStore.presetId());
        resize(640, 384, 8000);
        assertArrayEquals(replacement, Files.readAllBytes(path));
    }

    @Test void legacyMarkerStillResizesUntilItsImageIsExternallyReplaced() throws Exception {
        Files.createDirectories(dir);
        Path path = dir.resolve("wallpaper.png");
        Files.write(path, WallpaperPresets.renderPng("planes", 320, 512));
        Files.writeString(dir.resolve("selected-preset.txt"), "planes");
        WallpaperStore.init(dir);
        resize(320, 512, 1000);
        assertEquals("planes", WallpaperStore.presetId());
        resize(512, 320, 6000);
        assertArrayEquals(WallpaperPresets.renderPng("planes", 512, 320), Files.readAllBytes(path));
        WallpaperStore.init(dir);
        assertEquals("planes", WallpaperStore.presetId());
        var replacement = WallpaperPresets.renderPng("strata", 512, 320);
        Files.write(path, replacement);
        WallpaperStore.refresh();
        WallpaperStore.init(dir);
        resize(320, 512, 7000);
        assertArrayEquals(replacement, Files.readAllBytes(path));
        assertEquals("", WallpaperStore.presetId());
    }

    private void resize(int width, int height, long now) throws Exception {
        WallpaperPresets.viewport(width, height, now);
        WallpaperPresets.viewport(width, height, now + 300);
        drain();
        drain();
    }

    @Test void validatedApplicationNeverReopensOrSubstitutesTheSource() throws Exception {
        Path source = tmp.resolve("original.PNG");
        byte[] original = WallpaperPresets.renderPng("planes", 128, 256);
        Files.write(source, original);
        String expected = WallpaperStore.validatedIdentity(source);
        var image = WallpaperStore.validateImage(source, expected);
        assertEquals(expected, image.identity());

        Files.write(source, WallpaperPresets.renderPng("chalk", 128, 256));
        assertThrows(java.io.IOException.class, () -> WallpaperStore.validateImage(source, expected));
        var crop = new WallpaperComposition(WallpaperComposition.Frame.FULL,
                new WallpaperComposition.Frame(.1, 0, .9, 1));
        assertTrue(WallpaperStore.replaceValidatedWithConfig(image, crop, () -> true));
        assertArrayEquals(original, Files.readAllBytes(WallpaperStore.current()));
        assertTrue(WallpaperStore.matchesCurrent(expected, crop));

        var other = WallpaperStore.validateImage(source, null);
        Files.delete(source);
        assertFalse(WallpaperStore.replaceValidatedWithConfig(other, null, () -> false));
        assertTrue(WallpaperStore.matchesCurrent(expected, crop));
        assertTrue(WallpaperStore.replaceValidatedWithConfig(other, null, () -> true));
        assertTrue(WallpaperStore.matchesCurrent(other.identity(), null));
        assertFalse(WallpaperStore.replaceValidatedWithConfig(null, null, () -> fail("missing image")));
        assertTrue(WallpaperStore.isSet());
    }

    @Test void validatedApplicationRejectsIncompletePixelsAndUnsupportedNames() throws Exception {
        byte[] png = WallpaperPresets.renderPng("planes", 144, 256);
        var truncated = Files.write(tmp.resolve("cut.png"), java.util.Arrays.copyOf(png, png.length / 2));
        var wrongName = Files.write(tmp.resolve("wrong.txt"), png);
        assertThrows(java.io.IOException.class, () -> WallpaperStore.validateImage(truncated, null));
        assertThrows(java.io.IOException.class, () -> WallpaperStore.validateImage(wrongName, null));
        assertFalse(WallpaperStore.isSet());
    }

    private static void assertFrame(String id, int width, int height) {
        Image first = WallpaperImage.current(WallpaperStore.current());
        assertNotNull(first, id);
        try (Image original = Image.makeFromEncoded(WallpaperPresets.renderPng(id, width, height))) {
            assertArrayEquals(pixels(original), pixels(first), id);
        }
    }

    private static byte[] pixels(Image image) {
        try (var surface = Surface.makeRasterN32Premul(311, 504); var bitmap = new Bitmap()) {
            CardBackdrop.drawWallpaper(surface.getCanvas(), image, new UiLayout.Rect(0, 0, 311, 504), .83F);
            assertTrue(bitmap.allocN32Pixels(311, 504));
            assertTrue(surface.readPixels(bitmap, 0, 0));
            return bitmap.readPixels();
        }
    }
}
