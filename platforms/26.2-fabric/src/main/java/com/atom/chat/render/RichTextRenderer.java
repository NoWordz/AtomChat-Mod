package com.atom.chat.render;

import com.atom.chat.text.RichText;
import com.atom.chat.text.RichTextLayout;
import com.atom.chat.text.RichTextLayout.Part;
import com.atom.chat.text.RichTextLayout.RichLine;
import com.atom.chat.text.TextMeasurer;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.FontMetrics;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.types.Rect;
import java.util.List;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;

/**
 * Skia-dependent helper that lays out and draws {@link RichText} runs.
 *
 * <p>Wrapping is delegated to {@link RichTextLayout} with
 * {@link SkiaFontRenderer#getStringWidth} as the text measurer so layout,
 * drawing and width queries all agree with the existing Skia font renderer.
 */
public final class RichTextRenderer {
    private static final Paint DECORATION = new Paint().setAntiAlias(true).setStroke(true);
    private static final java.util.Map<Font, TextMeasurer> MEASURERS =
            new java.util.IdentityHashMap<>();

    private RichTextRenderer() {
    }

    /** Layout, truncation and hit testing share the exact font selected for each run. */
    public static TextMeasurer measurer(Font font) {
        TextMeasurer result = MEASURERS.get(font);
        if (result != null) return result;
        if (MEASURERS.size() >= 128) MEASURERS.remove(MEASURERS.keySet().iterator().next());
        result = new TextMeasurer() {
            public float measure(String text) { return NativeFontRenderer.width(font,text,Style.EMPTY); }
            public boolean collapsibleSpace(RichText.RichRun source) { return !NativeFontRenderer.hasNative(source.style(),32); }
            public float measure(String text, RichText.RichRun source) {
                return NativeFontRenderer.width(font, text, source.style());
            }
        };
        MEASURERS.put(font, result);
        return result;
    }

    static Font runFont(Font font, Style style) {
        if (RichText.isMarkdownMonospace(style)) {
            return com.atom.chat.font.FontManager.monospaceFont(font.getSize(), style.isBold());
        }
        return style.isBold() ? com.atom.chat.font.FontManager.boldFont(font.getSize()) : font;
    }

    private static void drawGlyphs(Canvas canvas, Font font, String text, float x, float baseline, int color, Style style, long phase) {
        NativeFontRenderer.draw(canvas, font, text, x, baseline, color, style, phase);
    }

    public static boolean hasObfuscated(List<RichLine> lines) {
        for (var line : lines) for (var part : line.parts()) {
            if (!part.isItem() && part.source().style().isObfuscated()) return true;
        }
        return false;
    }

    /**
     * Wraps rich text to the given width using the supplied Skia font.
     */
    public static List<RichLine> wrapFor(RichText text, Font font, float maxWidth) {
        TextMeasurer measurer = measurer(font);
        return RichTextLayout.wrapWithItems(text, measurer, maxWidth,
                font.getSize() + com.atom.lib.design.atomchat.UiTokens.INLINE_ITEM_GAP);
    }

    /**
     * Returns the on-screen width of one already-wrapped rich line.
     */
    public static float width(Font font, RichLine line) {
        return RichTextLayout.width(line, measurer(font));
    }

    /** Single-row truncation uses the same item slots and source indices as paint. */
    public static RichText truncate(Font font, RichText text, float maxWidth) {
        List<RichLine> lines = wrapFor(text, font, Float.MAX_VALUE);
        if (lines.isEmpty() || width(font, lines.get(0)) <= maxWidth) return text;
        if (maxWidth <= 0) return RichText.concat(text.slice(0, 1), RichText.literal("…"));
        RichLine line = lines.get(0);
        float ellipsis = measurer(font).measure("…");
        TextMeasurer measurer = measurer(font);
        int end = 0;
        float precedingWidth = 0.0F;
        for (RichTextLayout.Part part : line.parts()) {
            if (part.isItem()) {
                precedingWidth += part.itemWidth();
                continue;
            }
            for (int i = 0; i < part.text().length();) {
                i += Character.charCount(part.text().codePointAt(i));
                int next = part.textStart() + i;
                float advance = precedingWidth + measurer.measure(part.text().substring(0, i), part.source());
                if (advance + ellipsis > maxWidth) continue;
                end = next;
            }
            precedingWidth += part.width(measurer);
        }
        return end <= 0 ? RichText.literal("…")
                : RichText.concat(text.slice(0, end), RichText.literal("…"));
    }

