package com.atom.chat.render;
public final class NativeGlyphUpload {
    private NativeGlyphUpload() {}
    public static void bind(int id) { com.mojang.renderpearl.backend.opengl.GlStateManager._bindTexture(id); }
}
