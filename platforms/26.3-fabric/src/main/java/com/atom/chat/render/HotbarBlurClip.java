package com.atom.chat.render;

import static org.lwjgl.opengl.GL33C.*;

import com.atom.chat.ui.PanelCloseOverlay;
import com.atom.lib.client.render.VulkanTextureSnapshots;
import com.mojang.renderpearl.backend.opengl.GlSampler;
import com.mojang.renderpearl.backend.opengl.GlTextureView;
import java.util.ArrayList;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Matrix33;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.types.Rect;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.joml.Matrix3x2f;

/** Reproduces the depth coverage of the vanilla 1.21.1 hotbar during exit blur. */
public final class HotbarBlurClip {
    private static final int MAX_SPRITES = 8;
    private static final ArrayList<BlitRenderState> sprites = new ArrayList<>();
    private static boolean capturing;

    private HotbarBlurClip() {}

    static void beginFrame() { sprites.clear(); }

    public static void capture(Runnable drawHotbar) {
        if (Minecraft.getInstance().gui.screen() != null || PanelCloseOverlay.INSTANCE.bounds() == null) {
            drawHotbar.run();
            return;
        }
        capturing = true;
        try {
            drawHotbar.run();
        } finally {
            capturing = false;
        }
    }

    public static void record(GuiElementRenderState element) {
        if (capturing && element instanceof BlitRenderState blit && (blit.color() >>> 24) != 0) {
            sprites.add(blit);
        }
    }

    static boolean hasSprites() { return !sprites.isEmpty(); }

    static Image captureVulkanAtlas() {
        if (sprites.isEmpty()) return null;
        var view = sprites.getFirst().textureSetup().texure0();
        return view == null ? null : VulkanTextureSnapshots.spriteAtlas(view.texture());
    }

    static void renderVulkanMask(Canvas canvas, Image atlas, int scale) {
        var view = sprites.getFirst().textureSetup().texure0();
        int count = 0;
        for (var sprite : sprites) {
            if (count == MAX_SPRITES) break;
            if (sprite.textureSetup().texure0() != view || sprite.x0() == sprite.x1() || sprite.y0() == sprite.y1()
                    || sprite.pose().determinant() == 0F) continue;
            count++;
            int save = canvas.getSaveCount();
            canvas.save();
            try {
                canvas.scale(scale, scale);
                var clip = sprite.scissorArea();
                if (clip != null) canvas.clipRect(Rect.makeLTRB(clip.left(), clip.top(), clip.right(), clip.bottom()));
                var pose = sprite.pose();
                canvas.concat(new Matrix33(pose.m00(), pose.m10(), pose.m20(),
                        pose.m01(), pose.m11(), pose.m21(), 0, 0, 1));
                var src = Rect.makeLTRB(sprite.u0() * atlas.getWidth(), sprite.v0() * atlas.getHeight(),
                        sprite.u1() * atlas.getWidth(), sprite.v1() * atlas.getHeight());
                var dst = Rect.makeLTRB(sprite.x0(), sprite.y0(), sprite.x1(), sprite.y1());
                var sampler = sprite.textureSetup().sampler0();
                var sampling = sampler != null && sampler.getMagFilter() == FilterMode.LINEAR
                        ? SamplingMode.LINEAR : SamplingMode.DEFAULT;
                canvas.drawImageRect(atlas, src, dst, sampling, null, true);
            } finally {
                canvas.restoreToCount(save);
            }
        }
    }

    static void apply(GuiBlurProgram shader, boolean closing, int scale, int width, int height) {
        if (!closing || sprites.isEmpty()) {
            shader.setInt("u_HotbarClipCount", 0);
            return;
        }
        var textures = sprites.getFirst().textureSetup();
        var view = textures.texure0();
        if (!(view instanceof GlTextureView atlas) || !(textures.sampler0() instanceof GlSampler sampler)) {
            shader.setInt("u_HotbarClipCount", 0);
            return;
        }
        glActiveTexture(GL_TEXTURE1);
        glBindTexture(GL_TEXTURE_2D, atlas.texture().glId());
        glBindSampler(1, sampler.getId());
        glActiveTexture(GL_TEXTURE0);
        shader.setInt("u_HotbarAtlas", 1);
        shader.set("u_HotbarGui", (float) scale, (float) height);
        int count = 0;
        for (var sprite : sprites) {
            if (count == MAX_SPRITES) break;
            if (sprite.textureSetup().texure0() != view || sprite.x0() == sprite.x1() || sprite.y0() == sprite.y1()
                    || sprite.pose().determinant() == 0F) continue;
            var inverse = new Matrix3x2f(sprite.pose()).invert();
            float w = sprite.x1() - sprite.x0(), h = sprite.y1() - sprite.y0();
            String index = "[" + count++ + "]";
            shader.set("u_HotbarX" + index, inverse.m00() / w, inverse.m10() / w, (inverse.m20() - sprite.x0()) / w);
            shader.set("u_HotbarY" + index, inverse.m01() / h, inverse.m11() / h, (inverse.m21() - sprite.y0()) / h);
            shader.set("u_HotbarUv" + index, sprite.u0(), sprite.v0(), sprite.u1(), sprite.v1());
            var clip = sprite.scissorArea();
            if (clip == null) shader.set("u_HotbarScissor" + index, 0F, 0F, (float) width / scale, (float) height / scale);
            else shader.set("u_HotbarScissor" + index, clip.left(), clip.top(), clip.right(), clip.bottom());
        }
        shader.setInt("u_HotbarClipCount", count);
    }
}