    /**
     * Draws rich lines as one block vertically centered on {@code centerY}.
     *
     * <p>Each run uses the run's style color when present, otherwise
     * {@code fallbackColor}. Underlines are drawn for runs that are underlined
     * or carry a click event. When {@code addClickable} is true and a run has a
     * click or hover event, its line-box rectangle is appended to {@code sink}.
     */
    public static void drawLines(Canvas canvas, Font font, List<RichLine> lines,
                                 float x, float centerY, float lineHeight, int fallbackColor,
                                 List<ClickableSpan> sink, boolean addClickable) {
        drawLines(canvas, font, lines, x, centerY, lineHeight, fallbackColor, sink, addClickable, false);
    }

    /**
     * Draws rich lines as one block vertically centered on {@code centerY}.
     *
     * <p>Each run uses the run's style color when present, otherwise
     * {@code fallbackColor}. Underlines are drawn for runs that are underlined
     * or carry a click event. When {@code addClickable} is true and a run has a
     * click or hover event, its line-box rectangle is appended to {@code sink}.
     *
     * <p>With {@code backing} the whole block first goes down as one soft
     * shadow pre-pass (see {@code SkiaFontRenderer#drawBackingText}) before
     * any main glyph is drawn — one full pre-pass keeps a run's shadow from
     * darkening the previous run's glyphs.
     */
    public static void drawLines(Canvas canvas, Font font, List<RichLine> lines,
                                 float x, float centerY, float lineHeight, int fallbackColor,
                                 List<ClickableSpan> sink, boolean addClickable, boolean backing) {
        // Panel polarity by default (the sender name band); irrelevant when
        // backing is false (the bubble body), which draws no shadow at all.
        drawLines(canvas, font, lines, x, centerY, lineHeight, fallbackColor, sink, addClickable,
                backing, SkiaFontRenderer.backingShadow());
    }

    /**
     * Capsule variant: the shadow's polarity comes from {@code shadowSurfaceArgb}
     * (the tint the text sits on), not the panel — a hand-tuned capsule colour
     * need not share the panel's polarity.
     */
    public static void drawLines(Canvas canvas, Font font, List<RichLine> lines,
                                 float x, float centerY, float lineHeight, int fallbackColor,
                                 List<ClickableSpan> sink, boolean addClickable, boolean backing,
                                 int shadowSurfaceArgb) {
        drawLines(canvas, font, lines, x, centerY, lineHeight, fallbackColor, sink, addClickable,
                backing, SkiaFontRenderer.backingShadowFor(shadowSurfaceArgb));
    }

    public static void drawLines(Canvas canvas, Font font, List<RichLine> lines,
                                  float x, float centerY, float lineHeight, int fallbackColor,
                                  List<ClickableSpan> sink, boolean addClickable, boolean backing,
                                  io.github.humbleui.skija.ImageFilter shadow) {
        if (lines == null || lines.isEmpty()) {
            return;
        }
        float totalH = lines.size() * lineHeight;
        float blockTop = centerY - totalH / 2.0F;
        long phase = ObfuscatedText.clock.getAsLong();
        if (backing) {
            drawShadowPass(canvas, font, lines, x, blockTop, lineHeight, SoftShadow.enabled() ? shadow : null, phase);
        }
        drawRunsPass(canvas, font, lines, x, blockTop, lineHeight, fallbackColor, sink, addClickable, phase);
    }

