package com.atom.chat.notification;

import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.AtomChatConfig.PageNavStyle;
import com.atom.chat.font.FontManager;
import com.atom.chat.image.PlayerAvatar;
import com.atom.chat.notification.NotificationHudLayout.Placement;
import com.atom.chat.ui.PanelOpenMotion;
import com.atom.chat.render.RichTextRenderer;
import com.atom.chat.render.SkiaImages;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.text.RichText;
import com.atom.chat.ui.Animations;
import com.atom.chat.ui.PressScale;
import com.atom.chat.ui.TablerIcons;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.UiMotion;
import com.atom.lib.design.atomchat.DesignHost;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.types.Rect;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

/**
 * One timed notification queue, drawn on either the panel or a dedicated HUD surface.
 * Switching surface only fades the presentation; it never renews a notification.
 *
 * <p>Notification cards share the card colour, opacity, radius and hover wash,
 * with a half-opacity floor and a locally filtered backdrop. Entry and exit use
 * global zoom/slide geometry; stack reflow always slides. The panel's outer
 * transform carries its banners through open/close without replaying entry.
 */
public final class NotificationBanner {
    public static final NotificationBanner INSTANCE = new NotificationBanner();

    public enum Type { MENTION, QUOTE, WHISPER }

    /**
     * How long a banner is held before it slides out. Raised from 4s to 6s after
     * field feedback that a banner arrived and left before the reader could take
     * in the sender and the body.
     */
    private static final long VISIBLE_MS = 6000L;
    private static final long DISAPPEAR_MS = 150L;
    private static final int MAX_STACK = 3;
    private final NotificationHostFade hostFade = new NotificationHostFade();
    private final java.util.function.LongSupplier clock;

    /** Round send-style action button on the right edge of every banner. */
    private static final float BUTTON_SIZE = UiTokens.s(26);

    /**
     * The type label's semantic colours, replicated from the HUD: quote is the
     * blue {@link com.atom.chat.text.ChatTextRewriter} stamps on the vanilla
     * chat's rewritten {@code [引用]} marker and whisper the magenta it stamps on
     * {@code [私聊]}. Both HUD constants are private, hence the copies — the two
     * surfaces must agree on the number, or the same event reads as two
     * different signals. A mention has no HUD colour of its own and takes the
     * theme accent instead: the ink the shell already uses for its own emphasis.
     */
    private static final int TYPE_QUOTE_RGB = 0x4A90E2;
    private static final int TYPE_WHISPER_RGB = 0xFF55FF;
    /** Colourless gap between the type label and the sender; takes the row's fallback ink. */
    private static final String TITLE_GAP = "  ";
    /** One-glyph truncation marker, colourless like {@link #TITLE_GAP}. */
    private static final String ELLIPSIS = "…";

    /**
     * Vertical padding above the title row and below the body row. Published,
     * together with {@link #TEXT_LINE_GAP}, because they are the parts
     * {@link #bannerHeight()} is built from: the height is a contract the banner's
     * test recomputes, not a number nobody can see.
     */
    public static final float TEXT_PAD_Y = UiTokens.s(9);
    /** Gap between the title row and the body row; see {@link #TEXT_PAD_Y}. */
    public static final float TEXT_LINE_GAP = UiTokens.s(3);
    /**
     * Floor under {@link #bannerHeight()}: the leading avatar and the trailing
     * send button are the tallest things in the bar, so a thin font can never
     * squeeze it under the controls it is holding.
     */
    private static final float MIN_BANNER_H = Math.max(UiTokens.ACTION_BUTTON_SIZE, BUTTON_SIZE);

    /**
     * Left edge of a banner: the conversation list's card column, published so the
     * test can bind it to the column the row cards use. The banner is handed the
     * panel rect rather than a {@link UiLayout} (the screen owns that signature),
     * so it reads the column from the one rule both surfaces share instead of
     * rebuilding an equal-looking expression of its own — which is how it came to
     * wear a {@code max(320, panelW - 24)} width no other surface in the shell
     * uses.
     */
    public static float bannerX(float panelX) {
        return UiLayout.cardColumnX(panelX);
    }

    /** Width of a banner; see {@link #bannerX(float)}. */
    public static float bannerWidth(float panelW) {
        return UiLayout.cardColumnW(panelW);
    }

    /**
     * Height of one banner: the title row's text height, the gap, the body row's
     * text height and {@link #TEXT_PAD_Y} above and below — never
     * {@code HEADER_HEIGHT}. Both rows used to be pinned to 32% and 66% of a
     * header-tall bar, which left a 17px title row and a 16px body row fifteen
     * pixels apart in a card that was too short to hold them.
     */
    public static float bannerHeight() {
        float rows = TextMetricsHolder.TITLE_H + TEXT_LINE_GAP + TextMetricsHolder.BODY_H;
        return Math.max(MIN_BANNER_H, rows + TEXT_PAD_Y * 2.0F);
    }

