package com.atom.chat.render;

import com.atom.chat.api.ui.OverlayUi;

import com.atom.chat.AtomChat;
import com.atom.chat.api.card.CardRenderRegistry;
import com.atom.chat.api.card.CardStateStore;
import com.atom.chat.api.ui.AppearanceUi;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.chat.MessageMerge;
import com.atom.chat.chat.ImageCode;
import com.atom.chat.chat.MessageGrouping;
import com.atom.chat.chat.OwnIdentity;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.GraphicsQuality;
import com.atom.chat.font.FontManager;
import com.atom.chat.image.ImageLoader;
import com.atom.chat.image.MessageImage;
import com.atom.chat.text.RichText;
import com.atom.chat.text.RichTextLayout.RichLine;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.ui.ChatShortcutHint;
import com.atom.chat.ui.HudTransform;
import com.atom.chat.ui.LayoutTokens;
import com.atom.chat.ui.MessageGeometry;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Image;
import io.github.humbleui.types.Rect;
import io.github.humbleui.types.RRect;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL30C;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Read-only, bottom-up presentation for the unfocused vanilla chat HUD. */
public final class ChatHudRenderer {
    private static final boolean OBSERVE_RETAINED_TEXT = Boolean.getBoolean("atomchat.experimental.vulkanTextHudPaintStamp");
    private ChatHudRetainedStamp lastTextPaint;
    private long selectedStoreGeneration = -1L;
    private long lastEligibleStoreGeneration = -1L;

    public interface RetainedInkAccess {
        boolean reuse(Object expectedStamp);
        void record(Object paintedStamp);
    }

    private static final int MAX_LAYOUTS = 100;
    private static final float VANILLA_LEFT_MARGIN = 4F;
    private static final float MIN_FIT_SCALE = .75F;

    public record Viewport(float x, float bottom, float width, float height, float density, float guiPerUnit,
                           HudTransform transform, boolean mirrored) {
        public Viewport(float x, float bottom, float width, float height, float density, float guiPerUnit) {
            this(x, bottom, width, height, density, guiPerUnit, HudTransform.IDENTITY, false);
        }

        public Viewport(float x, float bottom, float width, float height, float density, float guiPerUnit,
                        HudTransform transform) {
            this(x, bottom, width, height, density, guiPerUnit, transform, false);
        }

        public static Viewport of(Matrix4f pose, int guiWidth, int guiHeight, double guiScale, double chatScale,
                                  int chatWidth) {
            return of(pose, guiWidth, guiHeight, guiScale, chatScale, chatWidth, false);
        }

        public static Viewport of(Matrix4f pose, int guiWidth, int guiHeight, double guiScale, double chatScale,
                                  int chatWidth, boolean offhandOnLeft) {
            HudTransform transform = HudTransform.from(pose);
            if (!(chatScale > 0) || !(guiScale > 0) || transform == null) return null;
            float guiPerUnit = (float) chatScale * LayoutTokens.HUD_ICON_GUI / UiTokens.AVATAR_SIZE;
            float x = VANILLA_LEFT_MARGIN * (float) chatScale;
            float shortcutTop = guiHeight - LayoutTokens.HUD_MARGIN_GUI - LayoutTokens.HUD_ICON_GUI;
            float bottom = shortcutTop - LayoutTokens.HUD_MESSAGE_GAP_GUI;
            if (transform.scaleX() == 1F && transform.scaleY() == 1F) {
                // Forge chat position events translate this layer alone. Preserve its screen bounds.
                x += transform.x();
                bottom = Math.min(guiHeight, bottom + transform.y());
                transform = HudTransform.IDENTITY;
            }
            float hotbarLeft = guiWidth / 2 - 91F - (offhandOnLeft ? 29F : 0F);
            // Leave one physical pixel for edge coverage and float round-off.
            float availableWidth = Math.max(0F, Math.min(chatWidth,
                    hotbarLeft - LayoutTokens.HUD_MESSAGE_GAP_GUI - x - 1F / (float) guiScale));
            return new Viewport(x / guiPerUnit, bottom / guiPerUnit, availableWidth / guiPerUnit,
                    bottom / guiPerUnit, (float) guiScale * guiPerUnit, guiPerUnit, transform, false);
        }

        public Viewport withPlacement(com.atom.chat.notification.ChatHudPlacement placement) {
            if (placement == null) return this;
            var box = placement.bounds();
            float newBottom = placement.messageBottom();
            float unit = guiPerUnit * placement.scale();
            return new Viewport(box.x() / unit, newBottom / unit, box.w() / unit,
                    Math.max(0F, newBottom - box.y()) / unit, density * placement.scale(), unit,
                    HudTransform.IDENTITY, placement.mirrored());
        }

        Viewport local() {
            return transform == HudTransform.IDENTITY ? this
                    : new Viewport(x, bottom, width, height, density, guiPerUnit, HudTransform.IDENTITY, mirrored);
        }

        Viewport fit(int limit) {
            return fit(limit, 0F);
        }

        Viewport fit(int limit, float newestQuoteHeight) {
            float minHeight = minPlayerHeight(FontManager.messageFont(UiTokens.FONT_BODY), MessageGeometry.avatarInset());
            float needed = Math.max(minHeight + newestQuoteHeight, limit * minHeight + (limit - 1) * UiTokens.LIST_GAP);
            // Keep a stable scale as messages arrive, with a floor for very small windows.
            float scale = Math.max(MIN_FIT_SCALE, Math.min(1F, height / (needed + .1F)));
            return scale >= 1F ? this : new Viewport(x / scale, bottom / scale, width / scale, height / scale,
                    density * scale, guiPerUnit * scale, transform, mirrored);
        }
    }

    private record Measured(ChatMessage message, List<RichLine> name, List<RichLine> body, Font bodyFont,
                            float lineHeight, float width, float bubbleHeight, float nameWidth,
                            boolean hasItems, boolean animatedText, boolean animatedName, ImageCode.Meta image, boolean imagePlaceholder, List<RichLine> quote, float quoteWidth,
                            float quoteHeight, String repeatLabel, float repeatLane, CompactCardPaint.Content card, Object[] inkKeys) {
        Object inkKey(ChatBubble.Group group) {
            int index = group.ordinal();
            if (inkKeys[index] == null) inkKeys[index] = new Object();
            return inkKeys[index];
        }
    }
    private record Placed(Measured measured, boolean showSender, float thumbnailWidth, float thumbnailHeight,
                          float height, ChatBubble.Group group) {
        float nameBand() {
            return showSender ? UiTokens.NAME_BAND : 0F;
        }

        float staticWidth() {
            return Math.max(showSender ? measured.nameWidth() : 0F, Math.max(measured.width(), measured.quoteWidth()));
        }
    }
    private static final ChatHudHistory.Merger<ChatMessage> REPEATS =
            new ChatHudHistory.Merger<>(MessageMerge::canMergeForDisplay, MessageMerge::mergeForDisplay);
    private static final int DEFAULT_NAME_INK = 0xFFFFFFFF;
    private static final io.github.humbleui.skija.ImageFilter NAME_SHADOW =
            io.github.humbleui.skija.ImageFilter.makeDropShadowOnly(0F, 1F, 1.5F, 1.5F, 0xA0000000);
    private static final io.github.humbleui.skija.ImageFilter BALANCED_NAME_SHADOW =
            io.github.humbleui.skija.ImageFilter.makeDropShadowOnly(0F, 1F, 1.0F, 1.0F, 0xA0000000);