    /**
     * One full pass over all lines and runs at the given block top, drawing
     * every run and recording its underline and (when {@code addClickable})
     * clickable span.
     */
    private static void drawRunsPass(Canvas canvas, Font font, List<RichLine> lines,
                                     float x, float blockTop, float lineHeight, int fallbackColor,
                                     List<ClickableSpan> sink, boolean addClickable, long phase) {
        for (int i = 0; i < lines.size(); i++) {
            RichLine line = lines.get(i);
            float lineCenterY = blockTop + (i + 0.5F) * lineHeight;
            float baseline = SkiaFontRenderer.centerBaselineY(font, lineCenterY);
            float lineTop = blockTop + i * lineHeight;
            float runX = x;
            for (RichTextLayout.Part part : line.parts()) {
                RichText.RichRun run = part.source();
                String text = part.text();
                if (text.isEmpty() && !part.isItem()) {
                    continue;
                }
                int color = effectiveColor(run.style(), fallbackColor);
                float runWidth = part.width(measurer(font));
                if (part.isItem()) {
                    ItemIconRenderer.draw(canvas, run, runX, lineCenterY - font.getSize() / 2, font.getSize());
                } else {
                    drawGlyphs(canvas, font, text, runX, baseline, color, run.style(), phase);
                }
                if (!part.isItem() && (run.style().getClickEvent() != null || run.style().isUnderlined())) {
                    drawUnderline(canvas, runFont(font, run.style()), runX, baseline, runWidth, color);
                }
                if (!part.isItem() && run.style().isStrikethrough()) {
                    Font selected = runFont(font, run.style());
                    float strikeY = baseline - selected.getMetrics().getCapHeight() / 2F;
                    canvas.drawLine(runX, strikeY, runX + runWidth, strikeY,
                            DECORATION.setColor(color).setStrokeWidth(Math.max(1F, selected.getSize() / 14F)));
                }
                if (addClickable && sink != null
                        && (run.style().getClickEvent() != null || run.style().getHoverEvent() != null
                        || run.style().getInsertion() != null)) {
                    Style spanStyle = withUrlHover(run.style());
                    var ink = part.isItem() ? null : NativeFontRenderer.bounds(font,text,run.style());
                    if(ink==null) sink.add(new ClickableSpan(runX,lineTop,runWidth,lineHeight,spanStyle));
                    else {
                        float top=Math.min(lineTop,baseline+ink.getTop()),bottom=Math.max(lineTop+lineHeight,baseline+ink.getBottom());
                        sink.add(new ClickableSpan(runX+ink.getLeft(),top,ink.getWidth(),bottom-top,spanStyle));
                    }
                }
                runX += runWidth;
            }
        }
    }

    public static void drawBacking(Canvas canvas, Font font, List<RichLine> lines,
                                   float x, float centerY, float lineHeight,
                                   io.github.humbleui.skija.ImageFilter shadow) {
        if (lines != null && !lines.isEmpty()) {
            drawShadowPass(canvas, font, lines, x, centerY - lines.size() * lineHeight / 2F, lineHeight, shadow,
                    ObfuscatedText.clock.getAsLong());
        }
    }

