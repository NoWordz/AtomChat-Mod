package com.atom.chat.render;

import com.atom.lib.client.render.MinecraftRenderBridge;
import io.github.humbleui.skija.Bitmap;
import io.github.humbleui.skija.BlendMode;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.DirectContext;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.types.Rect;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/** Compares the real five-pass Vulkan blur with fresh and reused targets. */
public final class VulkanScratchPixels {
    private VulkanScratchPixels() {}

    public static void verify() {
        if (!MinecraftRenderBridge.usesVulkan()) throw new IllegalStateException("Vulkan pixel probe requires Vulkan");
        MinecraftRenderBridge.get().withContext(context -> {
            try (var reused = new VulkanBlurScratch()) {
                for (int[] size : new int[][] {{96, 64}, {179, 101}, {96, 64}}) {
                    compare(context, reused, size[0], size[1]);
                }
            }
            return null;
        });
        System.out.println("ATOMCHAT_R3_SCRATCH_RGBA_MATCH");
    }

    private static void compare(DirectContext context, VulkanBlurScratch reused, int width, int height) {
        try (var fresh = new VulkanBlurScratch();
             var expectedFormer = render(context, fresh, width, height, 15);
             var former = render(context, reused, width, height, 15);
             var nextFresh = new VulkanBlurScratch();
             var expected = render(context, nextFresh, width, height, 8);
             var actual = render(context, reused, width, height, 8)) {
            byte[] a = read(context, expected, width, height);
            byte[] b = read(context, actual, width, height);
            if (!Arrays.equals(read(context, former, width, height), read(context, expectedFormer, width, height))) {
                throw new IllegalStateException("A reused target changed pixels of a retained older image");
            }
            save(width, height, a, b);
            if (!Arrays.equals(a, b)) throw new IllegalStateException("Vulkan scratch pixel drift at " + width + "x" + height);
        }
    }

    private static Image render(DirectContext context, VulkanBlurScratch scratch, int width, int height, int seed) {
        var previousInput = scratch.input();
        var previousTemporary = scratch.temporary();
        boolean sameGrid = previousInput != null && previousInput.getWidth() == width && previousInput.getHeight() == height;
        scratch.prepare(context, width, height);
        if (sameGrid && (scratch.input() != previousInput || scratch.temporary() != previousTemporary)) {
            throw new IllegalStateException("Reallocated a matching Vulkan blur grid");
        }
        byte[] rgba = new byte[width * 2 * height * 2 * 4];
        for (int i = 0; i < rgba.length; i += 4) {
            rgba[i] = (byte) (i * seed + i / 29);
            rgba[i + 1] = (byte) (i / seed);
            rgba[i + 2] = (byte) (i / 4 + i / 13);
            rgba[i + 3] = (byte) 255;
        }
        var info = new ImageInfo(width * 2, height * 2, ColorType.RGBA_8888, ColorAlphaType.OPAQUE);
        var worldBounds = Rect.makeWH(width * 2, height * 2);
        try (var source = Image.makeRasterFromBytes(info, rgba, width * 8L);
             var paint = new Paint().setBlendMode(BlendMode.SRC)) {
            scratch.input().getCanvas().drawImageRect(source, worldBounds, Rect.makeWH(width, height),
                    SamplingMode.LINEAR, paint, true);
            return KawaseBlur.blur(scratch.input(), scratch.temporary(), worldBounds, 2.75F);
        }
    }

    private static byte[] read(DirectContext context, Image image, int width, int height) {
        try (var bitmap = new Bitmap()) {
            var info = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE);
            if (!bitmap.allocPixels(info) || !image.readPixels(context, bitmap, 0, 0, false)) {
                throw new IllegalStateException("Cannot read native RGBA from the Vulkan blur");
            }
            return bitmap.readPixels(info, width * 4L, 0, 0);
        }
    }

    private static void save(int width, int height, byte[] before, byte[] after) {
        try {
            var dir = Files.createDirectories(Path.of("scratch-rgba"));
            String size = width + "x" + height;
            Files.write(dir.resolve(size + "-fresh.rgba"), before);
            Files.write(dir.resolve(size + "-reused.rgba"), after);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