    private record Ink(AtomChatConfig.BubbleStyle shape, int own, int other, int ownText, int otherText,
                       int capsule, int capsuleText, int accent, float capsuleRadius, boolean shadow,
                       io.github.humbleui.skija.ImageFilter nameFilter) {
        Ink(AtomChatConfig config) {
            this(config.effectiveBubbleStyle(), config.ownBubbleColor, config.otherBubbleColor,
                    config.bubbleTextColor, config.otherBubbleTextColor,
                    config.effectiveSecondaryCapsuleBg(), config.secondaryCapsuleText, config.accentColor,
                    UiTokens.radius(10, AtomChatAppearance.theme()), !config.performanceModeEnabled(),
                    switch (config.graphicsQuality) {
                        case ULTRA -> NAME_SHADOW;
                        case BALANCED -> BALANCED_NAME_SHADOW;
                        case PERFORMANCE -> null;
                    });
        }

        int fill(boolean own) {
            return own ? own() : other();
        }

        int text(boolean own) {
            return own ? ownText() : otherText();
        }
    }

    private final IdentityHashMap<ChatMessage, Measured> layouts = new IdentityHashMap<>();
    private final ChatHudRasterCache rasterInk = new ChatHudRasterCache(32);
    private final ChatHudRasterCache captionInk = new ChatHudRasterCache(32);
    private final MessageNameShadow nameShadow = new MessageNameShadow(32);
    private final List<ChatMessage> recent = new ArrayList<>(AtomChatConfig.CHAT_HUD_MAX_MESSAGES);
    private final List<ChatMessage> arranged = new ArrayList<>(AtomChatConfig.CHAT_HUD_MAX_MESSAGES);
    private final List<ChatHudMotion.Row<Placed>> visibleRows = new ArrayList<>(AtomChatConfig.CHAT_HUD_MAX_MESSAGES);
    private final List<Measured> measuredRows = new ArrayList<>(AtomChatConfig.CHAT_HUD_MAX_MESSAGES);
    private final boolean[] continuations = new boolean[AtomChatConfig.CHAT_HUD_MAX_MESSAGES];
    private final ChatHudMotion<Placed> motion = new ChatHudMotion<>();
    private final SkiaGraphics graphics = new SkiaGraphics();
    private final ChatHudRasterCache.SurfaceFactory gpuInk = graphics::createInkSurface;
    private final BiFunction<String, Boolean, MessageImage> visibleImage;
    private WeakReference<Object> world;
    private Viewport lastViewport;
    private Viewport unfittedViewport;
    private Viewport fittedViewport;
    private int unfittedLimit;
    private Font fittedBodyFont;
    private float fittedAvatarInset, fittedListGap, fittedNewestQuoteHeight;
    private Font layoutBodyFont, layoutNameFont, layoutCapsuleFont;
    private long messageRevision = -1L;
    private long fontEpoch = -1L;
    private long cardStateRevision = -1L, compactRendererRevision = -1L;
    private float layoutWidth;
    private float markdownViewportHeight;
    private boolean lastMarkdownMode;
    private float layoutAvatarInset;
    private float inlineItemGap;
    private String layoutOwnName, layoutUnknownName, layoutImageLabel;
    private int lastLimit;
    private boolean lastAnimationEnabled, lastImagesEnabled;
    private GraphicsQuality lastQuality;
    private boolean lastShareCardsEnabled;
    private boolean lastCompact;
    private int lastTimestampInterval;
    private boolean departingRows;
    private Ink lastInk;
    private AppearanceUi.Resolved lastAppearance;
    private float lastInkDensity;
    private long lastInkGeneration;
    private boolean hasFrame;
    private boolean hasSelection;
    private boolean panelFrame;
    private boolean paintingStarted;
    private boolean failed;

    public ChatHudRenderer() {
        this((url, visible) -> ImageLoader.get().getHudMessageImage(url, visible));
    }

    ChatHudRenderer(BiFunction<String, Boolean, MessageImage> visibleImage) {
        this.visibleImage = visibleImage;
    }

    public void clear() {
        world = null;
        layouts.clear();
        suspend();
    }

    public boolean renderAvailable() {
        return !failed;
    }

    /** The next visible frame settles existing messages after a hidden or vanilla-only pass. */
    public void suspend() {
        lastEligibleStoreGeneration = -1L;
        if (!hasSelection && !hasFrame) return;
        recent.clear();
        arranged.clear();
        measuredRows.clear();
        visibleRows.clear();
        motion.clear();
        clearRasterInk();
        departingRows = false;
        hasSelection = false;
        hasFrame = false;
        panelFrame = false;
    }

    public <K, C> void select(Object world, ChatHudHistory<K, C, ChatMessage> history, List<K> entries, int limit,
                              Function<K, ChatMessage> fallback, boolean panel) {
        select(world, history, entries, limit, fallback, panel, null, 0);
    }

    public <K, C> void select(Object world, ChatHudHistory<K, C, ChatMessage> history, List<K> entries, int limit,
                              Function<K, ChatMessage> fallback, boolean panel, ToIntFunction<K> receivedTick, int tick) {
        long revision=com.atom.chat.chat.NativeMessageSync.revision();
        if(messageRevision!=revision){clear();messageRevision=revision;}
        if ((this.world == null ? null : this.world.get()) != world) {
            clear();
            if (world != null) this.world = new WeakReference<>(world);
        }
        if (limit == 0) {
            suspend();
            return;
        }
        selectedStoreGeneration = !panel && VulkanRetainedTextHud.available() ? ChatStore.generation() : -1L;
        // Keep the pre-panel selection while it leaves. The first gameplay pass after close
        // takes a fresh selection, including messages received while the panel owned input.
        if (!panel || !hasSelection) {
            if (MessageMerge.antiSpamEnabled()) {
                history.copyRecentMerged(entries, limit, fallback, receivedTick, tick, recent, REPEATS, ChatHudRenderer::visibleCardOnHud);
            } else {
                history.copyRecent(entries, limit, fallback, receivedTick, tick, recent, ChatHudRenderer::visibleCardOnHud);
            }
            hasSelection = true;
        }
        panelFrame = panel;
        if (panel) hasFrame = false;
    }

    private static boolean visibleCardOnHud(ChatMessage message) {
        return !AtomChatConfig.get().shareCardsEnabled || !CardRenderRegistry.panelOnly(message.getCard());
    }

    /** Reject known changes during extraction. The painter still proves the exact same-frame stamp. */
    public boolean mayReserveRetainedText(Viewport viewport, AtomChatConfig config, int limit, int opacity,
                                          float visibility, boolean animationEnabled) {
        return lastEligibleStoreGeneration != -1L && lastEligibleStoreGeneration == selectedStoreGeneration
                && selectedStoreGeneration == ChatStore.generation() && acceptsTextPose(viewport, config, opacity, visibility)
                && hasFrame && viewport.equals(unfittedViewport) && limit == lastLimit
                && animationEnabled == lastAnimationEnabled && config.graphicsQuality == lastQuality
                && config.shareCardsEnabled == lastShareCardsEnabled && config.imageMessagesEnabled == lastImagesEnabled
                && config.compactMessagesEnabled == lastCompact && config.timestampIntervalMinutes == lastTimestampInterval
                && UiTokens.LIST_GAP == fittedListGap && UiTokens.INLINE_ITEM_GAP == inlineItemGap
                && fontEpoch == NativeFontRenderer.epoch() && fittedAvatarInset == MessageGeometry.avatarInset()
                && sameSelection(recent, limit);
    }

