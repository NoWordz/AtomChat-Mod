package com.atom.chat.render;

import com.mojang.blaze3d.font.GlyphBitmap;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.UnbakedGlyph;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;

/** Captures the native raster recipe without retaining the game's mutable atlas. */
public final class NativeGlyphSource {
    private NativeGlyphSource() {}

    public static NativeGlyphRaster capture(UnbakedGlyph glyph) {
        NativeGlyphRaster[] result = new NativeGlyphRaster[1];
        glyph.bake(new UnbakedGlyph.Stitcher() {
            @Override public BakedGlyph stitch(GlyphInfo info, GlyphBitmap bitmap) {
                result[0] = new NativeGlyphRaster(new NativeGlyphRaster.Source() {
                    public int width() { return bitmap.getPixelWidth(); }
                    public int height() { return bitmap.getPixelHeight(); }
                    public boolean colored() { return bitmap.isColored(); }
                    public float left() { return bitmap.getLeft(); }
                    public float right() { return bitmap.getRight(); }
                    public float top() { return bitmap.getTop(); }
                    public float bottom() { return bitmap.getBottom(); }
                    public void upload(GpuTexture texture) { bitmap.upload(0, 0, texture); }
                });
                return null;
            }

            @Override public BakedGlyph getMissing() { return null; }
        });
        return result[0];
    }
}