    /**
     * Text metrics of the banner's two rows, measured lazily: {@link #bannerHeight()}
     * runs on the render thread while the panel is open, and holding these in
     * class-level fields would pull the Skija native library in at class
     * initialisation — the same reason {@link #sendPath()} sits behind a holder.
     */
    private static final class TextMetricsHolder {
        private static final float TITLE_H =
                SkiaFontRenderer.textHeight(FontManager.boldFont(UiTokens.FONT_NAME));
        private static final float BODY_H =
                SkiaFontRenderer.textHeight(FontManager.font(UiTokens.FONT_QUOTE));
    }

    /** Shares the composer glyph, loaded only when the banner draws it. */
    private static Path sendPath() {
        return TablerIcons.SEND;
    }

    private final List<Active> banners = new ArrayList<>();
    /** Banner rectangles captured during render, used for click hit-testing. */
    private final List<Hit> hitRects = new ArrayList<>();
    /** Per-banner send-button rectangles, checked before the whole-banner hit. */
    private final List<Hit> buttonRects = new ArrayList<>();
    /** Hover alphas, identity-keyed: two banners can carry equal data. */
    private final Map<Active, Float> hoverAlphas = new IdentityHashMap<>();
    private final Map<Active, Float> buttonHovers = new IdentityHashMap<>();
    /** Send-button bounce, identity-keyed for the same reason as the hovers. */
    private final Map<Active, PressScale> buttonScales = new IdentityHashMap<>();
    private long lastHoverMs;
    /** Relative stack offsets survive a host change without travelling between hosts. */
    private final Map<Active, Float> layoutYs = new IdentityHashMap<>();
    private long lastLayoutMs = -1;
    private float lastHudOriginY = Float.NaN;

    /**
     * One live banner. The two text parts are {@link RichText} rather than plain
     * strings: the capture path hands over the runs sliced out of the original
     * line, so an explicitly coloured sender or a multi-coloured body survives
     * all the way to the draw call. Nothing here can flatten that to a string
     * again — {@link #drawBanner} reads the runs. Avatar identity is also
     * available for notices with no message to jump to.
     */
    public record Active(Type type, RichText sender, RichText content, long born, ChatMessage message,
                         java.util.UUID avatarUuid, String avatarProfile) {
        public Active(Type type, RichText sender, RichText content, long born, ChatMessage message) {
            this(type, sender, content, born, message, message == null ? null : message.getSenderUuid(),
                    message == null ? null : message.getProfileName());
        }
    }

    private record Hit(Active banner, Rect rect) {
    }

    public void deleted(String signature,RichText marker) {
        for(int i=0;i<banners.size();i++) {
            var active=banners.get(i);var message=active.message();
            if(message!=null && signature.equals(message.nativeMeta().signature())) {
                var clean=message.asDeleted(marker);
                banners.set(i,new Active(active.type(),clean.getSenderRich(),clean.getContentRich(),active.born(),clean));
            }
        }
        hitRects.clear();buttonRects.clear();hoverAlphas.clear();buttonHovers.clear();buttonScales.clear();layoutYs.clear();
    }

    public void requestFonts() {
        for(var banner:banners) {
            com.atom.chat.render.NativeFontRenderer.request(titleRich(banner.type(),banner.sender()));
            com.atom.chat.render.NativeFontRenderer.request(bodyRich(banner.content()));
        }
    }

    private NotificationBanner() { this(System::currentTimeMillis); }

