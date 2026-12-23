package com.atom.chat.image;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import io.github.humbleui.skija.Bitmap;

import io.github.humbleui.skija.Image;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.resources.Identifier;
import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatConfig;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Path;


/**
 * Samples the 8x8 face (plus semi-transparent hat layer) from a standard or HD
 * player skin and turns it into a small Skia image that the UI can
 * draw as a circular avatar. SkinTextureReader normalizes 64x64, legacy 64x32,
 * and scaled HD textures to the 64x64 grid used below. Results are cached.
 */
public final class AvatarRenderer {
    private AvatarRenderer() {
    }

    private static final int SKIN_SIZE = 64;
    private static final int FACE_SIZE = 8;
    private static final int FACE_U = 8;
    private static final int FACE_V = 8;
    private static final int HAT_U = 40;

    /**
     * Skin caches. Each entry is three 64x64 images (~48 KB together), and the
     * key is a per-server texture id, so an unbounded map grows with every
     * player ever seen in the session. Bounded LRU that closes what it evicts:
     * the tail is the least recently drawn, never a row the current frame is
     * about to paint.
     */
    private static final int MAX_SKINS = 256;
    private static final Map<Identifier, Image> FACE_CACHE = skinCache();
    private static final Map<Identifier, Image> SKIN_FACE_CACHE = skinCache();
    private static final Map<Identifier, Image> HAT_CACHE = skinCache();
    private static final Set<Identifier> FAILED = new HashSet<>();

