package com.atom.chat.ui;

import com.atom.chat.font.FontManager;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.OutlineIconBounds;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.render.SoftShadow;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.PathFillMode;
import io.github.humbleui.skija.ClipMode;
import io.github.humbleui.skija.ImageFilter;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.skija.Font;
import io.github.humbleui.types.Rect;

/** The HUD hint and the panel use opposite ends of the same open progress. */
public final class ChatShortcutHint {
    private static final String SHELL=
            "M6 3H18C20.21 3 22 4.79 22 7V15C22 17.21 20.21 19 18 19H10L5 23V19"
                    +"C3.34 19 2 17.66 2 16V7C2 4.79 3.79 3 6 3Z";
    private static final Path SILHOUETTE=Path.makeFromSVGString(SHELL);
    private static final Path ICON=Path.makeFromSVGString(SHELL
                    +"M9.25 11A1.25 1.25 0 1 0 6.75 11A1.25 1.25 0 1 0 9.25 11Z"
                    +"M13.25 11A1.25 1.25 0 1 0 10.75 11A1.25 1.25 0 1 0 13.25 11Z"
                    +"M17.25 11A1.25 1.25 0 1 0 14.75 11A1.25 1.25 0 1 0 17.25 11Z")
            .setFillMode(PathFillMode.EVEN_ODD);
    private static final float ICON_FIT=LayoutTokens.HUD_ICON_GUI/OutlineIconBounds.of(ICON).getWidth();
    private static final ImageFilter ICON_SHADOW=ImageFilter.makeDropShadowOnly(0,
            LayoutTokens.HUD_SHADOW_DROP_GUI/ICON_FIT,LayoutTokens.HUD_SHADOW_BLUR_GUI/ICON_FIT,
            LayoutTokens.HUD_SHADOW_BLUR_GUI/ICON_FIT,LayoutTokens.HUD_SHADOW_COLOR);
    private static final ImageFilter TEXT_SHADOW=ImageFilter.makeDropShadowOnly(0,
            LayoutTokens.HUD_SHADOW_DROP_GUI,LayoutTokens.HUD_SHADOW_BLUR_GUI,
            LayoutTokens.HUD_SHADOW_BLUR_GUI,LayoutTokens.HUD_SHADOW_COLOR);
    private static Sprite sprite;
    private ChatShortcutHint() { }

    private record Sprite(Font font, String key, float density, boolean shadow, boolean mirrored, Image image) { }
    public record Frame(float alpha, float offsetX) { }
    public record Raster(Image image, Rect bounds, float alpha) { }

    public static Frame frame(float visibility) {
        float alpha = Math.max(0F, Math.min(1F, visibility));
        return new Frame(alpha, -LayoutTokens.HUD_SLIDE_GUI * (1F - alpha));
    }

    public static void renderGuiScaled(Canvas canvas,float width,float height,float canvasDensity,
                                       float guiScale,String key,float visibility) {
        float ratio=guiScale/canvasDensity;
        renderOnHud(canvas, height / ratio, ratio, guiScale, HudTransform.IDENTITY, key, visibility);
    }

    public static void renderOnHud(Canvas canvas, float guiHeight, float canvasUnitsPerGui, float guiScale,
                                   HudTransform transform, String key, float visibility) {
        renderOnHud(canvas, guiHeight, canvasUnitsPerGui, guiScale, transform, key, visibility, null);
    }

    public static void renderOnHud(Canvas canvas, float guiHeight, float canvasUnitsPerGui, float guiScale,
                                   HudTransform transform, String key, float visibility, ChatHudPlacement placement) {
        if (transform == null || visibility <= 0F) return;
        int save=canvas.save();
        try {
            canvas.scale(canvasUnitsPerGui, canvasUnitsPerGui);
            if (placement == null) transform.apply(canvas, 1F);
            paintSprite(canvas, guiHeight, guiScale, key, visibility, placement);
        } finally { canvas.restoreToCount(save); }
    }

    public static void render(Canvas canvas, float width, float height, String key, float visibility) {
        paintSprite(canvas, height, 1F, key, visibility, null);
    }

    private static void paintSprite(Canvas canvas, float height, float density, String key, float visibility,
                                    ChatHudPlacement placement) {
        Raster raster = raster(height, density, key, visibility, placement);
        if (raster == null) return;
        paintRaster(canvas, raster);
    }

