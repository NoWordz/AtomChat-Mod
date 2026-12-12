package com.atom.chat.render;

import com.atom.chat.config.AtomChatConfig;
import io.github.humbleui.skija.BlendMode;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.Data;
import io.github.humbleui.skija.FilterTileMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Matrix33;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.RuntimeEffect;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.SurfaceOrigin;
import io.github.humbleui.types.Rect;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** The panel's five Kawase passes and physical-pixel rounded coverage on Vulkan. */
final class VulkanPanelBlur {
    private static final String MASK = """
            uniform shader blurred;
            uniform shader hotbar;
            uniform float4 rect;
            uniform float radius;
            uniform float opacity;

            float tangentArea(float field, float2 gradient) {
                float large = max(gradient.x, gradient.y);
                float small = min(gradient.x, gradient.y);
                float tail = max(0.0, 0.5 * (large + small) - abs(field));
                float amount = tail < small
                    ? tail * tail / (2.0 * large * small)
                    : (tail - 0.5 * small) / max(large, 0.000001);
                return field > 0.0 ? amount : 1.0 - amount;
            }

            half4 main(float2 position) {
                float2 p = position - rect.xy;
                float r = abs(radius);
                float2 q = abs(p) - rect.zw + r;
                float coverage;
                if (r == 0.0 || (radius < 0.0 && min(q.x, q.y) <= 0.0)) {
                    float2 side = clamp(0.5 - (q - r), 0.0, 1.0);
                    coverage = side.x * side.y;
                } else if (radius < 0.0) {
                    const float cut = 0.224;
                    const float diagonal = 1.0 - cut;
                    const float first = 1.0 - 0.727;
                    const float second = 1.0 - 2.0 * cut;
                    const float a = 3.0 * first;
                    const float b = 3.0 * (second - 2.0 * first);
                    const float c = diagonal - a - b;
                    float2 u = q / r;
                    float lesser = min(u.x, u.y);
                    float along = min(lesser, diagonal);
                    float t = along / diagonal;
                    for (int i = 0; i < 3; ++i) {
                        float value = t * (a + t * (b + t * c));
                        t -= (value - along) / (a + t * (2.0 * b + t * 3.0 * c));
                    }
                    float slope = 3.0 * cut * t * t / (a + t * (2.0 * b + t * 3.0 * c));
                    float field = max(u.x, u.y) - (1.0 - cut * t * t * t) + (lesser - along) * slope;
                    float2 gradient = u.x < u.y ? float2(slope, 1.0) : float2(1.0, slope);
                    coverage = tangentArea(field, gradient / r);
                } else {
                    float2 edge = max(q, 0.0);
                    float lengthEdge = length(edge);
                    float dist = lengthEdge + min(max(q.x, q.y), 0.0) - r;
                    float2 gradient = lengthEdge > 0.0 ? edge / lengthEdge
                        : (q.x > q.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
                    coverage = tangentArea(dist, gradient);
                }
                float alpha = opacity * coverage;
                if (alpha < 0.002 || hotbar.eval(position).a > 0.0) return half4(0.0);
                return half4(blurred.eval(position).rgb * alpha, alpha);
            }
            """;
    private static final VulkanBlurScratch SCRATCH = new VulkanBlurScratch();
    private static final boolean REUSE_SCRATCH = !Boolean.getBoolean("atomchat.replay.legacyVulkanBlur");
    private static RuntimeEffect mask;
    private static Shader transparentHotbarMask;

    private VulkanPanelBlur() {}

    static void close() {
        var previous = transparentHotbarMask;
        transparentHotbarMask = null;
        try (previous) {
            SCRATCH.close();
        }
    }

    private static Shader transparentHotbarMask() {
        if (transparentHotbarMask == null) transparentHotbarMask = Shader.makeColor(0);
        return transparentHotbarMask;
    }

