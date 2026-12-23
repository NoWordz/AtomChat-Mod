package com.atom.chat.render;

import java.util.function.Supplier;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11C;

/** A cold skin or external glyph lookup can upload a texture before Skija flushes its atlas. */
public final class GlPixelUnpack {
    private GlPixelUnpack() {}

    public static <T> T glyph(Supplier<T> lookup) {
        // Text measurement also runs on threads without a current OpenGL context.
        try {
            GL.getCapabilities();
        } catch (IllegalStateException noContext) {
            return lookup.get();
        }
        return preserve(lookup);
    }

    public static <T> T preserve(Supplier<T> lookup) {
        int rowLength = GL11C.glGetInteger(GL11C.GL_UNPACK_ROW_LENGTH);
        int alignment = GL11C.glGetInteger(GL11C.GL_UNPACK_ALIGNMENT);
        int skipPixels = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_PIXELS);
        int skipRows = GL11C.glGetInteger(GL11C.GL_UNPACK_SKIP_ROWS);
        try {
            return lookup.get();
        } finally {
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ROW_LENGTH, rowLength);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_ALIGNMENT, alignment);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_PIXELS, skipPixels);
            GL11C.glPixelStorei(GL11C.GL_UNPACK_SKIP_ROWS, skipRows);
        }
    }
}