    private static Map<Identifier, Image> skinCache() {
        return new java.util.LinkedHashMap<>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Identifier, Image> eldest) {
                if (size() <= MAX_SKINS) return false;
                eldest.getValue().close();
                return true;
            }
        };
    }

    /** Drops every sampled skin. They are rebuilt from the live textures on demand. */
    public static void release() {
        for (Image image : FACE_CACHE.values()) image.close();
        for (Image image : SKIN_FACE_CACHE.values()) image.close();
        for (Image image : HAT_CACHE.values()) image.close();
        FACE_CACHE.clear();
        SKIN_FACE_CACHE.clear();
        HAT_CACHE.clear();
        FAILED.clear();
        SkinTextureReader.release();
    }
    private static boolean dumped;

    /** Returns the face image for this skin, or null while/unless sampling works. */
    public static Image face(Identifier skin) {
        if (skin == null) {
            return null;
        }
        Image cached = FACE_CACHE.get(skin);
        if (cached != null) {
            return cached;
        }
        if (FAILED.contains(skin)) {
            return null;
        }
        SampleOutcome sampled = sample(skin);
        if (sampled.state() == SkinTextureReader.State.PENDING) {
            return null;
        }
        if (sampled.state() != SkinTextureReader.State.READY || sampled.image() == null) {
            FAILED.add(skin);
            return null;
        }
        FACE_CACHE.put(skin, sampled.image());
        return sampled.image();
    }

    public static Image skinFace(Identifier skin) {
        face(skin);
        return SKIN_FACE_CACHE.get(skin);
    }

    public static Image hat(Identifier skin) {
        face(skin);
        return HAT_CACHE.get(skin);
    }

    private static Image layerImage(byte[] pixels, int side) {
        Bitmap bitmap = new Bitmap();
        bitmap.allocN32Pixels(side, side, false);
        bitmap.installPixels(io.github.humbleui.skija.ImageInfo.makeN32Premul(side, side),
                pixels, side * 4L);
        return Image.makeFromBitmap(bitmap);
    }

    private record SampleOutcome(SkinTextureReader.State state, Image image) {}

    private static SampleOutcome sample(Identifier skin) {
        try {
            Minecraft client = Minecraft.getInstance();
            if (client == null) return new SampleOutcome(SkinTextureReader.State.PENDING, null);
            var textures = client.getTextureManager();
            AbstractTexture texture = com.atom.lib.client.render.MinecraftRenderBridge.usesVulkan()
                    ? textures.getTexture(skin)
                    : com.atom.chat.render.GlPixelUnpack.preserve(() -> textures.getTexture(skin));
            ByteBuffer buf;
            if (texture.getTexture() instanceof com.mojang.renderpearl.backend.opengl.GlTexture glTexture) {
                int glId = glTexture.glId();
                SkinTextureReader.Result read = SkinTextureReader.readAsync(glId);
                if (read.state() != SkinTextureReader.State.READY) {
                    return new SampleOutcome(read.state(), null);
                }
                buf = read.pixels();
            } else {
                buf = sourcePixels(client, texture);
                if (buf == null) return new SampleOutcome(SkinTextureReader.State.INVALID, null);
            }

            // MC uploads skin images top-down without flipping, so buffer row v IS
            // skin row v - no GL flip here. Face blend (hat over face), then a CPU
            // 8x nearest-neighbour upscale so the avatar stays crisp when drawn large.
            int scale = 8;
            byte[] pixels = new byte[FACE_SIZE * scale * FACE_SIZE * scale * 4];
            byte[] skinPixels = new byte[pixels.length];
            byte[] hatPixels = new byte[pixels.length];
            for (int y = 0; y < FACE_SIZE; y++) {
                int srcRow = (FACE_V + y) * SKIN_SIZE;
                for (int x = 0; x < FACE_SIZE; x++) {
                    int faceIdx = (srcRow + (FACE_U + x)) * 4;
                    int hatIdx = (srcRow + (HAT_U + x)) * 4;
                    int hatA = buf.get(hatIdx + 3) & 0xFF;
                    // N32 is premultiplied BGRA on little-endian; face alpha is opaque.
                    // GL returns true RGBA; Skija N32 upload on this path consumes BGRA
                    // bytes (verified via debug dump: array RGBA rendered blue).
                    byte red = (byte) ((buf.get(hatIdx) & 0xFF) * hatA / 255 + (buf.get(faceIdx) & 0xFF) * (255 - hatA) / 255);
                    byte grn = (byte) ((buf.get(hatIdx + 1) & 0xFF) * hatA / 255 + (buf.get(faceIdx + 1) & 0xFF) * (255 - hatA) / 255);
                    byte blu = (byte) ((buf.get(hatIdx + 2) & 0xFF) * hatA / 255 + (buf.get(faceIdx + 2) & 0xFF) * (255 - hatA) / 255);
                    for (int dy = 0; dy < scale; dy++) {
                        int dstRow = ((y * scale + dy) * FACE_SIZE * scale + x * scale) * 4;
                        for (int dx = 0; dx < scale; dx++) {
                            int dst = dstRow + dx * 4;
                            pixels[dst] = blu;
                            pixels[dst + 1] = grn;
                            pixels[dst + 2] = red;
                            pixels[dst + 3] = (byte) 255;
                            // Independent BGRA layers; the hat must be premultiplied.
                            skinPixels[dst] = buf.get(faceIdx + 2);
                            skinPixels[dst + 1] = buf.get(faceIdx + 1);
                            skinPixels[dst + 2] = buf.get(faceIdx);
                            skinPixels[dst + 3] = (byte) 255;
                            hatPixels[dst] = (byte) ((buf.get(hatIdx + 2) & 0xFF) * hatA / 255);
                            hatPixels[dst + 1] = (byte) ((buf.get(hatIdx + 1) & 0xFF) * hatA / 255);
                            hatPixels[dst + 2] = (byte) ((buf.get(hatIdx) & 0xFF) * hatA / 255);
                            hatPixels[dst + 3] = (byte) hatA;
                        }
                    }
                }
            }

            Bitmap bitmap = new Bitmap();
            bitmap.allocN32Pixels(FACE_SIZE * scale, FACE_SIZE * scale, false);
            bitmap.installPixels(io.github.humbleui.skija.ImageInfo.makeN32Premul(FACE_SIZE * scale, FACE_SIZE * scale),
                    pixels, FACE_SIZE * scale * 4L);
            SKIN_FACE_CACHE.put(skin, layerImage(skinPixels, FACE_SIZE * scale));
            HAT_CACHE.put(skin, layerImage(hatPixels, FACE_SIZE * scale));
            maybeDump(buf, pixels);
            // Keep the bitmap alive: makeFromBitmap may share the pixel ref.
            return new SampleOutcome(SkinTextureReader.State.READY, Image.makeFromBitmap(bitmap));
        } catch (Throwable t) {
            return new SampleOutcome(SkinTextureReader.State.INVALID, null);
        }
    }

    private static ByteBuffer sourcePixels(Minecraft client, AbstractTexture texture) throws java.io.IOException {
        // Minecraft retains downloaded player skins in DynamicTexture and loads
        // default and resource-pack skins through ReloadableTexture.
        if (texture instanceof DynamicTexture dynamic) return normalizeSource(dynamic.getPixels());
        if (texture instanceof ReloadableTexture reloadable) {
            try (var contents = reloadable.loadContents(client.getResourceManager())) {
                return normalizeSource(contents.image());
            }
        }
        return null;
    }

    private static ByteBuffer normalizeSource(NativeImage image) {
        if (image == null || image.format() != NativeImage.Format.RGBA
                || !SkinTextureReader.validSize(image.getWidth(), image.getHeight())) return null;
        return SkinTextureReader.normalize(image.getPixelBytes(), image.getWidth(), image.getHeight());
    }

    /**
     * Hunt instrumentation (config debug=true, once per launch): writes the raw
     * GL read and the blended face as PNGs under {@code <gameDir>/atomchat/cache/debug/}
     * so the color pipeline can be verified against the real skin without
     * guessing byte orders.
     */
    private static void maybeDump(ByteBuffer raw, byte[] facePixels) {
        if (dumped || !AtomChatConfig.get().debug) {
            return;
        }
        dumped = true;
        try {
            Path dir = com.atom.chat.util.CacheDirs.debugDir();
            Files.createDirectories(dir);
            NativeImage rawImg = new NativeImage(SKIN_SIZE, SKIN_SIZE, false);
            for (int y = 0; y < SKIN_SIZE; y++) {
                for (int x = 0; x < SKIN_SIZE; x++) {
                    int i = (y * SKIN_SIZE + x) * 4;
                    int r = raw.get(i) & 0xFF;
                    int g = raw.get(i + 1) & 0xFF;
                    int b = raw.get(i + 2) & 0xFF;
                    int a = raw.get(i + 3) & 0xFF;
                    rawImg.setPixel(x, y, (a << 24) | (r << 16) | (g << 8) | b);
                }
            }
            rawImg.writeToFile(dir.resolve("atomchat-debug-skin-gl.png"));
            NativeImage faceImg = new NativeImage(FACE_SIZE * 8, FACE_SIZE * 8, false);
            for (int y = 0; y < FACE_SIZE * 8; y++) {
                for (int x = 0; x < FACE_SIZE * 8; x++) {
                    int i = (y * FACE_SIZE * 8 + x) * 4;
                    int b = facePixels[i] & 0xFF;
                    int g = facePixels[i + 1] & 0xFF;
                    int r = facePixels[i + 2] & 0xFF;
                    faceImg.setPixel(x, y, (255 << 24) | (r << 16) | (g << 8) | b);
                }
            }
            faceImg.writeToFile(dir.resolve("atomchat-debug-face.png"));
            AtomChat.LOGGER.info(com.atom.chat.diagnostics.AtomChatLog.message("avatar", "Avatar debug dumps written to {}"), dir);
        } catch (Throwable t) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("avatar", "Avatar debug dump failed"), t);
        }
    }
}