    private boolean acceptsTextPose(Viewport viewport, AtomChatConfig config, int opacity, float visibility) {
        return !panelFrame && opacity == 255 && visibility == 1F && viewport != null && !viewport.mirrored()
                && HudTransform.IDENTITY.equals(viewport.transform()) && !config.markdownMode && !config.chatHudTimedExit
                && !OverlayUi.extended(OverlayUi.Surface.CHAT);
    }

    /** The bridge targets Minecraft's main framebuffer. Leave cached or clipped passes to vanilla. */
    public boolean render(Viewport viewport, UUID ownUuid, String ownName, String unknownName, String imageLabel,
                          int mainFramebuffer, Runnable flush, Consumer<SkiaGraphics> prepareIcons,
                          int limit, int opacity, float visibility, boolean animationEnabled, long now) {
        return render(viewport, ownUuid, ownName, unknownName, imageLabel,
                () -> GL11C.glGetInteger(GL30C.GL_DRAW_FRAMEBUFFER_BINDING) == mainFramebuffer
                        && !GL11C.glIsEnabled(GL11C.GL_SCISSOR_TEST),
                flush, prepareIcons, limit, opacity, visibility, animationEnabled, now);
    }

    public boolean render(Viewport viewport, UUID ownUuid, String ownName, String unknownName, String imageLabel,
                          java.util.function.BooleanSupplier onMainTarget, Runnable flush, Consumer<SkiaGraphics> prepareIcons,
                          int limit, int opacity, float visibility, boolean animationEnabled, long now) {
        return render(viewport, ownUuid, ownName, unknownName, imageLabel, onMainTarget, flush, prepareIcons,
                limit, opacity, visibility, animationEnabled, now, false, null);
    }