    /** Paint the reserved immutable sprite in the same HUD coordinate system. */
    public static void renderRasterOnHud(Canvas canvas, float canvasUnitsPerGui, HudTransform transform,
                                         boolean positioned, Raster raster) {
        int save = canvas.save();
        try {
            canvas.scale(canvasUnitsPerGui, canvasUnitsPerGui);
            if (!positioned) transform.apply(canvas, 1F);
            paintRaster(canvas, raster);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private static void paintRaster(Canvas canvas, Raster raster) {
        Image image = raster.image();
        Rect src = Rect.makeWH(image.getWidth(), image.getHeight());
        try (Paint alpha = raster.alpha() < 1F ? new Paint().setAlphaf(raster.alpha()) : null) {
            canvas.drawImageRect(image, src, raster.bounds(), SamplingMode.LINEAR, alpha, false);
        }
    }

    public static Raster raster(float height, float density, String key, float visibility,
                                ChatHudPlacement placement) {
        key = keyLabel(key);
        Frame frame = frame(visibility);
        if (frame.alpha() <= 0F) return null;
        float margin = LayoutTokens.HUD_MARGIN_GUI, size = LayoutTokens.HUD_ICON_GUI;
        var font = FontManager.font(LayoutTokens.HUD_FONT_GUI);
        boolean shadow = SoftShadow.enabled();
        float scale = placement == null ? 1F : placement.scale();
        density *= scale;
        boolean mirrored = placement != null && placement.mirrored();
        if (sprite == null || sprite.font() != font || sprite.density() != density
                || sprite.shadow() != shadow || sprite.mirrored() != mirrored || !sprite.key().equals(key)) {
            release();
            sprite = bake(font, key, density, shadow, mirrored);
        }
        Image image = sprite.image();
        float pad = LayoutTokens.HUD_SHADOW_PAD_GUI * scale;
        float width = image.getWidth() / density * scale;
        float edge = placement == null ? margin : placement.outerEdge();
        float x = mirrored ? edge - width + pad - frame.offsetX() * scale : edge + frame.offsetX() * scale - pad;
        float bottom = placement == null ? height - margin : placement.bounds().bottom();
        Rect dst = Rect.makeXYWH(x, bottom - size * scale - pad, width, image.getHeight() / density * scale);
        return new Raster(image, dst, frame.alpha());
    }

    public static String keyLabel(String key) {
        return key == null || key.isBlank() || key.equalsIgnoreCase("未指定")
                || key.equalsIgnoreCase("Unbound") ? "" : key;
    }

    private static Sprite bake(Font font, String key, float density, boolean softShadow, boolean mirrored) {
        float size = LayoutTokens.HUD_ICON_GUI;
        float pad = LayoutTokens.HUD_SHADOW_PAD_GUI;
        float keyWidth = key.isEmpty() ? 0 : SkiaFontRenderer.getStringWidth(font, key);
        float x = mirrored && !key.isEmpty() ? pad + keyWidth + LayoutTokens.HUD_GAP_GUI : pad;
        float cy = pad + size / 2F;
        float textX = mirrored ? pad : x + size + (key.isEmpty() ? 0 : LayoutTokens.HUD_GAP_GUI);
        int width = (int) Math.ceil((2F * pad + size + (key.isEmpty() ? 0 : LayoutTokens.HUD_GAP_GUI + keyWidth)) * density);
        int height = (int) Math.ceil((size + 2F * pad) * density);
        try (Surface surface = Surface.makeRasterN32Premul(width, height)) {
            var canvas = surface.getCanvas();
            canvas.clear(0);
            canvas.scale(density, density);
            Rect bounds=OutlineIconBounds.of(ICON);
            float scale=size/Math.max(bounds.getWidth(),bounds.getHeight());
            int iconSave=canvas.save();
            try(var ink=new Paint().setColor(0xFFFFFFFF).setAntiAlias(CornerGeometry.ANTIALIAS)) {
                float scaleX = mirrored ? -scale : scale;
                canvas.translate(x+size/2F-(bounds.getLeft()+bounds.getRight())/2F*scaleX,
                        cy-(bounds.getTop()+bounds.getBottom())/2F*scale);
                canvas.scale(scaleX,scale);
                if (softShadow) {
                    int shadowSave=canvas.save();
                    try(var shadow=new Paint().setColor(0xFF000000).setAntiAlias(true).setImageFilter(ICON_SHADOW)) {
                        // Keep the complete bubble interior, including the three holes, free of its own shadow.
                        canvas.clipPath(SILHOUETTE,ClipMode.DIFFERENCE,true);
                        canvas.drawPath(SILHOUETTE,shadow);
                    } finally { canvas.restoreToCount(shadowSave); }
                }
                canvas.drawPath(ICON,ink);
            } finally { canvas.restoreToCount(iconSave); }
            if (!key.isEmpty()) SkiaFontRenderer.drawTextWithShadow(canvas, font, key, textX,
                    SkiaFontRenderer.centerBaselineY(font, cy), 0xFFFFFFFF,TEXT_SHADOW);
            return new Sprite(font, key, density, softShadow, mirrored, surface.makeImageSnapshot());
        }
    }

    public static void release() {
        if (sprite != null) sprite.image().close();
        sprite = null;
    }
}