    /**
     * The shadow pre-pass as one filtered layer. Per-run {@code drawBackingText}
     * calls made every run push its own ImageFilter saveLayer — the overdraw
     * {@code SkiaFontRenderer#drawTextPass} itself documents — one per run of
     * every backing-backed block (sender names) per frame. The drop shadow is
     * linear in the glyph mask, so blurring the runs' combined mask once inside
     * a single layer composites exactly like one layer per run; the layer below
     * is the exact union of those per-run bounds. Shadow glyphs go down as the
     * same flat wash through the non-backing drawText overload.
     */
    private static void drawShadowPass(Canvas canvas, Font font, List<RichLine> lines,
                                       float x, float blockTop, float lineHeight,
                                       io.github.humbleui.skija.ImageFilter shadow, long phase) {
        if (shadow == null) {
            drawShadowGlyphs(canvas, font, lines, x, blockTop + .85F, lineHeight, 0x66000000, phase);
            return;
        }
        // Layer bounds before the first glyph: widest line horizontally, first
        // and last baseline vertically — padded like drawTextPass pads a run.
        float maxLineW = 0.0F;
        for (RichLine line : lines) {
            float lineW = width(font, line);
            maxLineW = Math.max(maxLineW, lineW);
        }
        float pad = 8.0F;
        FontMetrics metrics = font.getMetrics();
        float topBaseline = SkiaFontRenderer.centerBaselineY(font, blockTop + 0.5F * lineHeight);
        float bottomBaseline = SkiaFontRenderer.centerBaselineY(font, blockTop + (lines.size() - 0.5F) * lineHeight);
        canvas.save();
        try {
            try (Paint layer = new Paint()) {
                layer.setImageFilter(shadow);
                canvas.saveLayer(NativeFontRenderer.hasNative(lines) ? null : io.github.humbleui.types.Rect.makeXYWH(
                        x - pad, topBaseline + metrics.getAscent() - pad,
                        maxLineW + pad * 2.0F,
                        (bottomBaseline - topBaseline) + (metrics.getDescent() - metrics.getAscent()) + pad * 2.0F), layer);
                drawShadowGlyphs(canvas, font, lines, x, blockTop, lineHeight, 0xFF000000, phase);
            } finally {
                // Exactly one restore per saveLayer, before the bare save's own.
                canvas.restore();
            }
        } finally {
            canvas.restore();
        }
    }

    private static void drawShadowGlyphs(Canvas canvas, Font font, List<RichLine> lines,
                                         float x, float blockTop, float lineHeight, int color, long phase) {
        for (int i = 0; i < lines.size(); i++) {
            float baseline = SkiaFontRenderer.centerBaselineY(font, blockTop + (i + 0.5F) * lineHeight);
            float runX = x;
            for (RichTextLayout.Part part : lines.get(i).parts()) {
                if (!part.isItem() && !part.text().isEmpty()) {
                    drawGlyphs(canvas, font, part.text(), runX, baseline, color, part.source().style(), phase);
                }
                runX += part.width(measurer(font));
            }
        }
    }

    /**
     * Returns the style to attach to a clickable span. Bare URL links show the
     * URL as a hover tooltip even when the incoming style carries no explicit
     * hover event; constructing the hover text is deferred to render time when
     * the Minecraft client is bootstrapped.
     */
    private static Style withUrlHover(Style style) {
        if (style == null || style.getClickEvent() == null
                || style.getClickEvent().action() != ClickEvent.Action.OPEN_URL
                || style.getHoverEvent() != null) {
            return style;
        }
        return style.withHoverEvent(new HoverEvent.ShowText(
                Component.literal(com.atom.chat.platform.VanillaClickValue.get(style.getClickEvent()))));
    }

    /**
     * Minecraft {@link Style} colors are 24-bit RGB while Skia paints expect
     * ARGB. Like vanilla's TextRenderer, a styled run replaces the RGB channels
     * of the fallback color while keeping its alpha.
     */
    public static int effectiveColor(Style style, int fallbackColor) {
        if (style == null || style.getColor() == null) {
            return fallbackColor;
        }
        return (fallbackColor & 0xFF000000) | (style.getColor().getValue() & 0xFFFFFF);
    }

    public static void drawUnderline(Canvas canvas, Font font, float x, float baseline,
                                      float width, int color) {
        FontMetrics metrics = font.getMetrics();
        Float underlinePos = metrics.getUnderlinePosition();
        Float underlineThickness = metrics.getUnderlineThickness();
        float y = baseline + (underlinePos != null ? underlinePos : 1.5F);
        float strokeWidth = underlineThickness != null && underlineThickness > 0.0F
                ? underlineThickness : Math.max(1.0F, font.getSize() / 14.0F);
        canvas.drawLine(x, y, x + width, y, DECORATION.setColor(color).setStrokeWidth(strokeWidth));
    }
}