    public boolean render(Viewport viewport, UUID ownUuid, String ownName, String unknownName, String imageLabel,
                          java.util.function.BooleanSupplier onMainTarget, Runnable flush, Consumer<SkiaGraphics> prepareIcons,
                          int limit, int opacity, float visibility, boolean animationEnabled, long now,
                          boolean vulkan, RetainedInkAccess retention) {
        var lastPaint = lastTextPaint;
        lastTextPaint = null;
        lastEligibleStoreGeneration = -1L;
        if (visibility <= 0F || limit == 0) {
            hasFrame = false;
            return true;
        }
        if (failed || viewport == null || viewport.width() <= 0 || viewport.bottom() <= 0) return false;
        if (recent.isEmpty() && visibleRows.isEmpty() && !departingRows) {
            hasFrame = true;
            lastLimit = limit;
            return true;
        }
        paintingStarted = false;
        try {
            if (!onMainTarget.getAsBoolean()) return false;
            Viewport fittedViewport = fittedViewport(viewport.local(), limit);
            var config = AtomChatConfig.get();
            NativeFontRenderer.beginFrame();
            prepareRows(recent, fittedViewport, ownName, unknownName, imageLabel, config, limit, animationEnabled, now);
            if (visibleRows.isEmpty() && !departingRows) return recent.isEmpty();
            boolean eligibleText = (selectedStoreGeneration != -1L || OBSERVE_RETAINED_TEXT || retention != null)
                    && vulkan
                    && !departingRows && acceptsTextPose(viewport, config, opacity, visibility) && onlySettledSystemInk(now);
            boolean observeText = eligibleText && (OBSERVE_RETAINED_TEXT || retention != null);
            boolean flushed = false;
            if (retention != null && observeText) {
                prepareInk(config, fittedViewport, lastInkGeneration);
                var expected = expectedTextPaint(lastPaint, fittedViewport, now);
                flush.run();
                flushed = true;
                if (retention.reuse(expected)) {
                    lastTextPaint = expected;
                    paintingStarted = true;
                    NativeFontRenderer.endFrame();
                    lastEligibleStoreGeneration = selectedStoreGeneration;
                    return true;
                }
            }
            boolean prepare = hasInlineItems();
            for(var row:visibleRows)requestFonts(row.content().measured());
            if(departingRows)for(var row:motion.rows())if(row.departing())requestFonts(row.content().measured());
            if (!flushed) flush.run();
            graphics.draw(() -> {
                NativeFontRenderer.prepare();
                if (prepare) prepareIcons.accept(graphics);
            }, fittedViewport.density(), (canvas, ignored) -> {
                paintingStarted = true;
                prepareInk(config, fittedViewport, graphics.inkGeneration());
                if (OverlayUi.extended(OverlayUi.Surface.CHAT)) {
                    int save = canvas.save();
                    try {
                        viewport.transform().apply(canvas, 1F / fittedViewport.guiPerUnit());
                        OverlayUi.paint(OverlayUi.Surface.CHAT, canvas,
                                new com.atom.chat.ui.UiLayout.Rect(fittedViewport.x(),
                                        Math.max(0F, fittedViewport.bottom() - fittedViewport.height()),
                                        fittedViewport.width(), fittedViewport.height()),
                                () -> paintRows(canvas, fittedViewport, HudTransform.IDENTITY, ownUuid, ownName,
                                        unknownName, opacity, visibility, now, gpuInk));
                    } finally {
                        canvas.restoreToCount(save);
                    }
                } else {
                    lastTextPaint = paintRows(canvas, fittedViewport, viewport.transform(), ownUuid, ownName, unknownName,
                            opacity, visibility, now, gpuInk, observeText);
                    if (retention != null && lastTextPaint != null) retention.record(lastTextPaint);
                }
            });
            if (eligibleText && paintingStarted && (!observeText || lastTextPaint != null)) {
                lastEligibleStoreGeneration = selectedStoreGeneration;
            }
        } catch (RuntimeException | LinkageError error) {
            lastTextPaint = null;
            failed = true;
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("render",
                    "Chat HUD painter failed, falling back to vanilla"), error);
        }
        // If painting already started, avoid a duplicate vanilla draw in this frame.
        return paintingStarted;
    }

    void paint(Canvas canvas, List<ChatMessage> messages, Viewport viewport, UUID ownUuid, String ownName,
               String unknownName, AtomChatConfig config, int limit, int opacity, float visibility,
               boolean animationEnabled, long now) {
        paint(canvas, messages, viewport, ownUuid, ownName, unknownName, config, limit, opacity, visibility,
                animationEnabled, now, null, 0L);
    }

    void paint(Canvas canvas, List<ChatMessage> messages, Viewport viewport, UUID ownUuid, String ownName,
               String unknownName, AtomChatConfig config, int limit, int opacity, float visibility,
               boolean animationEnabled, long now, ChatHudRasterCache.SurfaceFactory inkSurface, long generation) {
        Viewport local = viewport.local();
        prepareRows(messages, local, ownName, unknownName, "[Image]", config, limit, animationEnabled, now);
        prepareInk(config, local, generation);
        paintRows(canvas, local, viewport.transform(), ownUuid, ownName, unknownName, opacity, visibility, now, inkSurface);
    }

    private Viewport fittedViewport(Viewport viewport, int limit) {
        Font font = FontManager.messageFont(UiTokens.FONT_BODY);
        float avatarInset = MessageGeometry.avatarInset();
        float newestQuoteHeight = recent.isEmpty() ? 0F : quoteHeight(recent.get(0));
        if (!viewport.equals(unfittedViewport) || limit != unfittedLimit || font != fittedBodyFont
                || avatarInset != fittedAvatarInset || UiTokens.LIST_GAP != fittedListGap
                || newestQuoteHeight != fittedNewestQuoteHeight) {
            unfittedViewport = viewport;
            unfittedLimit = limit;
            fittedBodyFont = font;
            fittedAvatarInset = avatarInset;
            fittedListGap = UiTokens.LIST_GAP;
            fittedNewestQuoteHeight = newestQuoteHeight;
            fittedViewport = viewport.fit(limit, newestQuoteHeight);
        }
        return fittedViewport;
    }

    private void prepareRows(List<ChatMessage> messages, Viewport viewport, String ownName, String unknownName,
                             String imageLabel, AtomChatConfig config, int limit, boolean animationEnabled, long now) {
        boolean qualityChanged = config.graphicsQuality != lastQuality;
        if (qualityChanged) clearRasterInk();
        if (qualityChanged && config.performanceModeEnabled()) {
            motion.clear();
            departingRows = false;
        } else if (departingRows) {
            departingRows = motion.retire(now);
        }
        if (limit == 0) {
            visibleRows.clear();
            arranged.clear();
            measuredRows.clear();
            motion.clear();
            departingRows = false;
            hasFrame = false;
            return;
        }
        Font nameFont = FontManager.font(UiTokens.FONT_NAME);
        Font bodyFont = FontManager.messageFont(UiTokens.FONT_BODY);
        Font capsuleFont = FontManager.messageFont(UiTokens.FONT_QUOTE);
        float avatarInset = MessageGeometry.avatarInset();
        long currentFontEpoch = NativeFontRenderer.epoch();
        long currentCardState = CardStateStore.revision();
        long currentCompactRenderer = CardRenderRegistry.hudRevision();
        float availableHeight = Math.min(viewport.height(), viewport.bottom());
        boolean markdown = config.markdownMode;
        boolean invalidateLayout = markdown != lastMarkdownMode || (markdown && markdownViewportHeight != availableHeight)
                || currentCardState != cardStateRevision || currentCompactRenderer != compactRendererRevision
                || lastShareCardsEnabled != config.shareCardsEnabled || lastImagesEnabled != config.imageMessagesEnabled
                || fontEpoch != currentFontEpoch || layoutWidth != viewport.width() || layoutBodyFont != bodyFont
                || layoutNameFont != nameFont || layoutCapsuleFont != capsuleFont || inlineItemGap != UiTokens.INLINE_ITEM_GAP
                || layoutAvatarInset != avatarInset || !Objects.equals(layoutOwnName, ownName)
                || !Objects.equals(layoutUnknownName, unknownName) || !Objects.equals(layoutImageLabel, imageLabel);
        if (invalidateLayout) {
            layouts.clear();
            fontEpoch = currentFontEpoch;
            cardStateRevision = currentCardState;
            compactRendererRevision = currentCompactRenderer;
            clearRasterInk();
            layoutBodyFont = bodyFont;
            layoutNameFont = nameFont;
            layoutCapsuleFont = capsuleFont;
            layoutWidth = viewport.width();
            markdownViewportHeight = availableHeight;
            lastMarkdownMode = markdown;
            layoutAvatarInset = avatarInset;
            inlineItemGap = UiTokens.INLINE_ITEM_GAP;
            layoutOwnName = ownName;
            layoutUnknownName = unknownName;
            layoutImageLabel = imageLabel;
        }
        boolean sameGeometry = viewport.equals(lastViewport) && limit == lastLimit && !invalidateLayout && !qualityChanged
                && lastShareCardsEnabled == config.shareCardsEnabled
                && lastCompact == config.compactMessagesEnabled && lastTimestampInterval == config.timestampIntervalMinutes;
        // Keep an in-progress row animation behind the panel's group slide.
        if (panelFrame && sameGeometry && (!visibleRows.isEmpty() || departingRows)) return;
        if (hasFrame && sameGeometry && animationEnabled == lastAnimationEnabled && sameSelection(messages, limit)) return;
        ChatMessage newest = messages.isEmpty() ? null : messages.get(0);
        ChatMessage previous = arranged.isEmpty() ? null : arranged.get(0);
        // Geometry/font changes settle the stack, so departures cannot keep old text resources.
        boolean animate = hasFrame && animationEnabled && limit == lastLimit && (previous == null || sameGeometry);
        boolean arriving = newest != null && (previous == null || newest.getId() != previous.getId());
        motion.begin(now, animate, arriving);
        visibleRows.clear();
        float avatarLane = avatarInset + UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP;
        float minPlayerHeight = minPlayerHeight(bodyFont, avatarInset);
        float bottom = viewport.bottom();
        float top = Math.max(0F, bottom - viewport.height());
        measuredRows.clear();
        float minimumPile = 0F;
        for (int i = 0; i < messages.size() && i < limit; i++) {
            ChatMessage message = messages.get(i);
            if (config.shareCardsEnabled && CardRenderRegistry.panelOnly(message.getCard())) continue;
            boolean system = message.isSystem();
            float maxBubbleWidth = viewport.width() - (system ? 0F : avatarLane);
            if (maxBubbleWidth <= 0F) break;
            Measured candidate = layout(message, system ? capsuleFont : bodyFont, nameFont,
                    ownName, unknownName, imageLabel, system ? UiTokens.SYSTEM_BUBBLE_PAD_Y : UiTokens.BUBBLE_PAD_Y, maxBubbleWidth,
                    config.shareCardsEnabled, config.imageMessagesEnabled, markdown, availableHeight);
            float next = minimumPile + minimumHeight(candidate, false, minPlayerHeight);
            boolean grouped = false;
            if (!measuredRows.isEmpty()) {
                Measured newer = measuredRows.get(measuredRows.size() - 1);
                grouped = config.compactMessagesEnabled
                        && MessageGrouping.continues(message, newer.message(), config.timestampIntervalMinutes);
                next += rowGap(grouped) + minimumHeight(newer, grouped, minPlayerHeight)
                        - minimumHeight(newer, false, minPlayerHeight);
            }
            if (next > bottom - top) break;
            int rowIndex = measuredRows.size();
            if (rowIndex > 0) continuations[rowIndex - 1] = grouped;
            continuations[rowIndex] = false; // The oldest visible row owns the sender band.
            measuredRows.add(candidate);
            minimumPile = next;
        }
        int count = measuredRows.size();
        for (int i = 0; i < count; i++) {
            Measured row = measuredRows.get(i);
            ChatMessage message = row.message();
            boolean grouped = continuations[i];
            boolean showSender = !grouped && !message.isSystem();
            float gap = i + 1 < count ? rowGap(grouped) : 0F;
            float minHeight = minimumHeight(row, grouped, minPlayerHeight);
            minimumPile -= minHeight + gap;
            float available = bottom - top - gap - Math.max(0F, minimumPile);
            float band = showSender ? UiTokens.NAME_BAND : 0F;
            float thumbnailWidth = 0F;
            float thumbnailHeight = 0F;
            if (row.image() != null && config.imageMessagesEnabled) {
                thumbnailWidth = Math.min(UiTokens.IMAGE_MAX_W,
                        Math.max(1F, viewport.width() - avatarLane - row.repeatLane()));
                thumbnailHeight = Math.max(1F, Math.min(2F * minPlayerHeight, available - row.quoteHeight()) - band);
                if (row.image().width() > 0 && row.image().height() > 0) {
                    thumbnailHeight = Math.min(thumbnailHeight, thumbnailWidth * row.image().height() / row.image().width());
                }
            }
            float rowHeight = Math.max(minHeight, band + row.quoteHeight() + thumbnailHeight);
            float rowTop = bottom - rowHeight;
            float entryX = message.isSystem() ? 0F : message.isOwn() ? UiTokens.MESSAGE_SLIDE : -UiTokens.MESSAGE_SLIDE;
            var group = ChatBubble.Group.of(grouped, i > 0 && continuations[i - 1]);
            visibleRows.add(motion.place(message.getId(), new Placed(row, showSender, thumbnailWidth, thumbnailHeight, rowHeight, group),
                    rowTop, entryX));
            bottom = rowTop - gap;
        }
        motion.finish();
        departingRows = motion.retire(now);
        arranged.clear();
        for (int i = 0; i < messages.size() && i < limit; i++) arranged.add(messages.get(i));
        lastViewport = viewport;
        lastLimit = limit;
        lastImagesEnabled = config.imageMessagesEnabled;
        lastShareCardsEnabled = config.shareCardsEnabled;
        lastCompact = config.compactMessagesEnabled;
        lastTimestampInterval = config.timestampIntervalMinutes;
        lastAnimationEnabled = animationEnabled;
        lastQuality = config.graphicsQuality;
        hasFrame = true;
    }

    private boolean sameSelection(List<ChatMessage> messages, int limit) {
        if (arranged.size() != Math.min(messages.size(), limit)) return false;
        for (int i = 0; i < arranged.size(); i++) {
            if (arranged.get(i) != messages.get(i)) return false;
        }
        return true;
    }

    private static float rowGap(boolean grouped) {
        return grouped ? MessageGeometry.groupedGap() : UiTokens.LIST_GAP;
    }

    private static float minimumHeight(Measured row, boolean grouped, float minPlayerHeight) {
        float height = row.bubbleHeight();
        if (!grouped && !row.message().isSystem()) {
            height = Math.max(minPlayerHeight, height + UiTokens.NAME_BAND);
        }
        return height + row.quoteHeight();
    }

    private static float minPlayerHeight(Font bodyFont, float avatarInset) {
        return Math.max(avatarInset * 2F + UiTokens.AVATAR_SIZE,
                UiTokens.NAME_BAND + UiTokens.BUBBLE_PAD_Y + SkiaFontRenderer.getHeight(bodyFont));
    }

    private static float quoteHeight(ChatMessage message) {
        return message.isSystem() || message.getQuoteName() == null ? 0F : UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP;
    }

    private Measured layout(ChatMessage message, Font font, Font nameFont, String ownName, String unknownName,
                            String imageLabel, float padY, float maxBubbleWidth, boolean shareCardsEnabled, boolean imagesEnabled,
                            boolean markdown, float availableHeight) {
        Measured cached = layouts.get(message);
        if (cached != null) return cached;
        RichText projected = MessagePaint.markdownBody(message, markdown);
        boolean formatted = projected != message.getContentRich();
        RichText body = MessagePaint.body(message, projected);
        String content = message.getContentRich().getString();
        ImageCode.Meta image = null;
        boolean imagePlaceholder = !message.isSystem() && ImageCode.contains(content);
        CompactCardPaint.Content card = null;
        if (message.hasCard() && shareCardsEnabled) {
            card = CompactCardPaint.of(message.getCard(), imagesEnabled);
            body = RichText.literal(CompactCardPaint.label(card));
            imagePlaceholder = false;
        } else if (message.isSystem()) {
            var ranges = ImageCode.ranges(content);
            for (int i = ranges.size() - 1; i >= 0; i--) {
                int[] range = ranges.get(i);
                body = body.splice(range[0], range[1], RichText.literal(imageLabel));
            }
        } else if (imagePlaceholder) {
            // Inspect the reply body separately from the quoted content.
            image = ImageCode.parse(content);
            body = RichText.literal(imageLabel);
        }
        RichText name = message.getSenderRich();
        if (!message.isSystem() && name.isEmpty()) {
            name = message.isOwn() ? OwnIdentity.displayNameRich() : RichText.literal(senderName(message, ownName, unknownName));
        }
        name = MessagePaint.name(name);
        String repeatLabel = message.getDuplicateCount() > 1 ? "x" + message.getDuplicateCount() : null;
        float repeatLane = repeatLabel == null ? 0F
                : UiTokens.INLINE_ITEM_GAP + SkiaFontRenderer.getStringWidth(nameFont, repeatLabel);
        maxBubbleWidth = Math.max(1F, maxBubbleWidth - repeatLane);
        float textInset = CompactCardPaint.textInset(card, maxBubbleWidth);
        float textWidth = Math.max(1F, maxBubbleWidth - textInset - UiTokens.BUBBLE_PAD);
        float lineHeight = SkiaFontRenderer.getHeight(font);
        var live = message.liveBody();
        boolean customBody = live != null && live.customDraw();
        List<RichLine> lines = customBody ? List.of() : formatted
                ? MessagePaint.hudMarkdownLines(body, font, textWidth,
                        availableHeight - (message.isSystem() ? 0F : UiTokens.NAME_BAND) - quoteHeight(message) - padY, lineHeight)
                : MessagePaint.hudLine(body, font, textWidth);
        List<RichLine> caption = MessagePaint.hudLine(name, nameFont, textWidth);
        float bodyWidth = customBody ? live.width(lineHeight) : 0F;
        boolean hasBodyItems = false;
        for (var line : lines) {
            bodyWidth = Math.max(bodyWidth, RichTextRenderer.width(font, line));
            hasBodyItems |= line.parts().stream().anyMatch(part -> part.isItem());
        }
        float nameWidth = caption.isEmpty() ? 0F : RichTextRenderer.width(nameFont, caption.get(0));
        float bubbleWidth = Math.min(maxBubbleWidth, Math.max(UiTokens.BUBBLE_MIN_W, bodyWidth + textInset + UiTokens.BUBBLE_PAD));
        float bubbleHeight = lineHeight * Math.max(1, lines.size()) + padY;
        if (card != null) {
            if (CompactCardPaint.showsNativeItem(card, maxBubbleWidth)) {
                bubbleWidth = Math.min(maxBubbleWidth, Math.max(bubbleWidth, textInset + UiTokens.BUBBLE_PAD * 2));
            }
            var size = CompactCardPaint.measure(card, maxBubbleWidth, bubbleWidth,
                    CompactCardPaint.fallbackHeight(card, bubbleWidth, bubbleHeight));
            bubbleWidth = size.width();
            bubbleHeight = size.height();
            if (!size.custom() && card.renderer() != null) card = card.generic();
        }
        float quoteHeight = quoteHeight(message);
        boolean hasItems = CompactCardPaint.showsNativeItem(card, bubbleWidth)
                || hasBodyItems;
        hasItems |= !caption.isEmpty() && caption.get(0).parts().stream().anyMatch(part -> part.isItem());
        List<RichLine> quote = List.of();
        float quoteWidth = 0F;
        if (quoteHeight > 0F) {
            RichText text = MessagePaint.richQuote(message);
            if (text == null) {
                String quotedName = message.getQuoteName();
                String prefix = quotedName.startsWith("@") ? "" : "@";
                text = RichText.literal(prefix + quotedName + ": " + Objects.toString(message.getQuoteText(), ""));
            }
            float quotePadding = MessagePaint.quoteTextInset() + UiTokens.QUOTE_PAD_X;
            quote = MessagePaint.hudLine(text, layoutCapsuleFont, Math.max(1F, maxBubbleWidth - quotePadding));
            float quoteTextWidth = quote.isEmpty() ? 0F : RichTextRenderer.width(layoutCapsuleFont, quote.get(0));
            quoteWidth = Math.min(maxBubbleWidth, quoteTextWidth + quotePadding);
            hasItems |= !quote.isEmpty() && quote.get(0).parts().stream().anyMatch(part -> part.isItem());
        }
        var result = new Measured(message, caption, lines, font, lineHeight, bubbleWidth, bubbleHeight,
                nameWidth, hasItems,
                customBody || RichTextRenderer.hasObfuscated(lines) || RichTextRenderer.hasObfuscated(caption) || RichTextRenderer.hasObfuscated(quote)
                        || NativeFontRenderer.hasNative(lines) || NativeFontRenderer.hasNative(caption) || NativeFontRenderer.hasNative(quote),
                RichTextRenderer.hasObfuscated(caption) || NativeFontRenderer.hasNative(caption), image, imagePlaceholder,
                quote, quoteWidth, quoteHeight, repeatLabel, repeatLane, card, new Object[ChatBubble.Group.values().length]);
        if (layouts.size() >= MAX_LAYOUTS) layouts.clear();
        layouts.put(message, result);
        return result;
    }

    private static void requestFonts(Measured row) {
        if (RenderBatching.enabled() && !row.animatedText()) return;
        NativeFontRenderer.requestLines(row.body());
        NativeFontRenderer.requestLines(row.name());
        NativeFontRenderer.requestLines(row.quote());
    }

    private void prepareInk(AtomChatConfig config, Viewport viewport, long generation) {
        var ink = new Ink(config);
        var appearance = ChatAppearance.current(config);
        if (!ink.equals(lastInk) || appearance != lastAppearance || lastInkDensity != viewport.density()
                || lastInkGeneration != generation) {
            clearRasterInk();
            lastInk = ink;
            lastAppearance = appearance;
            lastInkDensity = viewport.density();
            lastInkGeneration = generation;
        }
    }

    private void clearRasterInk() {
        rasterInk.clear();
        captionInk.clear();
        nameShadow.clear();
    }

    private boolean hasInlineItems() {
        for (var row : visibleRows) {
            if (row.content().measured().hasItems()) return true;
        }
        if (departingRows) {
            for (var row : motion.rows()) {
                if (row.departing() && row.content().measured().hasItems()) return true;
            }
        }
        return false;
    }

    /** The exact last row draws recorded by this producer, before any export or reuse. */
    ChatHudRetainedStamp lastTextPaint() { return lastTextPaint; }

    private boolean onlySettledSystemInk(long now) {
        if (visibleRows.isEmpty()) return false;
        for (var row : visibleRows) {
            var placed = row.content();
            var ink = placed.measured();
            var traits = new ChatHudRetainedStamp.RowTraits(ink.message().isSystem(),
                    row.settled(now) && !row.departing(), row.alpha(now) == 1F, placed.showSender(),
                    ink.image() != null || ink.imagePlaceholder() || ink.card() != null
                            || ink.hasItems() || placed.thumbnailHeight() > 0F,
                    ink.animatedText() || ink.animatedName(), !ink.quote().isEmpty() || ink.repeatLabel() != null);
            if (!traits.eligible()) return false;
        }
        return true;
    }

    private ChatHudRetainedStamp expectedTextPaint(ChatHudRetainedStamp prior, Viewport viewport, long now) {
        if (prior == null) return null;
        var clip = chatClip(viewport);
        var grid = new ChatHudRasterCache.PixelGrid(viewport.density(), 0, 0);
        // The owned full-frame surface starts unclipped. The same logical clip
        // and density are compared before reusing its observed device clip.
        var builder = new ChatHudRetainedStamp.Builder(grid.density(), stampBounds(clip), prior.deviceClip(), visibleRows.size());
        for (int i = visibleRows.size() - 1; i >= 0; i--) {
            var row = visibleRows.get(i);
            var placed = row.content();
            var measured = placed.measured();
            float x = viewport.x() + row.xOffset(now);
            var ink = rasterInk.existingAlignedInk(measured.inkKey(placed.group()), x, row.y(now), grid);
            if (ink == null) return null;
            var destination = ink.destination();
            builder.drawn(ink.version(), destination.getLeft(), destination.getTop(),
                    destination.getRight(), destination.getBottom());
        }
        var expected = builder.finish();
        return prior.equals(expected) ? expected : null;
    }

    private static Rect chatClip(Viewport viewport) {
        float top = Math.max(0F, viewport.bottom() - viewport.height());
        float pad = HudShadow.PAD;
        return Rect.makeLTRB(0F, Math.max(0F, top - pad),
                viewport.x() + viewport.width() + UiTokens.MESSAGE_SLIDE + pad, viewport.bottom() + pad);
    }

    private static ChatHudRetainedStamp.Bounds stampBounds(Rect clip) {
        return new ChatHudRetainedStamp.Bounds(clip.getLeft(), clip.getTop(), clip.getRight(), clip.getBottom());
    }

    private void paintRows(Canvas canvas, Viewport viewport, HudTransform transform, UUID ownUuid, String ownName, String unknownName,
                           int opacity, float visibility, long now, ChatHudRasterCache.SurfaceFactory inkSurface) {
        paintRows(canvas, viewport, transform, ownUuid, ownName, unknownName, opacity, visibility, now, inkSurface, false);
    }

    private ChatHudRetainedStamp paintRows(Canvas canvas, Viewport viewport, HudTransform transform, UUID ownUuid,
                                          String ownName, String unknownName, int opacity, float visibility, long now,
                                          ChatHudRasterCache.SurfaceFactory inkSurface, boolean observeText) {
        if (visibility <= 0F || opacity <= 0 || visibleRows.isEmpty() && !departingRows) return null;
        Rect clip = chatClip(viewport);
        int save = canvas.save();
        try {
            transform.apply(canvas, 1F / viewport.guiPerUnit());
            if (viewport.mirrored()) {
                canvas.translate(2F * viewport.x() + viewport.width(), 0F);
                canvas.scale(-1F, 1F);
            }
            canvas.clipRect(clip);
            if (visibility < 1F) {
                var group = ChatShortcutHint.frame(visibility);
                opacity = Math.round(opacity * group.alpha());
                if (opacity <= 0) return null;
                canvas.translate(group.offsetX() / viewport.guiPerUnit(), 0F);
            }
            var grid = !viewport.mirrored() && visibility >= 1F ? ChatHudRasterCache.PixelGrid.from(canvas, viewport.density()) : null;
            ChatHudRetainedStamp.Builder stamp = null;
            if (observeText && opacity == 255 && grid != null && grid.translateX() == 0F && grid.translateY() == 0F) {
                var deviceClip = canvas.getDeviceClipBounds();
                stamp = new ChatHudRetainedStamp.Builder(grid.density(),
                        stampBounds(clip),
                        new ChatHudRetainedStamp.Bounds(deviceClip._left, deviceClip._top, deviceClip._right, deviceClip._bottom),
                        visibleRows.size());
            }
            ChatHudRasterCache.DrawObserver observer = stamp == null ? null : stamp::drawn;
            if (opacity < 255) {
                Rect bounds = groupInkBounds(viewport, now);
                canvas.clipRect(bounds);
                canvas.saveLayerAlpha(bounds, opacity);
            }
            if (departingRows) {
                for (var row : motion.rows()) {
                    if (row.departing()) {
                        drawRow(canvas, row, viewport, ownUuid, ownName, unknownName, now, null, inkSurface, null);
                    }
                }
            }
            // Keep the new row in front if its entrance briefly intersects the moving stack.
            for (int i = visibleRows.size() - 1; i >= 0; i--) {
                drawRow(canvas, visibleRows.get(i), viewport, ownUuid, ownName, unknownName, now, grid, inkSurface, observer);
            }
            return stamp == null ? null : stamp.finish();
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private Rect groupInkBounds(Viewport viewport, long now) {
        float left = Float.POSITIVE_INFINITY, top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY, bottom = Float.NEGATIVE_INFINITY;
        for (var row : motion.rows()) {
            if (row.content() == null || row.alpha(now) <= 0F) continue;
            float x = viewport.x() + row.xOffset(now);
            float y = row.y(now);
            float width = inkWidth(row.content());
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + width);
            bottom = Math.max(bottom, y + row.content().height());
        }
        float pad = HudShadow.PAD + 1F;
        if (left > right) return Rect.makeWH(0F, 0F);
        return Rect.makeLTRB(left - pad, top - pad, right + pad, bottom + pad);
    }

    private float inkWidth(Placed placed) {
        Measured measured = placed.measured();
        float avatarLane = measured.message().isSystem() ? 0F
                : layoutAvatarInset + UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP;
        float contentWidth = Math.max(measured.width(), placed.thumbnailWidth()) + measured.repeatLane();
        return avatarLane + Math.max(placed.staticWidth(), contentWidth);
    }

    private void drawRow(Canvas canvas, ChatHudMotion.Row<Placed> row, Viewport viewport, UUID ownUuid,
                         String ownName, String unknownName, long now, ChatHudRasterCache.PixelGrid grid,
                         ChatHudRasterCache.SurfaceFactory inkSurface, ChatHudRasterCache.DrawObserver observer) {
        int alpha = (int) (255F * row.alpha(now));
        if (alpha <= 0) return;
        Placed placed = row.content();
        Measured measured = placed.measured();
        ChatMessage message = measured.message();
        float x = viewport.x() + row.xOffset(now);
        float y = row.y(now);
        float avatarInset = layoutAvatarInset;
        boolean mirrored = viewport.mirrored();
        float bubbleX = message.isSystem() ? x : x + avatarInset + UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP;
        boolean fading = alpha < 255;
        float pad = HudShadow.PAD;
        if (fading) canvas.saveLayerAlpha(Rect.makeXYWH(x - pad, y - pad,
                inkWidth(placed) + 2F * pad, placed.height() + 2F * pad), alpha);
        try {
            if (placed.showSender()) {
                boolean own = message.isOwn();
                UUID uuid = own ? ownUuid : message.getSenderUuid();
                String profile = own ? ownName : message.getProfileName();
                if (profile == null || profile.isBlank()) profile = senderName(message, ownName, unknownName);
                if (lastInk.shadow()) {
                    HudShadow.drawAvatar(canvas, RRect.makeXYWH(x + avatarInset, y + avatarInset,
                            UiTokens.AVATAR_SIZE, UiTokens.AVATAR_SIZE, UiTokens.AVATAR_SIZE / 2F));
                }
                MessagePaint.avatar(canvas, message, uuid, profile, x + avatarInset, y + avatarInset,
                        lastAppearance.hudAvatarFrame());
            }
            MessageImage attachment = placed.thumbnailHeight() > 0F
                    ? visibleImage.apply(measured.image().url(), !row.departing()) : null;
            Image image = attachment == null ? null : attachment.image();
            boolean cacheable = grid != null && (measured.card() == null || measured.card().renderer() == null) && row.settled(now) && !measured.hasItems() && !measured.animatedText();
            float repeatX = bubbleX + measured.width();
            float repeatY = y + placed.nameBand() + measured.quoteHeight() + measured.bubbleHeight() / 2F;
            if (image != null) {
                if (!cacheable || !drawStaticInk(canvas, placed, bubbleX, y, grid, inkSurface, true, null)) {
                    drawCaptionAndQuote(canvas, placed, bubbleX, y, viewport.density(), mirrored);
                }
                float scale = Math.min(placed.thumbnailWidth() / image.getWidth(), placed.thumbnailHeight() / image.getHeight());
                float imageY = y + placed.nameBand() + measured.quoteHeight();
                float width = image.getWidth() * scale, height = image.getHeight() * scale;
                drawImageBubble(canvas, attachment, bubbleX, imageY, width, height, message.isOwn(), placed.group(), mirrored);
                repeatX = bubbleX + width;
                repeatY = imageY + height / 2F;
            } else if (!cacheable || !drawStaticInk(canvas, placed, bubbleX, y, grid, inkSurface, false, observer)) {
                drawInk(canvas, placed, bubbleX, y, viewport.density(), mirrored, bubbleX, y);
            }
            if (measured.repeatLabel() != null) {
                float textX = repeatX + UiTokens.INLINE_ITEM_GAP;
                int readable = readableText(canvas, mirrored, textX, measured.repeatLane() - UiTokens.INLINE_ITEM_GAP);
                try {
                    SkiaFontRenderer.drawText(canvas, layoutNameFont, measured.repeatLabel(), textX,
                            SkiaFontRenderer.centerBaselineY(layoutNameFont, repeatY), DEFAULT_NAME_INK, lastInk.shadow());
                } finally {
                    restoreText(canvas, readable);
                }
            }
        } finally {
            if (fading) canvas.restore();
        }
    }

    private void drawImageBubble(Canvas canvas, MessageImage attachment, float x, float y, float width, float height,
                                 boolean own, ChatBubble.Group group, boolean flipImage) {
        boolean shadow = lastInk.shadow() && !attachment.transparent();
        try (var custom = ChatBubble.custom(lastAppearance.hudBubble(), x, y, width, height,
                own, lastInk.fill(own), lastInk.text(own), group)) {
            if (custom != null) {
                if (shadow) custom.drawHudShadow(canvas);
                custom.drawImage(canvas, attachment.image(), flipImage);
                return;
            }
        }
        if (shadow) HudShadow.draw(canvas, ChatBubble.outline(x, y, width, height, lastInk.shape(), false, 1F, group));
        ChatBubble.drawImage(canvas, attachment.image(), x, y, width, height, lastInk.shape(), false, group, flipImage);
    }

    private boolean drawStaticInk(Canvas canvas, Placed placed, float x, float y, ChatHudRasterCache.PixelGrid grid,
                                  ChatHudRasterCache.SurfaceFactory inkSurface, boolean captionOnly,
                                  ChatHudRasterCache.DrawObserver observer) {
        Measured measured = placed.measured();
        Object key = measured.inkKey(placed.group());
        float captionHeight = placed.nameBand() + measured.quoteHeight();
        if (captionOnly) {
            if (captionHeight <= 0F) return true;
            return captionInk.drawAligned(canvas, key, x, y,
                    Math.max(placed.showSender() ? measured.nameWidth() : 0F, measured.quoteWidth()), captionHeight,
                    grid, inkSurface, false, (target, inkX, inkY) -> drawCaptionAndQuote(target, placed, inkX, inkY, 0F, false));
        }
        boolean positionSensitive = lastAppearance.hudBubble() != null
                && !measured.message().isSystem() && measured.card() == null;
        return rasterInk.drawAligned(canvas, key, x, y, placed.staticWidth(), captionHeight + measured.bubbleHeight(),
                grid, inkSurface, positionSensitive,
                (target, inkX, inkY) -> drawInk(target, placed, inkX, inkY, 0F, false, x, y), observer);
    }

    private void drawCaptionAndQuote(Canvas canvas, Placed placed, float x, float y, float liveDensity, boolean mirrored) {
        Measured measured = placed.measured();
        if (placed.showSender()) {
            int readable = readableText(canvas, mirrored, x, measured.nameWidth());
            try {
                drawSender(canvas, measured, x, y, liveDensity);
            } finally {
                restoreText(canvas, readable);
            }
        }
        if (measured.quoteHeight() <= 0F) return;
        float quoteY = y + placed.nameBand();
        if (lastInk.shadow()) {
            HudShadow.draw(canvas, RRect.makeXYWH(x, quoteY, measured.quoteWidth(), UiTokens.QUOTE_HEIGHT, MessagePaint.quoteRadius()));
        }
        MessagePaint.quoteCapsule(canvas, x, quoteY, measured.quoteWidth(), lastInk.capsule(), lastInk.accent());
        float quoteInset = MessagePaint.quoteTextInset();
        drawReadableLines(canvas, layoutCapsuleFont, measured.quote(), x + quoteInset,
                measured.quoteWidth() - 2F * quoteInset,
                quoteY + UiTokens.QUOTE_HEIGHT / 2F, SkiaFontRenderer.getHeight(layoutCapsuleFont),
                lastInk.capsuleText(), TextSurface.CAPSULE.shadowed(), mirrored);
    }

    private void drawSender(Canvas canvas, Measured measured, float x, float y, float liveDensity) {
        float lineHeight = SkiaFontRenderer.getHeight(layoutNameFont);
        float centerY = y + UiTokens.NAME_BAND / 2F;
        if (measured.animatedName()) {
            RichTextRenderer.drawLines(canvas, layoutNameFont, measured.name(), x, centerY,
                    lineHeight, DEFAULT_NAME_INK, null, false, true, lastInk.nameFilter());
            return;
        }
        if (liveDensity > 0F) {
            nameShadow.draw(canvas, layoutNameFont, measured.name(), measured.nameWidth(), x,
                    centerY, lineHeight, liveDensity, lastInk.nameFilter());
        }
        RichTextRenderer.drawLines(canvas, layoutNameFont, measured.name(), x, y + UiTokens.NAME_BAND / 2F,
                lineHeight, DEFAULT_NAME_INK, null, false, liveDensity <= 0F,
                lastInk.nameFilter());
    }

    private void drawInk(Canvas canvas, Placed placed, float x, float y, float liveDensity,
                         boolean mirrored, float hudX, float hudY) {
        Measured measured = placed.measured();
        float height = measured.bubbleHeight();
        if (measured.card() != null) {
            drawCaptionAndQuote(canvas, placed, x, y, liveDensity, mirrored);
            float cardY = y + placed.nameBand() + measured.quoteHeight();
            float width = measured.width();
            int readable = readableText(canvas, mirrored, x, width);
            boolean custom;
            try {
                custom = CompactCardPaint.drawCustom(canvas, measured.card(), x, cardY, width, height);
            } finally {
                restoreText(canvas, readable);
            }
            if (!custom) {
                CompactCardPaint.drawBackground(canvas, measured.card(), x, cardY, width, height,
                        lastInk.capsuleRadius(), lastInk.capsule(), lastInk.capsuleText(), lastInk.shadow(), paintingStarted);
                canvas.save();
                try {
                    canvas.clipRect(Rect.makeXYWH(x, cardY, width, height));
                    float inset = CompactCardPaint.textInset(measured.card(), width);
                    drawReadableLines(canvas, measured.bodyFont(), measured.body(), x + inset,
                            width - inset - UiTokens.BUBBLE_PAD, cardY + height / 2F, measured.lineHeight(),
                            lastInk.capsuleText(), TextSurface.CAPSULE.shadowed(), mirrored);
                } finally {
                    canvas.restore();
                }
            }
        } else if (measured.message().isSystem()) {
            if (lastInk.shadow()) HudShadow.draw(canvas, RRect.makeXYWH(x, y, measured.width(), height, lastInk.capsuleRadius()));
            CornerGeometry.drawRoundedRect(canvas, x, y, measured.width(), height, lastInk.capsuleRadius(), lastInk.capsule());
            drawReadableLines(canvas, measured.bodyFont(), measured.body(), x + UiTokens.BUBBLE_PAD,
                    measured.width() - 2F * UiTokens.BUBBLE_PAD, y + height / 2F, measured.lineHeight(),
                    lastInk.capsuleText(), TextSurface.CAPSULE.shadowed(), mirrored);
        } else {
            boolean own = measured.message().isOwn();
            drawCaptionAndQuote(canvas, placed, x, y, liveDensity, mirrored);
            float bubbleY = y + placed.nameBand() + measured.quoteHeight();
            boolean placeholder = measured.imagePlaceholder();
            int fill = placeholder ? lastInk.capsule() : lastInk.fill(own);
            int text = placeholder ? lastInk.capsuleText() : lastInk.text(own);
            float hudBubbleY = hudY + placed.nameBand() + measured.quoteHeight();
            drawTextBubble(canvas, x, bubbleY, hudX, hudBubbleY, measured.width(), height,
                    own, fill, text, placed.group());
            float left = x + UiTokens.BUBBLE_PAD;
            float inner = Math.max(1F, measured.width() - 2F * UiTokens.BUBBLE_PAD);
            var live = measured.message().liveBody();
            if (live != null && live.customDraw()) {
                int readable = readableText(canvas, mirrored, left, inner);
                try {
                    live.draw(canvas, left, bubbleY, inner, height, text);
                } finally {
                    restoreText(canvas, readable);
                }
            } else {
                drawReadableLines(canvas, measured.bodyFont(), measured.body(), left, inner,
                        bubbleY + height / 2F, measured.lineHeight(), text, placeholder, mirrored);
            }
        }
    }

    private void drawReadableLines(Canvas canvas, Font font, List<RichLine> lines, float x, float width,
                                   float y, float lineHeight, int color, boolean backing, boolean mirrored) {
        int readable = readableText(canvas, mirrored, x, width);
        try {
            RichTextRenderer.drawLines(canvas, font, lines, x, y, lineHeight, color,
                    null, false, backing, capsuleTextShadow());
        } finally {
            restoreText(canvas, readable);
        }
    }

    private static int readableText(Canvas canvas, boolean mirrored, float x, float width) {
        if (!mirrored) return -1;
        int save = canvas.save();
        canvas.translate(2F * x + width, 0F);
        canvas.scale(-1F, 1F);
        return save;
    }

    private static void restoreText(Canvas canvas, int save) {
        if (save >= 0) canvas.restoreToCount(save);
    }

    private void drawTextBubble(Canvas canvas, float x, float y, float hudX, float hudY,
                                float width, float height, boolean own, int fill, int text, ChatBubble.Group group) {
        try (var custom = ChatBubble.custom(lastAppearance.hudBubble(), hudX, hudY, width, height,
                own, fill, text, group)) {
            if (custom != null) {
                int save = canvas.save();
                try {
                    canvas.translate(x - hudX, y - hudY);
                    if (custom.draw(canvas)) {
                        // The exterior shadow can follow the fill, once custom paint has succeeded.
                        if (lastInk.shadow()) custom.drawHudShadow(canvas);
                        return;
                    }
                } finally {
                    canvas.restoreToCount(save);
                }
            }
        }
        if (lastInk.shadow()) {
            HudShadow.draw(canvas, ChatBubble.outline(x, y, width, height, lastInk.shape(), false, 1F, group));
        }
        ChatBubble.draw(canvas, x, y, width, height, lastInk.shape(), false, fill, group);
    }

    private io.github.humbleui.skija.ImageFilter capsuleTextShadow() {
        return lastInk.shadow() ? SkiaFontRenderer.backingShadowFor(lastInk.capsule()) : null;
    }

    private static String senderName(ChatMessage message, String ownName, String unknownName) {
        String name = message.isOwn() ? ownName : message.getSenderName();
        return name == null || name.isBlank() ? unknownName : name;
    }
}