    NotificationBanner(java.util.function.LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Enqueues a banner from rich parts: the seam the capture path uses. Explicit
     * run colours (a team-coloured sender, a multi-coloured body) travel through
     * untouched; only colourless runs take the float surface's ink at draw time.
     * A {@code null} part is normalised to an empty {@link RichText} so the draw
     * path never has to null-check.
     */
    public void enqueue(Type type, RichText senderRich, RichText contentRich, ChatMessage message) {
        enqueue(new Active(type, literalOrEmpty(senderRich), literalOrEmpty(contentRich), clock.getAsLong(), message));
    }

    public void enqueueMentionAll(java.util.UUID senderUuid, String profile, String content) {
        enqueue(new Active(Type.MENTION, RichText.literal(profile), RichText.literal(content),
                clock.getAsLong(), null, senderUuid, profile));
    }

    private void enqueue(Active banner) {
        banners.add(0, banner);
        while (banners.size() > MAX_STACK) {
            Active dropped = banners.remove(banners.size() - 1);
            removeBannerState(dropped);
        }
    }

    /**
     * Plain-string entry, kept for callers that hold no rich parts. The message's
     * own rich sender and body are preferred when it carries them: this signature
     * predates the rich parts, and a caller on it must not silently lose the
     * wire's colours.
     */
    public void enqueue(Type type, String sender, String content, ChatMessage message) {
        enqueue(type,
                richOrLiteral(message != null ? message.getSenderRich() : null, sender),
                richOrLiteral(message != null ? message.getContentRich() : null, content),
                message);
    }

    /** The newest banner, for tests: the render and hit paths never read the stack directly. */
    Active newest() {
        return banners.isEmpty() ? null : banners.get(0);
    }

    private static RichText literalOrEmpty(RichText rich) {
        return rich != null ? rich : RichText.empty();
    }

    /** Keeps a non-empty rich part; anything else becomes the plain literal. */
    private static RichText richOrLiteral(RichText rich, String plain) {
        if (rich != null && !rich.isEmpty()) {
            return rich;
        }
        return RichText.literal(plain == null ? "" : plain);
    }

    /**
     * Retires banners only after the slide-out has had its 150ms, so the exit
     * animation is actually visible. The hold still starts at enqueue.
     */
    public void tick() {
        long now = clock.getAsLong();
        Iterator<Active> it = banners.iterator();
        while (it.hasNext()) {
            Active b = it.next();
            if (now - b.born() >= VISIBLE_MS + (Animations.enabled() ? DISAPPEAR_MS : 0)) {
                it.remove();
                removeBannerState(b);
            }
        }
    }

    public void reset() {
        banners.clear();
        hitRects.clear(); buttonRects.clear();
        hoverAlphas.clear(); buttonHovers.clear(); buttonScales.clear();
        layoutYs.clear(); lastLayoutMs = -1; lastHudOriginY = Float.NaN;
        hostFade.reset();
    }

    public boolean hasActive() {
        if (banners.isEmpty()) hostFade.reset();
        return !banners.isEmpty();
    }

    /** Same exponential timing and shape mapping as the global zoom/slide language. */
    private float progressFor(Active b, long now) {
        if (!Animations.enabled()) return now - b.born() < VISIBLE_MS ? 1 : 0;
        long age = Math.max(0, now - b.born());
        if (age >= VISIBLE_MS)
            return (float) Math.exp(-(age - VISIBLE_MS) / UiMotion.PANEL_CLOSE_TAU_MS);
        float tau = AtomChatConfig.get().pageNavStyle == AtomChatConfig.PageNavStyle.ZOOM
                ? UiMotion.PAGE_NAV_TAU_MS : UiMotion.PAGE_SLIDE_TAU_MS;
        float progress = 1 - (float) Math.exp(-age / tau);
        return progress > .999F ? 1 : progress;
    }

    /**
     * Renders the notification stack inside the AtomChat panel (below its
     * header). The HUD enters the same stack renderer on its own
     * framebuffer bridge; the queue and expiry remain unchanged.
     */
    public void renderInPanel(Canvas canvas, float panelX, float panelY, float panelW, float panelH,
                              float vmx, float vmy) {
        lastHudOriginY = Float.NaN;
        renderStack(canvas, UiLayout.cardColumnX(panelX),
                panelY + UiTokens.PANEL_BOTTOM_PAD + UiTokens.HEADER_HEIGHT + UiTokens.PANEL_TOP_GAP,
                bannerWidth(panelW), panelY + panelH - UiTokens.s(4), vmx, vmy, true);
    }

    public void renderInHud(Canvas canvas, float width, float height) {
        renderInHud(canvas, prepareHud(width, height));
    }

    HudFrame prepareHud(float width, float height) {
        var placement = hudPlacement(width, height);
        var rect = placement.rect();
        // A centre/bottom anchor moves the stack origin when its height changes.
        // Rebase existing positions before retargeting, preserving screen pixels.
        float originY = rect.y() / placement.scale();
        if (Float.isFinite(lastHudOriginY)) {
            float shift = lastHudOriginY - originY;
            layoutYs.replaceAll((banner, oldY) -> oldY + shift);
        }
        lastHudOriginY = originY;
        return new HudFrame(placement,
                prepareStack(0, 0, rect.w() / placement.scale(), Float.POSITIVE_INFINITY, false));
    }

    void renderInHud(Canvas canvas, HudFrame frame) {
        paintStack(canvas, frame.stack(), -1, -1, false, frame.placement());
    }

    private static float hudCoordinate(float origin, float relative, float scale) {
        // Keep the same fractional phase when the stack is rebased under a different anchor origin.
        return Math.round((origin + relative * scale) * 256F) / 256F;
    }

    public static float hudBaseWidth(float viewportWidth) {
        return Math.max(UiTokens.ACTION_BUTTON_SIZE * 3,
                bannerWidth(com.atom.chat.screen.ScreenMetrics.panelWidthForViewport(viewportWidth)));
    }

    private NotificationHudLayout.Placement hudPlacement(float width, float height) {
        var cfg = AtomChatConfig.get();
        float gap = UiTokens.NOTIFICATION_STACK_GAP;
        return NotificationHudLayout.scaled(width, height, hudBaseWidth(width),
                banners.size() * bannerHeight() + Math.max(0, banners.size() - 1) * gap,
                UiTokens.PANEL_TOP_GAP, cfg.notificationHudPosition,
                UiTokens.s(cfg.notificationHudOffsetX), UiTokens.s(cfg.notificationHudOffsetY), cfg.notificationHudScale);
    }

    public void renderPreview(Canvas canvas, float width) {
        Active preview = new Active(Type.MENTION, RichText.literal("AtomChat"),
                RichText.literal(tr("atomchat.notify.editor.preview")), 0, null);
        drawBanner(canvas, preview, 0, 0, width, bannerHeight(), 1, 0, 0, null, false, true);
    }

    record HudFrame(NotificationHudLayout.Placement placement, StackFrame stack) {
        List<com.atom.chat.render.BlurMask> blurMasks(float density, float guiScale) {
            var theme = AtomChatAppearance.theme();
            if ((UiTokens.notificationFill(theme) >>> 24) == 255) return List.of();
            float ratio = density / guiScale;
            float scale = placement.scale() * ratio;
            float radius = UiTokens.cardRadius(theme);
            var masks = new ArrayList<com.atom.chat.render.BlurMask>(stack.poses().size());
            for (BannerPose pose : stack.poses()) {
                var bounds = pose.paintedBounds();
                masks.add(new com.atom.chat.render.BlurMask(new UiLayout.Rect(
                        hudCoordinate(placement.rect().x(), bounds.x(), placement.scale()) * ratio,
                        hudCoordinate(placement.rect().y(), bounds.y(), placement.scale()) * ratio,
                        bounds.w() * scale, bounds.h() * scale),
                        CornerGeometry.maskRadius(radius, pose.rect().w(), pose.rect().h()) * scale * pose.scale(), pose.alpha()));
            }
            return masks;
        }
    }

    private record StackFrame(List<BannerPose> poses, long now) { }

    private record BannerPose(Active banner, UiLayout.Rect rect, float scale, float slide, float alpha) {
        UiLayout.Rect paintedBounds() {
            float w = rect.w() * scale;
            float h = rect.h() * scale;
            return new UiLayout.Rect(rect.x() + (rect.w() - w) / 2 + slide,
                    rect.y() + (rect.h() - h) / 2, w, h);
        }
    }

    private void renderStack(Canvas canvas, float x, float y, float bannerW, float bottom,
                             float vmx, float vmy, boolean interactive) {
        paintStack(canvas, prepareStack(x, y, bannerW, bottom, interactive), vmx, vmy, interactive, null);
    }

    private StackFrame prepareStack(float x, float y, float bannerW, float bottom, boolean interactive) {
        long now = clock.getAsLong();
        if (banners.isEmpty()) return new StackFrame(List.of(), now);
        float hostAlpha = hostFade.alpha(interactive ? NotificationHostFade.Host.PANEL : NotificationHostFade.Host.HUD,
                now, Animations.enabled());
        float layoutDt = lastLayoutMs < 0 ? 0 : Math.max(0, now - lastLayoutMs);
        lastLayoutMs = now;
        float bannerH = bannerHeight();
        float gap = UiTokens.NOTIFICATION_STACK_GAP;
        var style = AtomChatConfig.get().pageNavStyle;
        var poses = new ArrayList<BannerPose>(banners.size());
        for (int i = banners.size() - 1; i >= 0; i--) {
            Active b = banners.get(i);
            float targetY = i * (bannerH + gap);
            float relativeY = UiMotion.expApproach(layoutYs.getOrDefault(b, targetY), targetY,
                    layoutDt, Animations.enabled() ? UiMotion.PAGE_SLIDE_TAU_MS : 0);
            layoutYs.put(b, relativeY);
            float progress = progressFor(b, now);
            float alpha = progress * hostAlpha;
            if (alpha <= 0.01F) continue;
            float drawY = y + relativeY;
            if (drawY + bannerH > bottom + 0.01F) continue;
            float scale = PanelOpenMotion.openScale(progress, style);
            float slide = PanelOpenMotion.openSlidePx(progress, style);
            poses.add(new BannerPose(b, new UiLayout.Rect(x, drawY, bannerW, bannerH), scale, slide, alpha));
        }
        return new StackFrame(poses, now);
    }

    private void paintStack(Canvas canvas, StackFrame frame, float vmx, float vmy, boolean interactive,
                            NotificationHudLayout.Placement hud) {
        Active hovered = interactive ? hitTest(vmx, vmy) : null;
        Active hoveredButton = interactive ? buttonHit(vmx, vmy) : null;
        hitRects.clear();
        buttonRects.clear();
        if (banners.isEmpty()) return;
        long now = frame.now();
        float hoverDt = Math.min(50.0F, Math.max(1.0F, now - lastHoverMs));
        lastHoverMs = now;
        for (BannerPose pose : frame.poses()) {
            Active b = pose.banner();
            boolean reply = interactive && b.message() != null;
            var rect = pose.rect();
            float x = rect.x(), drawY = rect.y(), bannerW = rect.w(), bannerH = rect.h();
            float scale = pose.scale();
            float cx = x + bannerW / 2, cy = drawY + bannerH / 2;
            float hover = advanceHover(hoverAlphas, b, b == hovered, hoverDt);
            float buttonHover = advanceHover(buttonHovers, b, b == hoveredButton, hoverDt);
            PressScale sendScale = buttonScales.computeIfAbsent(b, k -> PressScale.bounce());
            sendScale.update(b == hoveredButton, false, hoverDt, Animations.enabled(), BUTTON_SIZE);
            canvas.save();
            try {
                if (hud != null) {
                    var bounds = pose.paintedBounds();
                    float left = hudCoordinate(hud.rect().x(), bounds.x(), hud.scale());
                    float top = hudCoordinate(hud.rect().y(), bounds.y(), hud.scale());
                    canvas.translate(left, top);
                    float size = hud.scale() * scale;
                    canvas.scale(size, size);
                    drawBanner(canvas, b, 0F, 0F, bannerW, bannerH, pose.alpha(), hover, buttonHover, sendScale, false, false);
                } else {
                    canvas.translate(cx + pose.slide(), cy);
                    canvas.scale(scale, scale);
                    canvas.translate(-cx, -cy);
                    drawBanner(canvas, b, x, drawY, bannerW, bannerH, pose.alpha(), hover, buttonHover, sendScale, reply, interactive);
                }
            } finally { canvas.restore(); }
            if (interactive) {
                var bounds = pose.paintedBounds();
                hitRects.add(new Hit(b, Rect.makeXYWH(bounds.x(), bounds.y(), bounds.w(), bounds.h())));
                if (reply) {
                    float btnX = bounds.x() + (bannerW - UiTokens.s(14) - BUTTON_SIZE) * scale;
                    float btnY = bounds.y() + (bannerH - BUTTON_SIZE) * scale / 2;
                    buttonRects.add(new Hit(b, Rect.makeXYWH(btnX, btnY, BUTTON_SIZE * scale, BUTTON_SIZE * scale)));
                }
            }
        }
        pruneHovers(hoverAlphas);
        pruneHovers(buttonHovers);
        pruneHovers(buttonScales);
    }

    /** Which banner's send button is under this panel-space point, or {@code null}. */
    public Active buttonHit(float x, float y) {
        Active front = hitTest(x, y);
        // Newest first: hitRects is filled oldest-first, but the newest banner
        // paints on top, so it must win when animated rects overlap.
        for (int i = buttonRects.size() - 1; i >= 0; i--) {
            Hit hit = buttonRects.get(i);
            if (hit.banner != front) continue;
            Rect r = hit.rect;
            if (x >= r.getLeft() && x <= r.getRight() && y >= r.getTop() && y <= r.getBottom()) {
                return hit.banner;
            }
        }
        return null;
    }

    /** Which banner is under this panel-space point, or {@code null}. */
    public Active hitTest(float x, float y) {
        for (int i = hitRects.size() - 1; i >= 0; i--) {
            Hit hit = hitRects.get(i);
            Rect r = hit.rect;
            if (x >= r.getLeft() && x <= r.getRight() && y >= r.getTop() && y <= r.getBottom()) {
                return hit.banner;
            }
        }
        return null;
    }

    /** Removes a single banner (used when the player clicks it). By identity —
     *  two banners can hold equal data, and equals-based remove would drop the wrong one. */
    public void dismiss(Active banner) {
        banners.removeIf(b -> b == banner);
        removeBannerState(banner);
    }

    private void removeBannerState(Active banner) {
        hitRects.removeIf(h -> h.banner == banner);
        buttonRects.removeIf(h -> h.banner == banner);
        hoverAlphas.remove(banner);
        buttonHovers.remove(banner);
        buttonScales.remove(banner);
        layoutYs.remove(banner);
    }

    private float advanceHover(Map<Active, Float> alphas, Active b, boolean on, float hoverDtMs) {
        float next = UiMotion.approach(alphas.getOrDefault(b, 0.0F), on ? 1.0F : 0.0F,
                (long) hoverDtMs, UiMotion.HOVER_MS);
        alphas.put(b, next);
        return next;
    }

    private void pruneHovers(Map<Active, ?> hoverStates) {
        if (hoverStates.size() > MAX_STACK * 2) {
            hoverStates.keySet().removeIf(b -> {
                for (Active active : banners) {
                    if (active == b) {
                        return false;
                    }
                }
                return true;
            });
        }
    }

    /** Vertical centres of a banner's two single-line rows. */
    private record Rows(float title, float body) {
    }

    /**
     * Places the two single-line rows inside a banner of height {@code h} whose
     * top edge is {@code y}: the block of title + gap + body is centred in the
     * box, and never comes closer to an edge than {@link #TEXT_PAD_Y}. The parts
     * are the ones {@link #bannerHeight()} is built from, so the rows and the box
     * that holds them cannot be sized from different numbers.
     */
    private static Rows textRows(float y, float h) {
        float titleH = TextMetricsHolder.TITLE_H;
        float bodyH = TextMetricsHolder.BODY_H;
        float top = y + Math.max(TEXT_PAD_Y, (h - (titleH + TEXT_LINE_GAP + bodyH)) / 2.0F);
        return new Rows(top + titleH / 2.0F, top + titleH + TEXT_LINE_GAP + bodyH / 2.0F);
    }

    /**
     * The title row: the type label dyed with its HUD semantic colour (see
     * {@link #TYPE_QUOTE_RGB}), a colourless two-space gap and the sender exactly
     * as the wire sent it. A sender run that carries an explicit colour keeps it;
     * the rest take the row's fallback ink. An empty sender leaves the label
     * alone rather than a dangling gap, as the plain-string version did.
     */
    static RichText titleRich(Type type, RichText sender) {
        RichText label = RichText.of(Component.literal(tr(typeKey(type)))
                .setStyle(Style.EMPTY.withColor(typeLabelColor(type))));
        if (sender == null || sender.isEmpty()) {
            return label;
        }
        return RichText.concat(RichText.concat(label, RichText.literal(TITLE_GAP)), sender);
    }

    /** The colour each type's label is dyed; see {@link #TYPE_QUOTE_RGB}. */
    static int typeLabelColor(Type type) {
        return switch (type) {
            case MENTION -> AtomChatConfig.get().accentColor;
            case QUOTE -> 0xFF000000 | TYPE_QUOTE_RGB;
            case WHISPER -> 0xFF000000 | TYPE_WHISPER_RGB;
        };
    }

    /**
     * The body row: the message's own runs with newlines flattened to spaces, so
     * the single-line row cannot spill into the gap below it. Flattening rewrites
     * through {@link RichText#slice}, never through the joined string, so every
     * run keeps its style.
     */
    static RichText bodyRich(RichText content) {
        if (content == null || content.isEmpty()) {
            return RichText.empty();
        }
        String plain = content.getString();
        if (plain.indexOf('\n') < 0) {
            return content;
        }
        RichText out = RichText.empty();
        int start = 0;
        for (int i = 0; i < plain.length(); i++) {
            if (plain.charAt(i) == '\n') {
                out = RichText.concat(RichText.concat(out, content.slice(start, i)), RichText.literal(" "));
                start = i + 1;
            }
        }
        return RichText.concat(out, content.slice(start, plain.length()));
    }

    /**
     * Draws one single-line rich row through {@link RichTextRenderer}: each run
     * takes its own explicit colour and only colourless runs take
     * {@code fallbackColor}.
     */
    static void drawBodyRow(Canvas canvas, Font font, ChatMessage message, RichText content,
                            float x, float center, float width, int color) {
        var live = message == null ? null : message.liveBody();
        String label = live == null ? null : live.bannerLabel();
        if (label == null || label.isEmpty()) {
            drawRichRow(canvas, font, bodyRich(content), x, center, width, color);
            return;
        }
        float h = SkiaFontRenderer.getHeight(font);
        RichText tag = RichText.literal(label);
        float start = RichTextRenderer.width(font, RichTextRenderer.wrapFor(tag, font, Float.MAX_VALUE).get(0)) + h * .25F;
        drawRichRow(canvas, font, tag, x, center, width, 0xFF3195EF);
        if (start >= width) return;
        float wave = live.width(h);
        boolean clipped = start + wave > width;
        float end = clipped ? width - h : width;
        int save = canvas.save();
        try {
            if (end > start) {
                canvas.clipRect(Rect.makeXYWH(x + start, center - h / 2, end - start, h));
                live.drawBanner(canvas, x + start, center - h / 2, wave, h, color);
            }
        } finally {
            canvas.restoreToCount(save);
        }
        if (clipped) drawRichRow(canvas, font, RichText.literal("\u2026"), x + Math.max(start, end),
                center, Math.min(h, width - start), color);
    }

    private static void drawRichRow(Canvas canvas, Font font, RichText text,
                                    float x, float centerY, float maxWidth, int fallbackColor) {
        RichText clipped = truncateRich(font, text, maxWidth);
        if (clipped.isEmpty()) {
            return;
        }
        RichTextRenderer.drawLines(canvas, font,
                RichTextRenderer.wrapFor(clipped, font, Float.MAX_VALUE),
                x, centerY, SkiaFontRenderer.getHeight(font), fallbackColor, null, false);
    }

    /**
     * Truncates a rich row to {@code maxWidth} with an ellipsis, keeping every
     * kept run's style — the same rule the quote capsule's own truncator follows,
     * so a cut row is never flattened back into a plain string. The ellipsis is
     * colourless and takes the row's fallback ink; code-point stepping never
     * splits a surrogate pair.
     */
    static RichText truncateRich(Font font, RichText text, float maxWidth) {
        return RichTextRenderer.truncate(font, text, maxWidth);
    }

    private void drawBanner(Canvas canvas, Active b, float x, float y, float w, float h,
                            float alpha, float hover, float buttonHover, PressScale sendScale, boolean interactive,
                            boolean localBlur) {
        float radius = UiTokens.cardRadius(AtomChatAppearance.theme());
        int fill = UiTokens.notificationFill(AtomChatAppearance.theme());
        // The HUD pre-pass draws the frosted backdrop with raw GL (panel-blur
        // style): a Skia backdrop filter here would read the framebuffer as
        // premul, and shader packs leave undefined alpha there. The panel path
        // keeps the Skia backdrop — its backdrop is Skia-drawn content with
        // valid premul alpha.
        if (localBlur && (fill >>> 24) < 255) {
            NotificationMaterial.drawPanelBlur(canvas, x, y, w, h, radius, alpha,
                    AtomChatConfig.get().effectiveCardBlurStrength());
        }
        // save() and saveLayer() push two entries; both must be popped. A missing
        // restore here leaked one matrix per frame and, combined with the
        // per-frame density scale, flung the whole panel off screen in 0.2.4.
        canvas.save();
        try (Paint layer = new Paint()) {
            layer.setColor(Color.makeARGB((int) (255.0F * alpha), 0, 0, 0));
            // Padded to the family's MEASURED shadow reach, not to the blur
            // radius: the offset plus the gaussian tail travels ~40px, so the
            // old 10px pad clipped the shadow into a visible rectangle edge.
            canvas.saveLayer(shadowLayer(x, y, w, h), layer);
            try {
                if (localBlur) {
                    AtomChatAppearance.drawPanelOverlayCard(canvas, x, y, w, h, radius, hover, fill);
                } else {
                    AtomChatAppearance.drawOverlayCard(canvas, x, y, w, h, radius, hover,
                            UiTokens.CARD_SHADOW, UiTokens.NOTIFICATION_BLUR, fill);
                }

                float padX = UiTokens.s(14);
                // The header's own control size: this bar is header-height now,
                // so its leading control is the same square the header uses.
                float avatarSize = UiTokens.ACTION_BUTTON_SIZE;
                float avatarX = x + padX;
                float avatarY = y + (h - avatarSize) / 2.0F;
                boolean skinStyle = PlayerAvatar.drawE33Chat(canvas, b.avatarUuid(), b.avatarProfile(),
                        avatarX, avatarY, avatarSize);
                if (!skinStyle) {
                    Image face = b.avatarUuid() != null || b.avatarProfile() != null
                            ? PlayerAvatar.face(b.avatarUuid(), b.avatarProfile()) : null;
                    if (face != null) {
                        SkiaImages.drawRoundedImage(canvas, face, avatarX, avatarY, avatarSize, avatarSize,
                                avatarSize / 2.0F, SamplingMode.LINEAR);
                    } else {
                        CornerGeometry.drawRoundedRect(canvas, avatarX, avatarY, avatarSize, avatarSize,
                                avatarSize / 2.0F, UiTokens.onFloatSurfaceTint(fill));
                    }
                    // Hairline rim concentric with the bitmap (face or
                    // placeholder): AvatarRing centres the stroke ON the bitmap
                    // edge, so half covers the avatar and half sits past it, and
                    // the separator's outer edge lands on the stroke's outer
                    // edge — nothing of the card shows through. Not pixel-nudged
                    // on purpose: that moves the ring and opens a one-side seam.
                    // Polarity-adaptive UiTokens.rim separates the circle from
                    // the banner card behind. Same ring language as the swatches.
                    com.atom.chat.render.AvatarRing.draw(canvas, avatarX + avatarSize / 2.0F, avatarY + avatarSize / 2.0F,
                            avatarSize / 2.0F, UiTokens.rim(fill));
                }

                float btnX = x + w - padX - BUTTON_SIZE;
                float btnY = y + (h - BUTTON_SIZE) / 2.0F;
                float textX = avatarX + avatarSize + UiTokens.s(10);
                float textEnd = interactive ? btnX - UiTokens.s(8) : x + w - padX;
                boolean showJump = interactive && textEnd - textX >= com.atom.chat.ui.LayoutTokens.BANNER_JUMP_MIN_ROOM;
                if (showJump) {
                    drawIconCentered(canvas, com.atom.chat.render.DrawPrimitives.ICON_JUMP_MESSAGE_PATH,
                            textEnd - com.atom.chat.ui.LayoutTokens.BANNER_JUMP_INSET, y + h / 2F, com.atom.chat.ui.LayoutTokens.BANNER_JUMP_ICON,
                            UiTokens.onFloatSurfaceSecondary(fill));
                    textEnd -= com.atom.chat.ui.LayoutTokens.BANNER_JUMP_LANE;
                }
                float textW = Math.max(UiTokens.s(20), textEnd - textX);
                // One single-line row each, placed inside the box bannerHeight()
                // sized for them: the title's row, the gap, the body's row, from
                // the same parts, so neither row can be pushed out of the card the
                // way the old h*0.32 / h*0.66 offsets pushed the preview when the
                // height was the header bar's.
                Rows rows = textRows(y, h);
                Font titleFont = FontManager.boldFont(UiTokens.FONT_NAME);
                Font bodyFont = FontManager.font(UiTokens.FONT_QUOTE);
                // Both rows are drawn as rich runs, never as a concatenated
                // string: the label keeps its HUD semantic colour, the sender and
                // the body keep every colour the wire gave them, and only
                // colourless runs take the float surface's own ink. Truncation
                // happens on the runs too, so a cut row still shows the styles of
                // the text it kept.
                drawRichRow(canvas, titleFont, titleRich(b.type(), b.sender()),
                        textX, rows.title(), textW, UiTokens.onFloatSurface(fill));
                drawBodyRow(canvas, bodyFont, b.message(), b.content(), textX, rows.body(), textW,
                        UiTokens.onFloatSurfaceSecondary(fill));

                // The whole control scales: fill, wash and glyph travel together.
                // begin() keeps its save even at scale 1, so the restore below is
                // always paired and the frame's save stack stays balanced.
                if (interactive) {
                sendScale.begin(canvas, btnX + BUTTON_SIZE / 2.0F, btnY + BUTTON_SIZE / 2.0F);
                try {
                    drawRoundButton(canvas, btnX, btnY, BUTTON_SIZE, buttonHover);
                } finally {
                    canvas.restore();
                }
                }
            } finally {
                canvas.restore();
            }
        } finally {
            canvas.restore();
        }
    }

    /**
     * The saveLayer rect for one floating surface, padded by the family's
     * measured shadow reach. The banner and the toast both route their own rect
     * through here, so the pad can never drift from the shadow it must contain.
     */
    private static Rect shadowLayer(float x, float y, float w, float h) {
        float pad = UiTokens.floatSurfaceShadowPad();
        return Rect.makeXYWH(x - pad, y - pad, w + pad * 2.0F, h + pad * 2.0F);
    }

    /** Send-language round button: accent fill + paper plane, hover wash exactly
     *  like the composer's send button (drawSendButton). */
    private void drawRoundButton(Canvas canvas, float x, float y, float size, float hover) {
        AtomChatConfig config = AtomChatConfig.get();
        float radius = UiTokens.radius(size / (2.0F * UiTokens.SCALE), AtomChatAppearance.theme());
        CornerGeometry.drawRoundedRect(canvas, x, y, size, size, radius, config.accentColor);
        float wash = hover * 55.0F;
        if (wash > 0.5F) {
            CornerGeometry.drawRoundedRect(canvas, x, y, size, size, radius,
                    Color.makeARGB((int) wash, 255, 255, 255));
        }
        drawIconCentered(canvas, sendPath(), x + size / 2.0F, y + size / 2.0F, UiTokens.s(12),
                UiTokens.onAccent(config.accentColor));
    }

    private static void drawIconCentered(Canvas canvas, Path icon, float cx, float cy, float size, int color) {
        com.atom.chat.render.OutlineIcons.draw(canvas, icon, cx, cy, size, 1.5F, color);
    }

    private static String typeKey(Type type) {
        return switch (type) {
            case MENTION -> "atomchat.notify.mention";
            case QUOTE -> "atomchat.notify.quote";
            case WHISPER -> "atomchat.notify.whisper";
        };
    }

    private static String tr(String key) {
        return Component.translatable(key).getString();
    }

    /** Whether notifications are enabled for this type at all. */
    public static boolean enabled(Type type) {
        AtomChatConfig config = AtomChatConfig.get();
        return switch (type) {
            case MENTION, QUOTE -> config.mentionBannerEnabled;
            case WHISPER -> config.whisperBannerEnabled;
        };
    }

    /** Whether the sound for this type is enabled. */
    public static boolean soundEnabled(Type type) {
        AtomChatConfig config = AtomChatConfig.get();
        return config.notificationSoundEnabled && switch (type) {
            case MENTION, QUOTE -> config.mentionSoundEnabled;
            case WHISPER -> config.whisperSoundEnabled;
        };
    }
}
