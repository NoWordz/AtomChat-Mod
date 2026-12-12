package com.atom.chat.render;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.GraphicsQuality;
import com.atom.chat.ui.UiLayout;
import io.github.humbleui.skija.*;
import io.github.humbleui.types.Rect;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CardBackdropTest {
    private static final UiLayout.Rect PANEL = new UiLayout.Rect(0, 0, 180, 120);
    private static final Rect BOUNDS = Rect.makeWH(180, 120);

    @Test void wallpaperGlassReusesOnlyMatchingImmutableInputs() throws Exception {
        var config = new AtomChatConfig();
        config.graphicsQuality = GraphicsQuality.ULTRA;
        config.cardBlurStrength = 1F;
        config.panelOpacity = 1F;
        var field = CardBackdrop.WallpaperCache.class.getDeclaredField("blurred");
        field.setAccessible(true);
        try (var cache = new CardBackdrop.WallpaperCache();
             var source = Surface.makeRasterN32Premul(180,120);
             var target = Surface.makeRasterN32Premul(180,120);
             var ink = new Paint().setColor(0xFFFF7210)) {
            source.getCanvas().clear(0xFF112233);
            source.getCanvas().drawRect(Rect.makeWH(80,120), ink);
            try (var wallpaper = source.makeImageSnapshot()) {
                var canvas = target.getCanvas();
                for (int step=0; step<6; step++) {
                    if (step==2) config.cardBlurStrength = 2F;
                    if (step==3) config.panelOpacity = .65F;
                    if (step==4) canvas.translate(3F, 1F);
                    if (step==5) config.panelBgColor ^= 0x00FFFFFF;
                    Object previous = field.get(cache);
                    canvas.clear(0xFF435867);
                    try (var pass = CardBackdrop.begin(target,canvas,PANEL,null,wallpaper,config,false,null)) {
                        CardBackdrop.draw(canvas,7,8,140,95,12);
                    }
                    byte[] direct = pixels(target);
                    canvas.clear(0xFF435867);
                    try (var pass = CardBackdrop.begin(target,canvas,PANEL,null,wallpaper,config,false,cache)) {
                        CardBackdrop.draw(canvas,7,8,140,95,12);
                    }
                    assertArrayEquals(direct,pixels(target));
                    assertNotNull(field.get(cache));
                    if(step==1) assertSame(previous,field.get(cache));
                    else assertNotSame(previous,field.get(cache));
                }
                CardBackdrop layer;
                try (var pass = CardBackdrop.begin(target, canvas, PANEL, null, wallpaper, config, false, cache)) {
                    layer = pass;
                }
                for (boolean main : new boolean[]{true, false, true, false}) {
                    canvas.clear(0x60435867);
                    try (var pass = CardBackdrop.begin(target, canvas, PANEL, null, wallpaper, config, main, null)) {
                        CardBackdrop.draw(canvas, 7, 8, 140, 95, 12, .63F);
                    }
                    byte[] direct = pixels(target);
                    canvas.clear(0x60435867);
                    try (var pass = CardBackdrop.begin(target, canvas, PANEL, null, wallpaper, config, main, cache)) {
                        if (main) assertNotSame(layer, pass);
                        else assertSame(layer, pass);
                        CardBackdrop.draw(canvas, 7, 8, 140, 95, 12, .63F);
                    }
                    assertArrayEquals(direct, pixels(target));
                }
                cache.close();
                assertNull(field.get(cache));
            }
        }
    }

    @Test void wallpaperOpacityDarkensTheImageRegardlessOfTheHostBackground() {
        try (var source = Surface.makeRasterN32Premul(180, 120);
             var result = Surface.makeRasterN32Premul(180, 120)) {
            source.getCanvas().clear(0xFFC86432);
            try (var wallpaper = source.makeImageSnapshot()) {
                byte[] original = pixels(source);
                result.getCanvas().clear(0xFFFFFFFF);
                CardBackdrop.drawWallpaper(result.getCanvas(), wallpaper, PANEL, 1F);
                assertArrayEquals(original, pixels(result));
                result.getCanvas().clear(0xFFFFFFFF);
                CardBackdrop.drawWallpaper(result.getCanvas(), wallpaper, PANEL, .5F);
                byte[] overWhite = pixels(result);
                result.getCanvas().clear(0xFF000000);
                CardBackdrop.drawWallpaper(result.getCanvas(), wallpaper, PANEL, .5F);
                byte[] overBlack = pixels(result);
                assertArrayEquals(overBlack, overWhite);
                result.getCanvas().clear(0xFF643219);
                assertArrayEquals(pixels(result), overWhite);
            }
        }
    }

    @Test void cardsCannotBringWorldPixelsFromOutsideThePanelIntoItsEdges() {
        var cfg = new AtomChatConfig();
        cfg.panelOutline = false;
        cfg.cardBlurStrength = 3F;
        cfg.panelOpacity = 0F;
        try (var source = Surface.makeRasterN32Premul(180, 120);
             var result = Surface.makeRasterN32Premul(180, 120);
             var black = new Paint().setColor(0xFF000000)) {
            source.getCanvas().clear(0xFFFFFFFF);
            source.getCanvas().drawRect(Rect.makeLTRB(40, 0, 140, 120), black);
            Canvas canvas = result.getCanvas();
            canvas.clear(0xFFFFFFFF);
            try (var input = source.makeImageSnapshot();
                 var frame = CardBackdrop.begin(result, canvas, new UiLayout.Rect(40, 0, 100, 120), input, null, cfg)) {
                CardBackdrop.draw(canvas, 42, 20, 96, 80, 0);
            }
            assertEquals(0, value(pixels(result), 44, 60));
            assertEquals(0, value(pixels(result), 134, 60));
        }
    }

    @Test void reusesEqualOrStrongerPaintedPanelWithoutChangingTheSavedCardStrength() {
        var config = new AtomChatConfig();
        assertEquals(2F, config.effectiveCardBlurStrength());
        config.blurStrength = 2F;
        assertFalse(config.needsSeparateCardBlur(true));
        config.cardBlurStrength = .8F;
        assertFalse(config.needsSeparateCardBlur(true));
        assertTrue(config.needsSeparateCardBlur(false));
        assertEquals(.8F, config.cardBlurStrength);
        config.cardBlurStrength = 3F;
        assertTrue(config.needsSeparateCardBlur(true));
        config.cardBlurStrength = 0F;
        assertFalse(config.needsSeparateCardBlur(false));
    }

    @Test void balancedCardBackdropPreservesTheDevicePixelTransition() {
        int width = 219, height = 141;
        var panel = new UiLayout.Rect(0, 0, width, height);
        var config = new AtomChatConfig();
        config.panelOutline = false;
        config.panelOpacity = 0F;
        try (var source = Surface.makeRasterN32Premul(width, height);
             var target = Surface.makeRasterN32Premul(width, height);
             var white = new Paint().setColor(0xFFFFFFFF)) {
            source.getCanvas().clear(0xFF000000);
            source.getCanvas().drawRect(Rect.makeLTRB(width / 2, 0, width, height), white);
            try (var world = source.makeImageSnapshot()) {
                float previous = 0;
                for (float strength : new float[]{2F, 3F}) {
                    config.cardBlurStrength = strength;
                    float ultra = cardEdgeWidth(target, panel, world, config, GraphicsQuality.ULTRA);
                    float balanced = cardEdgeWidth(target, panel, world, config, GraphicsQuality.BALANCED);
                    System.out.printf(java.util.Locale.ROOT, "CARD_BLUR strength=%.0f%% ultra=%.2fpx balanced=%.2fpx%n",
                            strength * 100F, ultra, balanced);
                    assertTrue(ultra > previous);
                    assertEquals(ultra, balanced, 4F, "10–90% span within one Balanced sample");
                    previous = ultra;
                }
            }
        }
    }

    private static float cardEdgeWidth(Surface target, UiLayout.Rect panel, Image world, AtomChatConfig config,
                                       GraphicsQuality quality) {
        config.graphicsQuality = quality;
        var canvas = target.getCanvas();
        canvas.clear(0);
        try (var frame = CardBackdrop.begin(target, canvas, panel, world, null, config)) {
            assertTrue(CardBackdrop.active());
            CardBackdrop.draw(canvas, 0, 0, panel.w(), panel.h(), 0);
        }
        byte[] rgba = pixels(target);
        int width = target.getWidth();
        int start = (target.getHeight() / 2) * width * 4;
        float first = 0;
        for (int x = 1; x < width; x++) {
            int left = rgba[start + (x - 1) * 4] & 255;
            int right = rgba[start + x * 4] & 255;
            if (left < 26 && right >= 26) first = x - 1F + (26F - left) / (right - left);
            if (left < 230 && right >= 230) return x - 1F + (230F - left) / (right - left) - first;
        }
        throw new AssertionError("Card image has no complete edge");
    }

    @Test void zeroSkipsAndThreeHundredBlursOnlyInsideRoundedCards() {
        var cfg = new AtomChatConfig();
        cfg.cardBlurStrength = 0F;
        cfg.cardTint = 0F;
        cfg.panelOpacity = 0F;
        try (Surface source = Surface.makeRasterN32Premul(180, 120);
             Surface target = Surface.makeRasterN32Premul(180, 120);
             Paint paint = new Paint().setColor(0xFFFFFFFF)) {
            Canvas canvas = target.getCanvas();
            source.getCanvas().clear(0xFF000000);
            source.getCanvas().drawRect(Rect.makeLTRB(90, 0, 180, 120), paint);
            try (Image world = source.makeImageSnapshot()) {
                canvas.drawImage(world, 0, 0);
                byte[] before = pixels(target);
                try (var frame = CardBackdrop.begin(target, canvas, PANEL, world, null, cfg)) {
                    assertFalse(CardBackdrop.active());
                    CardBackdrop.draw(canvas, 60, 30, 60, 60, 12);
                }
                assertArrayEquals(before, pixels(target));

                cfg.cardBlurStrength = 3F;
                try (var frame = CardBackdrop.begin(target, canvas, PANEL, world, null, cfg)) {
                    assertTrue(CardBackdrop.active());
                    CardBackdrop.draw(canvas, 60, 30, 60, 60, 12);
                }
                byte[] result = pixels(target);
                assertEquals(value(before, 60, 30), value(result, 60, 30), "rounded corner");
                assertEquals(value(before, 88, 20), value(result, 88, 20), "outside card");
                assertTrue(value(result, 88, 60) > 40, "softened black side");
                assertTrue(value(result, 92, 60) < 215, "softened white side");
                assertTrue(value(result, 70, 60) > 40, "300% reaches the same physical distance as panel Kawase");
            }
        }
    }

    @Test void movingMaskSamplesTheSameScreenPositionAndKeepsLocalClip() {
        var cfg = new AtomChatConfig();
        cfg.cardBlurStrength = 3F;
        cfg.panelOpacity = 1F;
        try (Surface wallpaper = Surface.makeRasterN32Premul(180, 120);
             Surface target = Surface.makeRasterN32Premul(180, 120);
             Paint paint = new Paint().setColor(0xFFFFFFFF);
             PictureRecorder recorder = new PictureRecorder()) {
            wallpaper.getCanvas().clear(0xFF000000);
            wallpaper.getCanvas().drawRect(Rect.makeLTRB(90, 0, 180, 120), paint);
            try (Image image = wallpaper.makeImageSnapshot()) {
                Canvas canvas = target.getCanvas();
                canvas.clear(0xFF000000);
                try (var frame = CardBackdrop.begin(target, canvas, PANEL, null, image, cfg)) {
                    CardBackdrop.draw(canvas, 90, 30, 60, 50, 8);
                }
                int anchored = value(pixels(target), 120, 50);
                canvas.clear(0xFF000000);
                try (var frame = CardBackdrop.begin(target, canvas, PANEL, null, image, cfg)) {
                    Canvas body = recorder.beginRecording(BOUNDS);
                    body.clipRect(Rect.makeLTRB(0, 30, 180, 80));
                    try (Picture masks = CardBackdrop.recordMasks(BOUNDS,
                            () -> CardBackdrop.draw(body, 30, 20, 60, 60, 8))) {
                        assertNotNull(masks);
                        CardBackdrop.applyMasks(canvas, BOUNDS, layer -> {
                            layer.translate(60, 0);
                            masks.playback(layer);
                        });
                    }
                }
                byte[] result = pixels(target);
                assertTrue(anchored > 128, "the fixed mask samples the light side of the wallpaper");
                assertEquals(anchored, value(result, 120, 50), "a moving mask samples the same screen pixel as the fixed mask");
                assertEquals(0, value(result, 120, 25), "the scroll clip travels with the card");
                assertEquals(0, value(result, 155, 50), "the blur is confined to the mask");
            }
        }
    }

    @Test void gpuBackdropSamplesTheWorldBeforeUi() {
        org.junit.jupiter.api.Assumptions.assumeTrue("1".equals(System.getenv("ATOMCHAT_NAV_BENCH")));
        assertTrue(org.lwjgl.glfw.GLFW.glfwInit());
        org.lwjgl.glfw.GLFW.glfwDefaultWindowHints();
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_VISIBLE, 0);
        org.lwjgl.glfw.GLFW.glfwWindowHint(org.lwjgl.glfw.GLFW.GLFW_STENCIL_BITS, 8);
        long window = org.lwjgl.glfw.GLFW.glfwCreateWindow(180, 120, "AtomChat card backdrop", 0, 0);
        assertNotEquals(0, window);
        try {
            org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(window);
            org.lwjgl.opengl.GL.createCapabilities();
            try (DirectContext context = DirectContext.makeGL();
                 BackendRenderTarget target = BackendRenderTarget.makeGL(180, 120, 0, 8, 0, 32856);
                 Surface surface = Surface.wrapBackendRenderTarget(context, target, SurfaceOrigin.BOTTOM_LEFT,
                         ColorType.RGBA_8888, ColorSpace.getSRGB());
                 Paint white = new Paint().setColor(0xFFFFFFFF)) {
                var config = new AtomChatConfig();
                config.cardBlurStrength = 3;
                config.panelOpacity = 0;
                config.panelOutline = false;
                Canvas canvas = surface.getCanvas();
                org.lwjgl.opengl.GL11C.glClearColor(0F, 0F, 0F, .25F);
                org.lwjgl.opengl.GL11C.glClear(org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT);
                org.lwjgl.opengl.GL11C.glEnable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                org.lwjgl.opengl.GL11C.glScissor(90, 0, 90, 120);
                org.lwjgl.opengl.GL11C.glClearColor(1F, 1F, 1F, .25F);
                org.lwjgl.opengl.GL11C.glClear(org.lwjgl.opengl.GL11C.GL_COLOR_BUFFER_BIT);
                org.lwjgl.opengl.GL11C.glDisable(org.lwjgl.opengl.GL11C.GL_SCISSOR_TEST);
                context.resetAll();
                byte[] before = pixels(surface);
                try (Image world = surface.makeImageSnapshot();
                     CardBackdrop frame = CardBackdrop.begin(surface, canvas, PANEL, world, null, config)) {
                    assertTrue(CardBackdrop.active());
                    canvas.drawRect(Rect.makeLTRB(60, 10, 120, 18), white);
                    CardBackdrop.draw(canvas, 60, 30, 60, 40, 12);
                    CardBackdrop.applyMasks(canvas, BOUNDS, mask -> mask.drawRect(Rect.makeLTRB(60, 70, 120, 106), white));
                }
                try (Image world = surface.makeImageSnapshot();
                     Paint fade = new Paint().setAlphaf(.5F)) {
                    assertTrue(CardBackdrop.preserveFramebufferAlpha(fade));
                    int save = canvas.saveLayer(BOUNDS, fade);
                    try (var offscreen = CardBackdrop.begin(surface, canvas, PANEL, world, null, config, false)) {
                        CardBackdrop.draw(canvas, 50, 112, 80, 8, 0);
                    } finally {
                        canvas.restoreToCount(save);
                    }
                }
                context.flushAndSubmit(surface, true);
                byte[] result = pixels(surface);
                assertTrue(value(result, 88, 50) > 40);
                assertTrue(value(result, 92, 50) < 215);
                assertTrue(value(result, 88, 90) > 40);
                assertTrue(value(result, 92, 90) < 215);
                assertEquals(64, before[(50 * 180 + 88) * 4 + 3] & 255);
                assertTrue(value(result, 88, 115) > 20, "a faded card still visibly blurs");
                for (int y = 24; y < 120; y++)
                    for (int x = 0; x < 180; x++) {
                        int alpha = (y * 180 + x) * 4 + 3;
                        assertEquals(before[alpha], result[alpha], "card painting preserves framebuffer alpha");
                    }
                assertEquals(255, value(result, 72, 14), "ui outside the card is unchanged");
            }
        } finally {
            org.lwjgl.glfw.GLFW.glfwMakeContextCurrent(0);
            org.lwjgl.glfw.GLFW.glfwDestroyWindow(window);
            org.lwjgl.glfw.GLFW.glfwTerminate();
        }
    }

    private static byte[] pixels(Surface surface) {
        try (Bitmap bitmap = new Bitmap()) {
            bitmap.allocN32Pixels(180, 120);
            assertTrue(surface.readPixels(bitmap, 0, 0));
            return bitmap.readPixels();
        }
    }

    private static int value(byte[] pixels, int x, int y) {
        return pixels[(y * 180 + x) * 4] & 255;
    }
}