    static boolean render(Matrix4f pose, float x, float y, float width, float height, float radius, float alpha,
                          float strength, List<BlurMask> masks, boolean closing, boolean resizing) {
        var client = Minecraft.getInstance();
        var target = client.gameRenderer.mainRenderTarget();
        int scale = client.getWindow().getGuiScale();
        // Use the same device rectangle, quality divisor, and spacing as the OpenGL pass.
        int left = Math.round(x * scale), top = Math.round(y * scale);
        int deviceWidth = Math.round(width * scale);
        int fullHeight = Math.round(height * scale);
        int deviceHeight = Math.min(fullHeight, target.height - top);
        if (deviceWidth <= 0 || deviceHeight <= 0) return false;
        var bounds = Rect.makeXYWH(left, top, deviceWidth, deviceHeight);
        int divisor = deviceHeight < fullHeight ? 1 : KawaseBlur.panelSampleDivisor(strength, AtomChatConfig.activeGraphicsQuality());
        int sampleWidth = KawaseBlur.sampleSize(deviceWidth, divisor);
        int sampleHeight = KawaseBlur.sampleSize(deviceHeight, divisor);
        boolean ordinaryPanel = !closing && masks == null && !AtomChatConfig.get().needsSeparateCardBlur(true);
        java.util.function.BiFunction<Image, Image, com.atom.lib.client.render.BorrowedFramePainter> paintBlur =
                (world, atlas) -> (canvas, frame) -> {
            // Several drag frames can round to the same sample grid. prepare()
            // checks the actual grid and context, even while the pointer is down.
            boolean reuse = REUSE_SCRATCH && left >= 0 && top >= 0
                    && left + deviceWidth <= target.width && top + deviceHeight <= target.height;
            // A source rectangle that extends beyond the world image can
            // leave part of the first target unwritten.
            if (resizing && !reuse) SCRATCH.close();
            try (var fresh = reuse ? null : new VulkanBlurScratch()) {
                var scratch = reuse ? SCRATCH : fresh;
                scratch.prepare(frame.context(), sampleWidth, sampleHeight);
                try (var paint = new Paint().setBlendMode(BlendMode.SRC);
                     var hotbar = atlas == null ? null : createHotbarMask(frame.context(), target.width, target.height, atlas, scale);
                     var hotbarShader = hotbar == null ? null : hotbar.makeShader()) {
                    var protection = hotbar == null ? transparentHotbarMask() : hotbarShader;
                    var input = scratch.input();
                    var sampleBounds = Rect.makeWH(sampleWidth, sampleHeight);
                    input.getCanvas().drawImageRect(world, bounds, sampleBounds, SamplingMode.LINEAR, paint, true);
                    try (var blurred = KawaseBlur.blur(input, scratch.temporary(), bounds, strength)) {
                        if (masks == null) {
                            draw(canvas, blurred, protection, null, (float) deviceHeight / fullHeight,
                                    pose, x, y, width, height, radius, alpha, scale);
                        } else {
                            for (var region : masks) {
                                var rect = region.rect();
                                draw(canvas, blurred, protection, bounds, 1F, pose, rect.x(), rect.y(), rect.w(), rect.h(),
                                        region.radius(), region.alpha(), scale);
                            }
                        }
                    }
                }
            }
        };
        if (ordinaryPanel && FrameTail.drawBorrowedVulkanBackdrop(bounds, world -> paintBlur.apply(world, null))) {
            return true;
        }
        try (var world = FrameTail.captureVulkanBlurSource(ordinaryPanel);
             var atlas = closing ? HotbarBlurClip.captureVulkanAtlas() : null) {
            return FrameTail.drawVulkanBackdrop(paintBlur.apply(world, atlas));
        }
    }

    private static Image createHotbarMask(io.github.humbleui.skija.DirectContext context, int width, int height,
                                          Image atlas, int scale) {
        var info = new ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL);
        try (var surface = Surface.makeRenderTarget(context, false, info, 1, SurfaceOrigin.TOP_LEFT, null)) {
            var canvas = surface.getCanvas();
            canvas.clear(0);
            HotbarBlurClip.renderVulkanMask(canvas, atlas, scale);
            return surface.makeImageSnapshot();
        }
    }

    private static void draw(io.github.humbleui.skija.Canvas canvas, Image image, Shader hotbar, Rect capture,
                             float cropHeightRatio,
                             Matrix4f pose, float x, float y, float w, float h,
                             float radius, float alpha, int scale) {
        if (mask == null) mask = RuntimeEffect.makeForShader(MASK);
        var center = pose.transform(new Vector4f(x + w * 0.5f, y + h * 0.5f, 0, 1));
        float factor = Math.abs(pose.m00()) * scale;
        float halfWidth = w * 0.5f * factor;
        float halfHeight = h * 0.5f * factor;
        float cx = center.x * scale, cy = center.y * scale;
        float physicalRadius = Math.copySign(Math.min(Math.abs(radius), Math.min(w, h) * 0.5f), radius) * factor;
        // A single panel stretches the integer capture across its original quad.
        // An individual banner mask samples the shared, framebuffer-aligned capture.
        Rect sampling = capture == null
                ? Rect.makeXYWH(cx - halfWidth, cy - halfHeight, halfWidth * 2F, halfHeight * 2F * cropHeightRatio)
                : capture;
        var matrix = new Matrix33(sampling.getWidth() / image.getWidth(), 0, sampling.getLeft(),
                0, sampling.getHeight() / image.getHeight(), sampling.getTop(), 0, 0, 1);
        var uniform = ByteBuffer.allocate(6 * Float.BYTES).order(ByteOrder.nativeOrder());
        uniform.putFloat(cx).putFloat(cy).putFloat(halfWidth).putFloat(halfHeight).putFloat(physicalRadius)
                .putFloat((int) (255f * alpha) / 255f);
        try (var child = image.makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR, matrix);
             var data = Data.makeFromBytes(uniform.array());
             var shader = mask.makeShader(data, new Shader[]{child, hotbar});
             var paint = new Paint().setShader(shader)) {
            canvas.drawRect(Rect.makeLTRB(cx - halfWidth - 1f, cy - halfHeight - 1f,
                    cx + halfWidth + 1f, cy + halfHeight + 1f), paint);
        }
    }
}
