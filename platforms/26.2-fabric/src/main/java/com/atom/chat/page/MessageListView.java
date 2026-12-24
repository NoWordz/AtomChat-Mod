package com.atom.chat.page;

import com.atom.chat.render.ScrollEdgeFade;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.AtomChat;
import com.atom.chat.api.card.ShareCard;
import com.atom.chat.api.ui.AppearanceUi;
import com.atom.chat.api.ui.AppearanceUi.Resolved;
import com.atom.chat.card.BuiltInCardAdapter;
import com.atom.chat.card.BuiltInCardRenderer;
import com.atom.chat.card.CardHitRegion;
import com.atom.chat.diagnostics.FrameSegments;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.Cicodes;
import com.atom.chat.chat.ImageCode;
import com.atom.chat.chat.MessageGrouping;
import com.atom.chat.ui.MessageGeometry;
import com.atom.chat.chat.OwnIdentity;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.AtomChatConfig.BubbleStyle;
import com.atom.chat.font.FontManager;
import com.atom.chat.image.ImageLoader;
import com.atom.chat.image.MessageImage;
import com.atom.chat.render.ClickableSpan;
import com.atom.chat.render.Easing;
import com.atom.chat.render.ChatAppearance;
import com.atom.chat.render.ChatBubble;
import com.atom.chat.render.ChatBubble.Custom;
import com.atom.chat.render.ChatBubble.Group;
import com.atom.chat.render.HudShadow;
import com.atom.chat.render.MessageNameShadow;
import com.atom.chat.render.MessagePaint;
import com.atom.chat.render.SoftShadow;
import com.atom.chat.render.RichTextRenderer;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.render.TextSurface;
import com.atom.chat.text.RichText;
import com.atom.chat.text.RichTextLayout;
import com.atom.chat.text.RichTextLayout.RichLine;
import com.atom.chat.theme.ThemeService;
import com.atom.chat.ui.Animations;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.ScrollController;
import com.atom.chat.ui.UiMotion;
import com.atom.chat.ui.UiSpring;
import com.atom.lib.design.atomchat.UiTokens;
import static com.atom.lib.design.atomchat.UiTokens.s;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.Path;
import io.github.humbleui.types.Rect;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

/**
 * Message list presentation, split out of AtomChatScreen: rendering, entrance
 * animation, text selection and hit geometry for one conversation. The screen
 * owns the navigation-level scroll controllers and all input-side interaction
 * state; anything the view needs from the screen arrives through {@link Host}.
 */
public final class MessageListView {

    /** Screen-provided answers the view needs while drawing. */
    public interface Host {
        /** Local player uuid: own messages draw the local player's avatar face. */
        UUID ownUuid();

        /** Local player name: own messages fall back to it when the profile name is blank. */
        String ownName();

        /** Display name for a message row (own vs. other resolution stays on the screen). */
        String senderName(ChatMessage message);

        /** Screen-open timestamp: the entrance animation baseline. */
        long openStart();
    }

    public record MessageTextLine(ChatMessage message, int line, String text, float x, float y, float height, RichLine richLine) {
        public boolean contains(double mouseX, double mouseY) {
            if (mouseX < x || mouseY < y || mouseY > y + height) return false;
            var font = FontManager.messageFont(message.isSystem() ? UiTokens.FONT_QUOTE : UiTokens.FONT_BODY);
            return mouseX <= x + RichTextRenderer.width(font, richLine);
        }
    }

    public record MessageHit(ChatMessage message, int index, float x, float y, float maxWidth, float bottom,
                             float avatarX, float avatarY, float avatarSize, float bubbleY, float bubbleX,
                             float bubbleWidth, float bubbleBottom, String imageUrl) {
    }

    private record ImageContour(Path path, float x, float y) {
        boolean contains(MessageHit hit, float mx, float my) {
            // The outline is in paint coordinates, before scrolling and message entrance.
            return path.contains(x + (mx - hit.bubbleX()), y + (my - hit.bubbleY()));
        }
    }

    /** Url → decoded bitmap. Production is the shared cache; tests inject one. */
    @FunctionalInterface
    public interface ImageLookup {
        /**
         * @param visible whether this call may start a download — the message
         *                list's draw is viewport-gated, so it passes true (the
         *                same contract as {@link ImageLoader#get(String, boolean)}).
         */
        MessageImage get(String url, boolean visible);
        default boolean isPending(String url) { return ImageLoader.get().isPending(url); }
    }

    private static final long MESSAGE_ANIM_MS = UiMotion.MESSAGE_MS;
    private static final long ENTRANCE_SETTLE_GUARD_MS = 5000L;

    private final Host host;
    private final ImageLookup images;

    private final List<MessageHit> hits = new ArrayList<>();
    private final Map<Integer, ImageContour> imageContours = new HashMap<>();
    private final List<ClickableSpan> clickableSpans = new ArrayList<>();
    private final List<com.atom.chat.card.CardHitRegion> cardHits = new ArrayList<>();
    private UiLayout.Rect viewport;
    private long pressedCardMessage;
    private com.atom.chat.api.card.ShareCard.CardAction pressedCardAction;

    public void setPressedCard(long message, com.atom.chat.api.card.ShareCard.CardAction action) {
        pressedCardMessage = message;
        pressedCardAction = action;
    }

    /**
     * Wrapped content lines keyed by (message id, wrap width). Measure, draw
     * and drag otherwise re-wrap the whole history every frame. A wrap depends
     * only on the message's immutable content and the available width, so the
     * result is reusable across all three paths; merge copies share the id and
     * never change the text, so entries stay valid until evicted (LRU).
     */
    private static final int LAYOUT_CACHE_MAX = 512;
    private record LayoutKey(ChatMessage message,Font font,int width){
        @Override public boolean equals(Object value){return value instanceof LayoutKey key && message==key.message && font==key.font && width==key.width;}
        @Override public int hashCode(){return 31*(31*System.identityHashCode(message)+System.identityHashCode(font))+width;}
    }
    private final Map<LayoutKey, List<RichLine>> layoutCache =
            new LinkedHashMap<>(128, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<LayoutKey, List<RichLine>> eldest) {
                    return size() > LAYOUT_CACHE_MAX;
                }
            };

    private record QuoteKey(ChatMessage message, Font font, float width, float itemGap) {
        @Override public boolean equals(Object value){return value instanceof QuoteKey key && message==key.message && font==key.font && Float.compare(width,key.width)==0 && Float.compare(itemGap,key.itemGap)==0;}
        @Override public int hashCode(){return 31*(31*(31*System.identityHashCode(message)+System.identityHashCode(font))+Float.hashCode(width))+Float.hashCode(itemGap);}
    }
    private record QuoteLayout(List<RichLine> lines, float width) {}
    private final Map<QuoteKey, QuoteLayout> quoteCache = new LinkedHashMap<>(128, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<QuoteKey, QuoteLayout> eldest) {
            return size() > LAYOUT_CACHE_MAX;
        }
    };

    private QuoteLayout quoteLayout(ChatMessage message, Font font, float width) {
        QuoteKey key = new QuoteKey(message, font, width, UiTokens.INLINE_ITEM_GAP);
        QuoteLayout cached = quoteCache.get(key);
        if (cached != null) return cached;
        RichText rich = MessagePaint.richQuote(message);
        if (rich == null) return null;
        List<RichLine> lines = MessagePaint.oneLine(rich, font, width);
        float textWidth = 0.0F;
        for (RichLine line : lines) textWidth = Math.max(textWidth, RichTextRenderer.width(font, line));
        QuoteLayout result = new QuoteLayout(lines, textWidth);
        quoteCache.put(key, result);
        return result;
    }

    private record NameKey(ChatMessage message, Font font, String fallback, String status, float itemGap) {
        @Override public boolean equals(Object value){return value instanceof NameKey key && message==key.message && font==key.font && java.util.Objects.equals(fallback,key.fallback) && java.util.Objects.equals(status,key.status) && Float.compare(itemGap,key.itemGap)==0;}
        @Override public int hashCode(){int value=31*System.identityHashCode(message)+System.identityHashCode(font);value=31*value+java.util.Objects.hashCode(fallback);value=31*value+java.util.Objects.hashCode(status);return 31*value+Float.hashCode(itemGap);}
    }
    private record NameLayout(List<RichLine> lines, float width) {}
    private final MessageNameShadow nameShadows = new MessageNameShadow(128);
    private final java.util.function.DoubleSupplier shadowDensity;
    private final Map<NameKey, NameLayout> nameCache = new LinkedHashMap<>(128, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<NameKey, NameLayout> eldest) {
            return size() > LAYOUT_CACHE_MAX;
        }
    };

    private NameLayout nameLayout(ChatMessage message, Font font, String fallback, String status) {
        NameKey key = new NameKey(message, font, fallback, status, UiTokens.INLINE_ITEM_GAP);
        NameLayout cached = nameCache.get(key);
        if (cached != null) return cached;
        RichText sender = MessagePaint.displayName(message,fallback,status);
        List<RichLine> lines = RichTextRenderer.wrapFor(sender, font, Float.MAX_VALUE);
        float width = 0.0F;
        for (RichLine line : lines) width = Math.max(width, RichTextRenderer.width(font, line));
        NameLayout result = new NameLayout(lines, width);
        nameCache.put(key, result);
        return result;
    }

    /**
     * Bubble classification keyed by (message id, image-receive switch). The
     * kind runs ImageCode's regex over the raw text, and measure + draw used
     * to re-run it for every message every frame. Content is immutable per id
     * (merge copies share the id), so only the config bit can change the
     * answer; it is part of the key, so a settings toggle reclassifies on the
     * next frame. Same LRU shape as layoutCache.
     */
    private static final int KIND_CACHE_MAX = 512;
    private record KindKey(ChatMessage message,boolean images){}
    private final Map<KindKey, BubbleKind> kindCache =
            new LinkedHashMap<>(128, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<KindKey, BubbleKind> eldest) {
                    return size() > KIND_CACHE_MAX;
                }
            };

    /** Cached {@link #kindOf}; see {@link #kindCache}. */
    private BubbleKind kindOfCached(ChatMessage msg) {
        if (msg.hasCard() && AtomChatConfig.get().shareCardsEnabled) return BubbleKind.CARD;
        var key = new KindKey(msg,AtomChatConfig.get().imageMessagesEnabled);
        BubbleKind cached = kindCache.get(key);
        if (cached != null) {
            return cached;
        }
        BubbleKind kind = kindOf(msg);
        kindCache.put(key, kind);
        return kind;
    }

    private ChatMessage selectionAnchorMessage;
    private ChatMessage selectionFocusMessage;
    private int selectionAnchorLine = -1;
    private int selectionAnchorChar = -1;
    private int selectionFocusLine = -1;
    private int selectionFocusChar = -1;
    private boolean selecting;
    private boolean selectionMoved;
    /** Messages list from the most recent draw; used to order cross-message ranges. */
    private List<ChatMessage> currentMessages = List.of();

    /**
     * First visible row: rows before it are folded behind the "load earlier"
     * button. Kept as a plain index (not a bare list window) so divider and
     * grouping decisions retain chronology, while the folded window head owns
     * its sender band. Revealing earlier rows compensates that band change.
     */
    private int visibleStart;
    /** Screen-space rect of the "load earlier" button drawn last frame; empty when hidden. */
    private float loadEarlierX;
    private float loadEarlierY;
    private float loadEarlierW;
    private float loadEarlierH;
    /** Armed by a click on the button; the host consumes it to reveal one batch. */
    private boolean loadEarlierRequested;
    /** Whether the pointer currently hovers the button (drives its hover wash). */
    private boolean loadEarlierHovered;
    /**
     * Hover wash alpha, eased toward {@link #loadEarlierHovered} rather than
     * switched, so the capsule lights up and fades like the composer keys
     * instead of snapping between two hard states.
     */
    private float loadEarlierHover;
    /** Same bounce spring as every other control; the shape scaled is the capsule. */
    private final com.atom.chat.ui.PressScale loadEarlierScale = com.atom.chat.ui.PressScale.bounce();
    /** Whether the press that armed {@link #loadEarlierRequested} is still held. */
    private boolean loadEarlierHeld;
    /** Last frame's real delta, shared by the per-frame animations in {@link #draw}. */
    private float lastDtMs = 16.0F;

    private final Map<ChatMessage, Long> messageEnterStart = new HashMap<>();
    private final Set<ChatMessage> messageEnterSettled = new HashSet<>();
    private long lastEntrancePrune;

    /** Fade duration of the wash left on a message after a banner jump. */
    private static final long HIGHLIGHT_MS = 1200L;

    /**
     * The clock pill's formatter. Resolved once — {@code ofPattern} builds a
     * formatter tree and a {@code ZoneId} lookup, and the divider painted it
     * fresh for every visible divider on every frame.
     */
    private static final java.time.format.DateTimeFormatter CLOCK =
            java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .withZone(java.time.ZoneId.systemDefault());

    /**
     * Sender whose every visible avatar is wobbling, keyed by UUID rather than
     * a row index: the same player may appear on several rows, and a row index
     * would drift onto another message if the list shifts within the wobble.
     */
    private java.util.UUID pokeSenderUuid;
    private long pokeStartTime;

    /** Message highlighted by a notification jump, and when it stops. */
    private ChatMessage highlightMessage;
    private long lastFrameMs = System.currentTimeMillis();
    private long highlightUntil;

    public MessageListView(Host host) {
        this(host, ImageLoader.get()::getMessageImage);
    }

    public MessageListView(Host host, java.util.function.DoubleSupplier shadowDensity) {
        this(host, ImageLoader.get()::getMessageImage, shadowDensity);
    }

    /**
     * Test seam: the same view with an injected bitmap source, so the branch a
     * click depends on — "this bubble's bitmap is in hand" versus "it is still
     * loading" — can be driven without a network, a disk cache or a real
     * download. Production always goes through {@link #MessageListView(Host)}.
     */
    MessageListView(Host host, ImageLookup images) {
        this(host, images, () -> 2F);
    }

    private MessageListView(Host host, ImageLookup images, java.util.function.DoubleSupplier shadowDensity) {
        this.host = host;
        this.images = images;
        this.shadowDensity = shadowDensity;
    }

    // ------------------------------------------------------------------ public api

    /**
     * Arms (or clears) the jump-to-message highlight: a white wash that fades
     * out over {@link #HIGHLIGHT_MS}, so a banner click visibly lands on the
     * message it pointed at.
     */
    public void highlight(ChatMessage message) {
        highlightMessage = message;
        highlightUntil = message == null ? 0L : System.currentTimeMillis() + HIGHLIGHT_MS;
    }


    /**
     * Content-space Y offset of a message inside the list. Mirrors the cursor
     * arithmetic of {@link #draw} exactly (time dividers, per-message heights,
     * grouped gaps) so a jump can place any message in the viewport without
     * re-measuring by hand.
     */
    public float offsetOf(List<ChatMessage> messages, int index, float width) {
        float cursor = 0.0F;
        int limit = Math.min(index, messages.size());
        for (int i = 0; i < limit; i++) {
            if (dividerBefore(messages, i)) {
                cursor += TIME_DIVIDER_H + UiTokens.LIST_GAP;
            }
            cursor += messageHeight(messages.get(i), width, isCompactGrouped(messages, i, 0));
            cursor += isCompactGrouped(messages, i + 1, 0)
                    ? MessageGeometry.groupedGap()
                    : UiTokens.LIST_GAP;
        }
        if (limit < messages.size() && dividerBefore(messages, limit)) {
            cursor += TIME_DIVIDER_H + UiTokens.LIST_GAP;
        }
        return cursor;
    }

    /** White wash painted under a message while its jump highlight is armed. */
    private void drawJumpHighlight(Canvas canvas, ChatMessage msg, float x, float y, float w, float h) {
        if (!msg.sameAs(highlightMessage)) {
            return;
        }
        long left = highlightUntil - System.currentTimeMillis();
        if (left <= 0L) {
            highlightMessage = null;
            return;
        }
        float t = AtomChatConfig.performanceModeActive() ? 1.0F : Math.min(1.0F, left / (float) HIGHLIGHT_MS);
        CornerGeometry.drawRoundedRect(canvas, x, y - UiTokens.s(2), w, h + UiTokens.s(4),
                UiTokens.radius(8, AtomChatAppearance.theme()), Color.makeARGB((int) (60.0F * t), 255, 255, 255));
    }

    private final com.atom.chat.ui.ReactionChips reactionChips = new com.atom.chat.ui.ReactionChips();
    public com.atom.chat.ui.input.ClickTarget reactionClickTarget(float x, float y, Runnable feedback) {
        refreshFontEpoch();
        return reactionChips.clickTarget(x, y, feedback);
    }
    public void drawReactionHover(Canvas canvas, float x, float y, boolean suppress) {
        refreshFontEpoch();
        reactionChips.hover(canvas,x,y,suppress);
    }

    private List<ChatMessage> preparedMessages;
    private ScrollController preparedScroll;
    private float preparedWidth,preparedHeight;
    private void prepareViewport(List<ChatMessage> messages,float width,float height,ScrollController scroll) {
        refreshFontEpoch();
        // Snapshot "was at bottom" before maxScroll grows: after new messages
        // arrive the old target is no longer near the new max, so comparing after
        // recompute would make us miss the follow and leave a growing gap.
        boolean wasAtBottom = scroll.isAtBottom();
        boolean viewportChanged = scroll.viewportChanged(height);
        int from = Math.max(0, Math.min(visibleStart, messages.size()));
        scroll.setContent(measureContentHeight(messages, width, from), height);
        if (wasAtBottom) {
            if (viewportChanged) {
                // The list is shrinking/growing in lockstep with the animated
                // input bar. Keep the bottom pinned directly: chasing the moving
                // maxScroll with an eased scroll restarts every frame and visibly
                // lags behind the bar, which is why growing felt desynced while
                // shrinking (a plain clamp) felt fine.
                scroll.scrollToBottom(false);
            } else {
                scroll.stickToBottom();
            }
        }
        scroll.updateAnimation(System.currentTimeMillis());
        preparedMessages=messages;preparedScroll=scroll;preparedWidth=width;preparedHeight=height;
    }
    /** CPU layout first, then request only rows that this exact viewport will paint. */
    public void requestVisibleResources(float width, float height, List<ChatMessage> messages,
                                        ScrollController scroll, Set<HoverEvent.ShowItem> exitItems) {
        prepareViewport(messages,width,height,scroll);
        int from=Math.max(0,Math.min(visibleStart,messages.size()));
        float viewportTop = scroll.getScrollY();
        float viewportBottom = viewportTop + height;
        float top=viewportTop-80F,bottom=viewportBottom+80F;
        int first=firstRowEndingAfter(from,messages.size(),top);
        for(int i=first;i<messages.size() && rowTop[i]<=bottom;i++) {
            var message=messages.get(i);
            if(rowTop[i]+rowHeight[i]<top)continue;
            // Existing body/name/quote formatting is shared with paint; no hidden history scan.
            MessagePaint.requestFonts(List.of(message),host::senderName);
            String key=MessagePaint.deliveryStatusKey(message);
            com.atom.chat.render.NativeFontRenderer.request(MessagePaint.displayName(message,
                    message.getSenderRich().isEmpty()?host.senderName(message):null,key==null?null:tr(key)));
            if (exitItems != null && rowTop[i] < viewportBottom && rowTop[i] + rowHeight[i] > viewportTop) {
                collectExitItems(message, width, rowTop[i], isCompactGrouped(messages, i, from),
                        viewportTop, viewportBottom, exitItems);
            }
        }
    }

    private void collectExitItems(ChatMessage message, float width, float rowY, boolean grouped,
                                  float viewportTop, float viewportBottom, Set<HoverEvent.ShowItem> items) {
        BubbleKind kind = kindOfCached(message);
        boolean system = message.isSystem();
        boolean hasQuote = !system && message.getQuoteName() != null;
        float quoteY = rowY + (grouped ? 0F : UiTokens.NAME_BAND);
        if (kind == BubbleKind.CARD && message.getCard().template() == ShareCard.Template.ITEM) {
            ShareCard card = message.getCard();
            float cardHeight = BuiltInCardRenderer.measure(card, bubbleMaxWidth(message, width))[1];
            float cardY = rowY + cardHeaderHeight(message, grouped);
            if (BuiltInCardRenderer.itemIconVisible(cardY, cardHeight, viewportTop, viewportBottom)
                    && BuiltInCardAdapter.resolveItemHover(card) instanceof HoverEvent.ShowItem item) {
                items.add(item);
            }
        } else if (kind == BubbleKind.SYSTEM || kind == BubbleKind.TEXT) {
            Font font = FontManager.messageFont(system ? UiTokens.FONT_QUOTE : UiTokens.FONT_BODY);
            float textWidth = (system ? width : bubbleMaxWidth(message, width)) - 2F * UiTokens.BUBBLE_PAD;
            float bubbleTop = system ? rowY + s(2) : quoteY + (hasQuote ? UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP : 0F);
            float padding = system ? UiTokens.SYSTEM_BUBBLE_PAD_Y : UiTokens.BUBBLE_PAD_Y;
            float lineHeight = SkiaFontRenderer.getHeight(font);
            float firstCenter = bubbleTop + (padding + lineHeight) / 2F;
            collectInlineItems(wrappedLines(message, font, system ? textWidth : Math.max(1F, textWidth)),
                    font.getSize(), firstCenter, lineHeight, viewportTop, viewportBottom, items);
        }
        if (hasQuote
                && (message.getQuoteText() == null || !Cicodes.isImagePlaceholder(message.getQuoteText()))) {
            Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
            QuoteLayout quote = quoteLayout(message, font, quoteTextWidth(bubbleMaxWidth(message, width)));
            if (quote != null) {
                collectInlineItems(quote.lines(), font.getSize(), quoteY + UiTokens.QUOTE_HEIGHT / 2F,
                        SkiaFontRenderer.getHeight(font), viewportTop, viewportBottom, items);
            }
        }
    }

    private static void collectInlineItems(List<RichLine> lines, float iconSize, float centerY, float lineHeight,
                                           float viewportTop, float viewportBottom, Set<HoverEvent.ShowItem> items) {
        float radius = iconSize / 2F;
        for (var line : lines) {
            if (centerY + radius > viewportTop && centerY - radius < viewportBottom) {
                for (var part : line.parts()) {
                    if (part.isItem() && part.source().style().getHoverEvent() instanceof HoverEvent.ShowItem item) {
                        items.add(item);
                    }
                }
            }
            centerY += lineHeight;
        }
    }

    public void draw(Canvas canvas, float x, float y, float width, float height,
                     List<ChatMessage> messages, ScrollController scroll) {
        drawAt(canvas, x, y, width, height, messages, scroll, System.currentTimeMillis());
    }

    void drawAt(Canvas canvas, float x, float y, float width, float height,
                List<ChatMessage> messages, ScrollController scroll, long now) {
        refreshFontEpoch();
        clearMessageHits();
        var appearance = ChatAppearance.current();
        viewport = new UiLayout.Rect(x, y, width, height);
        reactionChips.begin(x, y, width, height);
        currentMessages = messages;
        // Drop an expired jump highlight even when its message left the list;
        // the per-message draw path would otherwise never reach the expiry check.
        if (highlightMessage != null && System.currentTimeMillis() > highlightUntil) {
            highlightMessage = null;
        }
        if(preparedMessages!=messages || preparedScroll!=scroll || preparedWidth!=width || preparedHeight!=height)
            prepareViewport(messages,width,height,scroll);
        preparedMessages=null;preparedScroll=null;
        int from = Math.max(0, Math.min(visibleStart, messages.size()));
        try (var scrollClip = ScrollEdgeFade.clip(canvas, x, y, width, height,
                scroll.getScrollY(), scroll.getMaxScroll())) {
            if (messages.isEmpty()) {
                com.atom.chat.ui.EmptyState.draw(canvas, new com.atom.chat.ui.UiLayout.Rect(x, y, width, height),
                        tr("atomchat.conversation.empty"));
            }
            canvas.translate(0.0F, -scroll.getScrollY());
            pruneEntranceSettled(now);
            float dtMs = Math.min(50.0F, Math.max(1.0F, now - lastFrameMs));
            lastFrameMs = now;
            lastDtMs = dtMs;
            // Rows above the extended viewport are skipped by offset instead of
            // measured: the measure walk already recorded where each row starts,
            // and re-wrapping every folded row above the viewport was the second
            // full-window walk per frame.
            float scrollTop = scroll.getScrollY();
            float visibleTop = scrollTop - 80F, visibleBottom = scrollTop + height + 80F;
            int last = messages.size();
            long frameId = FrameSegments.current();
            long rowsStarted = FrameSegments.start(frameId);
            int first = firstRowEndingAfter(from, last, visibleTop);
            // Only active entrance stamps need the old scan's off-screen cleanup.
            if (!messageEnterStart.isEmpty()) {
                for (int i = from; i < first; i++) messageEnterStart.remove(messages.get(i));
            }
            for (int mi = first; mi < last; mi++) {
                ChatMessage msg = messages.get(mi);
                boolean grouped = isCompactGrouped(messages, mi, from);
                if (!Float.isNaN(dividerTop[mi])) {
                    // Clock pill between messages. Drawn only when its own
                    // message is in the extended viewport, so occluded
                    // dividers cost nothing.
                    float divOffset = dividerTop[mi];
                    if (divOffset <= visibleBottom && divOffset + TIME_DIVIDER_H >= visibleTop) {
                        drawTimeDivider(canvas, msg.getTimestamp(), x, width, y + divOffset);
                    }
                }
                float h = rowHeight[mi];
                float offset = rowTop[mi];
                if (offset > visibleBottom) {
                    break;
                }
                // Absolute, not accumulated: rowTop is the measure walk's cursor,
                // so the divider gap above this row is already inside it.
                float cursorY = y + offset;
                if (offset + h >= visibleTop) {
                    float t = entranceProgress(msg, now);
                    boolean layered = t < 1.0F;
                    if (!layered) {
                        messageEnterSettled.add(msg);
                    }
                    float dx = 0;
                    canvas.save();
                    if (layered) {
                        // QQ-style entrance: own bubbles come in from the right
                        // (toward the left), other bubbles from the left. The
                        // layer rectangle must cover the full travel so a sliding
                        // bubble is never clipped by its own offscreen layer.
                        float travel = UiTokens.MESSAGE_SLIDE;
                        // Two curves, one timeline: the slide decelerates with
                        // a back-ease overshoot (~9%, UiSpring.messageEase)
                        // while the fade ramps gently across the whole entrance
                        // (quad), so the opacity change is still happening while
                        // the bubble is still moving. The fade must never
                        // overshoot; only the spatial half gets the spring feel.
                        float fade = Easing.easeOutQuad(t);
                        float move = UiSpring.messageEase(t);
                        // System capsules are centered and have no sender side;
                        // they fade in place rather than pretending to be someone's
                        // bubble.
                        dx = msg.isSystem() ? 0.0F
                                : msg.isOwn() ? (1.0F - move) * travel
                                : -(1.0F - move) * travel;
                        try (Paint layer = new Paint()) {
                            layer.setColor(Color.makeARGB((int) (255.0F * fade), 0, 0, 0));
                            float pad = HudShadow.PANEL_PAD;
                            canvas.saveLayer(Rect.makeXYWH(x - travel - pad, cursorY - pad,
                                    width + 2F * (travel + pad), h + 24F + 2F * pad), layer);
                            canvas.translate(dx, 0.0F);
                        }
                    }
                    drawJumpHighlight(canvas, msg, x, cursorY, width, h);
                    int spanStart = clickableSpans.size();
                    int cardStart = cardHits.size();
                    var bubbleGroup = ChatBubble.Group.of(grouped, isCompactGrouped(messages, mi + 1, from));
                    MessageHit hit = drawMessage(canvas, msg, x, cursorY, width, hits.size(), grouped, bubbleGroup, appearance);
                    reactionChips.draw(canvas, msg, msg.isOwn() ? hit.bubbleX()+hit.bubbleWidth() : hit.bubbleX(), hit.bubbleBottom(),
                            Math.max(UiTokens.REACTION_MIN_WIDTH, bubbleMaxWidth(msg, width)), scroll.getScrollY(), dx);
                    // Clickable spans are recorded in content space (like hits
                    // before conversion); convert them to screen space so later
                    // hit-testing can compare them directly against the mouse.
                    for (int i = spanStart; i < clickableSpans.size(); i++) {
                        ClickableSpan s = clickableSpans.get(i);
                        clickableSpans.set(i, new ClickableSpan(s.x() + dx, s.y() - scroll.getScrollY(),
                                s.w(), s.h(), s.style(), msg.getId(), i - spanStart));
                    }
                    for (int i = cardStart; i < cardHits.size(); i++) {
                        var card = cardHits.get(i);
                        if (pressedCardMessage == msg.getId() && pressedCardAction != null
                                && pressedCardAction.equals(card.action())) {
                            CornerGeometry.drawRoundedRect(canvas, card.x(), card.y(), card.w(), card.h(), s(4F), 0x25000000);
                        }
                        cardHits.set(i, new com.atom.chat.card.CardHitRegion(card.x() + dx, card.y() - scroll.getScrollY(),
                                card.w(), card.h(), card.card(), card.state(), card.action(), card.hoverStyle(), msg.getId()));
                    }
                    if (layered) {
                        canvas.restore();
                    }
                    canvas.restore();
                    // Hits are hit-tested in screen space; drawing happens in content space.
                    hits.add(new MessageHit(hit.message(), hit.index(), hit.x() + dx, hit.y() - scroll.getScrollY(), hit.maxWidth(),
                            hit.bottom() - scroll.getScrollY(), hit.avatarX() + dx, hit.avatarY() - scroll.getScrollY(), hit.avatarSize(),
                            hit.bubbleY() - scroll.getScrollY(), hit.bubbleX() + dx, hit.bubbleWidth(), hit.bubbleBottom() - scroll.getScrollY(),
                            hit.imageUrl()));
                } else {
                    // Left the viewport: drop the start timestamp only. The
                    // settled marker is deliberately kept so scrolling back up
                    // through history never replays an entrance; the set is
                    // bounded by pruneEntranceSettled's time guard.
                    messageEnterStart.remove(msg);
                }
            }
            FrameSegments.end(frameId, FrameSegments.Stage.ROWS, rowsStarted);
        }
        // Pinned viewport-top "load earlier" button: only while rows are folded
        // away. Drawn after the list (so it floats above the first row) and in
        // screen space, so it never scrolls out of reach.
        drawLoadEarlier(canvas, x, y, width, from, messages.size());
    }

    /**
     * The "load earlier" capsule pinned to the top of the viewport while older
     * rows are folded away. Screen-space, centred, one row tall.
     *
     * <p>Same interaction language as every other control: the hover wash eases
     * in over {@link UiMotion#HOVER_MS} instead of appearing in one frame, and
     * the capsule rides the shared {@link com.atom.chat.ui.PressScale} bounce on
     * press and release. Both are decorative, so the master motion switch pins
     * the wash off and the scale at 1.</p>
     */
    private void drawLoadEarlier(Canvas canvas, float x, float y, float width, int from, int total) {
        if (from <= 0) {
            loadEarlierX = loadEarlierY = loadEarlierW = loadEarlierH = 0.0F;
            loadEarlierHover = 0.0F;
            // Settle the spring instead of freezing it: folding the rows away while
            // the capsule is held would otherwise leave it parked below 1 and pop
            // the next time it appears.
            loadEarlierHeld = false;
            loadEarlierScale.update(false, false, lastDtMs, false, Math.max(1.0F, width));
            return;
        }
        Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
        String label = tr("atomchat.chat.loadEarlier", total - from);
        float textW = SkiaFontRenderer.getStringWidth(font, label);
        float w = Math.min(width - UiTokens.s(24), textW + UiTokens.QUOTE_PAD_X * 2.0F + UiTokens.s(16));
        float h = UiTokens.s(24);
        float bx = x + (width - w) / 2.0F;
        float by = y + UiTokens.s(6);
        loadEarlierX = bx;
        loadEarlierY = by;
        loadEarlierW = w;
        loadEarlierH = h;
        // Advanced before the draw so the bounce starts on the frame it began in.
        loadEarlierHover = UiMotion.approach(loadEarlierHover, loadEarlierHovered ? 1.0F : 0.0F,
                (long) lastDtMs, UiMotion.HOVER_MS);
        loadEarlierScale.update(loadEarlierHovered, loadEarlierHeld, lastDtMs,
                Animations.enabled(), w);
        loadEarlierScale.begin(canvas, bx + w / 2.0F, by + h / 2.0F);
        try {
            float pillRadius = UiTokens.radius(h / (2.0F * UiTokens.SCALE), AtomChatAppearance.theme());
            HudShadow.drawPanel(canvas, bx, by, w, h, pillRadius);
            CornerGeometry.drawRoundedRect(canvas, bx, by, w, h, pillRadius, secondaryCapsuleBg());
            if (loadEarlierHover > 0.01F) {
                CornerGeometry.drawRoundedRect(canvas, bx, by, w, h, pillRadius,
                        UiTokens.cardHover(loadEarlierHover, AtomChatAppearance.theme()));
            }
            SkiaFontRenderer.drawTextCentered(canvas, font, label, bx + w / 2.0F, by + h / 2.0F,
                    secondaryCapsuleText(), true, secondaryCapsuleBg());
        } finally {
            canvas.restore();
        }
    }

    /** Cached wrap; see {@link #layoutCache}. */
    private long messageRevision = -1;
    private long fontEpoch = -1;
    private boolean markdownMode;
    public void redactNativeMessages(){refreshFontEpoch();}
    private void refreshFontEpoch() {
        long current = com.atom.chat.render.NativeFontRenderer.epoch();
        long revision=com.atom.chat.chat.NativeMessageSync.revision();
        boolean markdown = AtomChatConfig.markdownModeActive();
        if (fontEpoch == current && messageRevision == revision && markdownMode == markdown) return;
        if (messageRevision != revision || markdownMode != markdown) {
            markdownMode = markdown;
            preparedMessages=null;preparedScroll=null;
            messageRevision=revision;clearMessageHits();currentMessages=List.of();
            clearSelection();highlightMessage=null;kindCache.clear();heightList=null;reactionChips.begin(0,0,0,0);
        }
        fontEpoch = current;
        layoutCache.clear(); nameCache.clear(); quoteCache.clear();
        nameShadows.clear(); heightValue = -1;
    }

    private List<RichLine> wrappedLines(ChatMessage msg, Font font, float wrapWidth) {
        refreshFontEpoch();
        int w = Math.max(0, Math.round(wrapWidth));
        var key = new LayoutKey(msg,font,w);
        List<RichLine> cached = layoutCache.get(key);
        if (cached != null) {
            return cached;
        }
        List<RichLine> lines = RichTextRenderer.wrapFor(MessagePaint.body(msg), font, wrapWidth);
        layoutCache.put(key, lines);
        return lines;
    }

    /** Hit geometry from the most recent {@link #draw}; valid for the same frame. */
    public List<MessageHit> hits() {
        refreshFontEpoch();
        return hits;
    }

    /** A replacement can reuse the old ID. Only the exact painted row may supply an action. */
    public boolean hasVisibleMessage(ChatMessage message) {
        refreshFontEpoch();
        if (viewport == null) return false;
        for (MessageHit hit : hits) {
            if (hit.message() == message && hit.bubbleBottom() > viewport.y() && hit.bubbleY() < viewport.bottom()
                    && hit.bubbleX() + hit.bubbleWidth() > viewport.x() && hit.bubbleX() < viewport.right()) return true;
        }
        return false;
    }

    private void clearMessageHits() {
        for (var contour : imageContours.values()) contour.path().close();
        imageContours.clear();
        hits.clear();
        cardHits.clear();
        clickableSpans.clear();
        viewport = null;
    }

    /**
     * The picture a click at (mx,my) opens, or null. The last painted frame
     * supplies the URL and hit geometry: the built-in picture rectangle or
     * the add-on's actual media contour. Loading plates and image capsules
     * carry no URL.
     *
     * <p>Screen space, like every other hit test here: the coordinates are the
     * ones the screen already converts its mouse position into.
     */
    public MessageHit imageHitAt(float mx, float my) {
        refreshFontEpoch();
        for (MessageHit hit : hits) {
            if (hit.imageUrl() != null && bubbleContains(hit, mx, my)) return hit;
        }
        return null;
    }

    /** Tests a hit row from the current frame, using the painted contour for custom pictures. */
    public boolean bubbleContains(MessageHit hit, float mx, float my) {
        if (viewport == null || !viewport.contains(mx, my)) return false;
        if (!(mx >= hit.bubbleX() && mx <= hit.bubbleX() + hit.bubbleWidth()
                && my >= hit.bubbleY() && my <= hit.bubbleBottom())) return false;
        var contour = imageContours.get(hit.index());
        return contour == null || contour.contains(hit, mx, my);
    }

    public boolean hasSelection() {
        refreshFontEpoch();
        if (selectionAnchorMessage == null || selectionFocusMessage == null
                || selectionAnchorLine < 0 || selectionFocusLine < 0) {
            return false;
        }
        if (!selectionAnchorMessage.sameAs(selectionFocusMessage)) {
            return true;
        }
        return selectionAnchorLine != selectionFocusLine || selectionAnchorChar != selectionFocusChar;
    }

    public boolean isSelecting() {
        return selecting;
    }

    public void clearSelection() {
        selectionAnchorMessage = null;
        selectionFocusMessage = null;
        selectionAnchorLine = -1;
        selectionAnchorChar = -1;
        selectionFocusLine = -1;
        selectionFocusChar = -1;
        selecting = false;
        selectionMoved = false;
    }

    /**
     * Arms a text selection on the message line under the pointer. The screen
     * keeps its own pending-click bookkeeping (span + moved flag) and calls
     * this after it.
     */
    public void beginSelection(MessageHit hit, MessageTextLine line, float mx) {
        selectionAnchorMessage = hit.message();
        selectionFocusMessage = hit.message();
        selectionAnchorLine = selectionFocusLine = line.line();
        selectionAnchorChar = selectionFocusChar = charAtLine(line, mx);
        selecting = true;
        selectionMoved = false;
    }

    /**
     * Extends the active selection to the pointer, across message boundaries.
     * Returns whether the drag was consumed; the screen translates consumption
     * into its own pending-click suppression rules.
     */
    public boolean dragSelection(float mx, float my) {
        if (!selecting || selectionAnchorMessage == null) {
            return false;
        }
        for (MessageHit hit : hits) {
            if (my < hit.y() || my > hit.bottom()) {
                continue;
            }
            for (MessageTextLine line : textLinesForHit(hit)) {
                if (line.contains(mx, my)) {
                    int ch = charAtLine(line, mx);
                    boolean changed = !line.message().sameAs(selectionFocusMessage)
                            || ch != selectionFocusChar || line.line() != selectionFocusLine;
                    if (changed) {
                        selectionFocusMessage = line.message();
                        selectionFocusLine = line.line();
                        selectionFocusChar = ch;
                        selectionMoved = true;
                    }
                    return true;
                }
            }
        }
        // A drag that leaves the text is still a drag, so it must suppress
        // any click captured on mouse press even when no selection changed.
        return true; // drag outside text keeps current selection active
    }

    /**
     * Finishes a selection drag: the selection survives when it actually moved,
     * otherwise it collapses (a clean click on text never leaves a highlight).
     */
    public void endSelection() {
        selecting = false;
        if (!selectionMoved) {
            clearSelection();
        }
    }

    /**
     * Copies the selected text, joining messages with a newline. The range may
     * span any number of messages in the order they appear in the current feed.
     *
     * <p>When an endpoint has scrolled out of the drawn window (wheel during a
     * drag) the hit rows no longer cover it; the copy then falls back to whole
     * messages from the feed instead of silently returning nothing.
     */
    public String copySelection() {
        if (!hasSelection()) {
            return "";
        }
        int anchorHit = hitIndexFor(selectionAnchorMessage);
        int focusHit = hitIndexFor(selectionFocusMessage);
        if (anchorHit >= 0 && focusHit >= 0) {
            String exact = copyRangeFromHits(anchorHit, focusHit);
            if (!exact.isEmpty()) {
                return exact;
            }
        }
        return copyRangeFromFeed();
    }

    /** Exact copy with per-line cuts, requires both endpoints to be drawn. */
    private String copyRangeFromHits(int anchorHit, int focusHit) {
        // Normalise to a start/end pair in display order.
        int startHit = anchorHit;
        int endHit = focusHit;
        boolean reverse = anchorHit > focusHit;
        if (!reverse && anchorHit == focusHit) {
            reverse = selectionAnchorLine > selectionFocusLine
                    || (selectionAnchorLine == selectionFocusLine
                    && selectionAnchorChar > selectionFocusChar);
        }
        if (reverse) {
            startHit = focusHit;
            endHit = anchorHit;
        }
        ChatMessage startMsg = reverse ? selectionFocusMessage : selectionAnchorMessage;
        ChatMessage endMsg = reverse ? selectionAnchorMessage : selectionFocusMessage;
        int startLine = reverse ? selectionFocusLine : selectionAnchorLine;
        // Start and end must take opposite operands of reverse, otherwise they
        // collapse onto one value and every cut on that line looks empty.
        int startChar = reverse ? selectionFocusChar : selectionAnchorChar;
        int endLine = reverse ? selectionAnchorLine : selectionFocusLine;
        int endChar = reverse ? selectionAnchorChar : selectionFocusChar;

        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (int h = startHit; h <= endHit; h++) {
            MessageHit hit = hits.get(h);
            List<MessageTextLine> lines = textLinesForHit(hit);
            if (lines.isEmpty()) {
                continue;
            }
            boolean isStart = hit.message().sameAs(startMsg);
            boolean isEnd = hit.message().sameAs(endMsg);
            for (MessageTextLine line : lines) {
                int local = line.line();
                if (isStart && local < startLine) {
                    continue;
                }
                if (isEnd && local > endLine) {
                    continue;
                }
                String text = line.text();
                int from = 0;
                int to = text.length();
                if (isStart && local == startLine) {
                    from = startChar;
                }
                if (isEnd && local == endLine) {
                    to = endChar;
                }
                from = Math.max(0, Math.min(from, text.length()));
                to = Math.max(0, Math.min(to, text.length()));
                if (from >= to) {
                    continue;
                }
                if (!first) {
                    sb.append('\n');
                }
                first = false;
                sb.append(text, from, to);
            }
        }
        return sb.toString();
    }

    /**
     * Geometry-free fallback: whole messages between the two endpoints, ordered
     * by the feed. Per-line cuts are lost, but a selection whose end scrolled
     * out of the drawn window still copies its full content.
     */
    private String copyRangeFromFeed() {
        int ai = indexOfIdentity(currentMessages, selectionAnchorMessage);
        int fi = indexOfIdentity(currentMessages, selectionFocusMessage);
        if (ai < 0 || fi < 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = Math.min(ai, fi); i <= Math.max(ai, fi); i++) {
            String text = currentMessages.get(i).getDisplayText();
            if (text == null || text.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(text);
        }
        return sb.toString();
    }

    /** Index of the hit row for a message, or -1 when it is not currently drawn. */
    private int hitIndexFor(ChatMessage message) {
        for (int i = 0; i < hits.size(); i++) {
            if (hits.get(i).message().sameAs(message)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Arms the avatar poke wobble for every visible message from {@code uuid}
     * (double-click, or a poke arriving over the companion channel).
     */
    public void poke(java.util.UUID uuid, long nowMs) {
        pokeSenderUuid = uuid;
        pokeStartTime = nowMs;
    }

    // ------------------------------------------------------- history fold window

    /** Index of the first visible row; the host owns this (per conversation). */
    public void setVisibleStart(int start) {
        this.visibleStart = Math.max(0, start);
    }

    /**
     * Content-space height of the rows in {@code [fromIndex, toIndex)}, using the
     * same divider and grouped-gap arithmetic as {@link #draw}, so a reveal can
     * scroll by exactly the height it inserted above the previously topmost row.
     * Indices are absolute; the caller passes the old and new window origins.
     */
    public float offsetBetween(List<ChatMessage> messages, int fromIndex, int toIndex, float width) {
        int from = Math.max(0, Math.min(fromIndex, messages.size()));
        int limit = Math.max(from, Math.min(toIndex, messages.size()));
        float cursor = 0.0F;
        for (int i = from; i < limit; i++) {
            if (dividerBefore(messages, i)) {
                cursor += TIME_DIVIDER_H + UiTokens.LIST_GAP;
            }
            cursor += messageHeight(messages.get(i), width, isCompactGrouped(messages, i, from));
            cursor += isCompactGrouped(messages, i + 1, from)
                    ? MessageGeometry.groupedGap()
                    : UiTokens.LIST_GAP;
        }
        return cursor;
    }

    /** Keep the previously visible bubble fixed when its sender band becomes a continuation. */
    public float prependOffset(List<ChatMessage> messages, int fromIndex, int oldStart, float width) {
        float inserted = offsetBetween(messages, fromIndex, oldStart, width);
        if (oldStart >= 0 && oldStart < messages.size() && !messages.get(oldStart).isSystem()) {
            float beforeBand = isCompactGrouped(messages, oldStart, visibleStart) ? 0F : UiTokens.NAME_BAND;
            float afterBand = isCompactGrouped(messages, oldStart, Math.max(0, fromIndex)) ? 0F : UiTokens.NAME_BAND;
            inserted += afterBand - beforeBand;
        }
        return inserted;
    }

    public float visibleContentHeight(List<ChatMessage> messages, float width) {
        return measureContentHeight(messages, width, Math.max(0, Math.min(visibleStart, messages.size())));
    }

    /** Whether the pointer is over the folded-history button (drives its hover wash). */
    public void setLoadEarlierHovered(float mx, float my) {
        loadEarlierHovered = loadEarlierH > 0.0F
                && mx >= loadEarlierX && mx <= loadEarlierX + loadEarlierW
                && my >= loadEarlierY && my <= loadEarlierY + loadEarlierH;
    }

    /**
     * Press/held state of the button, cleared by the host on release.
     *
     * <p>Kept explicit rather than inferred from the click: the press must
     * squash the capsule and the release must let the spring bounce back, and
     * inferring "pressed" from a one-shot click signal would leave the shape
     * stuck down after the pointer came up.</p>
     */
    public void setLoadEarlierPressed(boolean held) {
        loadEarlierHeld = held;
    }

    /** Whether a left click at this point lands on the "load earlier" button. */
    public boolean loadEarlierHitAt(float mx, float my) {
        return loadEarlierH > 0.0F
                && mx >= loadEarlierX && mx <= loadEarlierX + loadEarlierW
                && my >= loadEarlierY && my <= loadEarlierY + loadEarlierH;
    }

    /** One-shot click signal from the button; cleared on read. */
    public void requestLoadEarlier() {
        loadEarlierRequested = true;
    }

    public boolean consumeLoadEarlierRequest() {
        boolean requested = loadEarlierRequested;
        loadEarlierRequested = false;
        return requested;
    }

    public Optional<ClickableSpan> clickableSpanAt(float mx, float my) {
        refreshFontEpoch();
        return Optional.ofNullable(findClickableSpan(mx, my));
    }

    public com.atom.chat.card.CardHitRegion cardHitAt(float x, float y) {
        refreshFontEpoch();
        if (!AtomChatConfig.get().shareCardsEnabled || viewport == null || !viewport.contains(x, y)) return null;
        for (var hit : cardHits) {
            if (hit.action() != null && hit.contains(x, y)) return hit;
        }
        return null;
    }

    public net.minecraft.network.chat.Style cardHoverStyleAt(float x, float y) {
        refreshFontEpoch();
        if (!AtomChatConfig.get().shareCardsEnabled || viewport == null || !viewport.contains(x, y)) return null;
        for (var hit : cardHits) {
            if (hit.hoverStyle() != null && hit.hoverStyle().getHoverEvent() != null && hit.contains(x, y)) return hit.hoverStyle();
        }
        return null;
    }

    /** Releases the last frame's hit geometry and entrance-animation bookkeeping. */
    public void dispose() {
        preparedMessages=null;preparedScroll=null;
        clearMessageHits();
        nameShadows.clear();
        messageEnterStart.clear();
        messageEnterSettled.clear();
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Draws the message avatar with the poke wobble armed when this message was
     * just double-clicked: QQ-style rocking around the avatar centre (damped
     * ±14° over two and a half oscillations in ~600ms) rather than a side-to-side
     * slide. Decorative, so with motion off the poke never arms and this reduces
     * to a plain draw.
     */
    private void drawAvatarWithPoke(Canvas canvas, ChatMessage msg, float avatarX, float avatarY,
                                    AppearanceUi.AvatarFrame frame) {
        if (pokeSenderUuid != null && pokeStartTime > 0 && Animations.enabled()
                && pokeSenderUuid.equals(msg.getSenderUuid())) {
            long elapsed = System.currentTimeMillis() - pokeStartTime;
            if (elapsed < 600) {
                float t = elapsed / 600.0F;
                float angle = (float) Math.sin(t * Math.PI * 5.0) * 14.0F * (1.0F - t);
                float cx = avatarX + UiTokens.AVATAR_SIZE / 2.0F;
                float cy = avatarY + UiTokens.AVATAR_SIZE / 2.0F;
                canvas.save();
                canvas.translate(cx, cy);
                canvas.rotate(angle);
                canvas.translate(-cx, -cy);
                try {
                    drawAvatar(canvas, msg, avatarX, avatarY, frame);
                } finally {
                    canvas.restore();
                }
                return;
            }
            pokeSenderUuid = null;
        }
        drawAvatar(canvas, msg, avatarX, avatarY, frame);
    }

    /**
     * Circular avatar from the player's real skin face (face + hat layer sampled
     * from the 64x64 skin). The face image is an opaque square; the circle is
     * produced by drawRoundedImage's clip only, so there is exactly one rounded
     * edge (no CPU mask + clip double edge, and no placeholder bleeding through
     * the avatar). Falls back to a flat gray circle while the skin is missing.
     */
    private void drawAvatar(Canvas canvas, ChatMessage msg, float avatarX, float avatarY, AppearanceUi.AvatarFrame frame) {
        UUID uuid = msg.isOwn() ? host.ownUuid() : msg.getSenderUuid();
        String name = msg.isOwn() ? host.ownName() : msg.getProfileName();
        if (!msg.isIdentityUnknown() && (name == null || name.isBlank())) {
            name = host.senderName(msg);
        }
        float size = UiTokens.AVATAR_SIZE;
        HudShadow.drawPanel(canvas, avatarX, avatarY, size, size, size / 2F);
        MessagePaint.avatar(canvas, msg, uuid, name, avatarX, avatarY, frame);
    }

    /** Clock pill height between messages (see {@link #dividerBefore}). */
    private static final float TIME_DIVIDER_H = UiTokens.s(24);

    /**
     * A time divider is drawn above a message when {@code
     * timestampIntervalMinutes} have passed since the previous one. The first
     * message of the list always carries one (e33chat behaviour); 0 disables
     * timestamps entirely.
     */
    /** Whether this row follows a same-sender row without an intervening clock pill. */
    private static boolean isCompactGrouped(List<ChatMessage> messages, int index, int from) {
        return AtomChatConfig.get().compactMessagesEnabled && index > from && index < messages.size()
                && MessageGrouping.continues(messages.get(index - 1), messages.get(index),
                        AtomChatConfig.get().timestampIntervalMinutes);
    }

    private static boolean dividerBefore(List<ChatMessage> messages, int index) {
        return index >= 0 && index < messages.size()
                && MessageGrouping.hasTimeDivider(index == 0 ? null : messages.get(index - 1),
                        messages.get(index), AtomChatConfig.get().timestampIntervalMinutes);
    }

    /** The clock pill itself: same capsule family as system messages. */
    private void drawTimeDivider(Canvas canvas, long timestamp, float x, float width, float y) {
        Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
        String time = CLOCK.format(java.time.Instant.ofEpochMilli(timestamp));
        float textW = SkiaFontRenderer.getStringWidth(font, time);
        float pillW = textW + s(20);
        float pillH = TIME_DIVIDER_H - s(6);
        float pillX = x + (width - pillW) / 2.0F;
        float pillY = y + s(3);
        float radius = UiTokens.radius(10, AtomChatAppearance.theme());
        HudShadow.drawPanel(canvas, pillX, pillY, pillW, pillH, radius);
        CornerGeometry.drawRoundedRect(canvas, pillX, pillY, pillW, pillH, radius, secondaryCapsuleBg());
        SkiaFontRenderer.drawTextCentered(canvas, font, time, x + width / 2.0F, pillY + pillH / 2.0F,
                secondaryCapsuleText(), TextSurface.CAPSULE.shadowed(), secondaryCapsuleBg());
    }

    /**
     * Raw 0..1 progress of a message's entrance. Messages that existed before
     * this screen was opened are already settled; messages arriving while the
     * screen is open start their animation on the first frame they are actually
     * drawn inside the viewport.
     *
     * <p>Linear on purpose: the caller picks the curve. The fade and the slide
     * must not share one — easeOutCubic covers ~88% of its distance in the
     * first half of the duration, which feels right for a slide but spends the
     * opacity ramp in ~70ms, far too fast to read as a fade.
     */
    private float entranceProgress(ChatMessage msg, long now) {
        if (!Animations.messageEntry()
                || msg.getTimestamp() < host.openStart()
                || messageEnterSettled.contains(msg)
                || now - msg.getTimestamp() > ENTRANCE_SETTLE_GUARD_MS) {
            return 1.0F;
        }
        Long start = messageEnterStart.get(msg);
        if (start == null) {
            start = now;
            messageEnterStart.put(msg, start);
        }
        return Math.min(1.0F, (now - start) / (float) MESSAGE_ANIM_MS);
    }

    /**
     * Bounded housekeeping for the never-replay guarantee: once a message is
     * older than the guard window it is settled by time alone, so its entry can
     * leave the set. Runs at most once a second.
     */
    private void pruneEntranceSettled(long now) {
        if (messageEnterSettled.isEmpty() || now - lastEntrancePrune < 1000L) {
            return;
        }
        lastEntrancePrune = now;
        long cutoff = now - ENTRANCE_SETTLE_GUARD_MS;
        messageEnterSettled.removeIf(m -> m.getTimestamp() < cutoff);
    }

    /** How a message is painted. Draw, measure and hit-test all read this one answer. */
    private enum BubbleKind { SYSTEM, CARD, IMAGE, IMAGE_PLACEHOLDER, TEXT }

    /** Once per launch; see {@link #noteImageMessagesDisabled()}. */
    private static final AtomicBoolean IMAGE_MESSAGES_OFF_NOTED = new AtomicBoolean();

    /**
     * The single classification of a message. It used to be "extractImageUrl(raw)
     * != null" in three separate places, which meant a code the extractor could
     * not read was painted as a TEXT bubble and spilled its raw protocol text
     * into the chat (with the tail linkedified into a broken URL). A code we
     * cannot turn into an image now still gets the placeholder.
     */
    private static BubbleKind kindOf(ChatMessage msg) {
        if (msg.isSystem()) {
            return BubbleKind.SYSTEM;
        }
        String raw = msg.getRawText();
        if (Cicodes.parseImageMeta(raw) != null) {
            if (!AtomChatConfig.get().imageMessagesEnabled) {
                noteImageMessagesDisabled();
                return BubbleKind.IMAGE_PLACEHOLDER;
            }
            return BubbleKind.IMAGE;
        }
        return ImageCode.contains(raw) ? BubbleKind.IMAGE_PLACEHOLDER : BubbleKind.TEXT;
    }

    /**
     * The receive switch being off is a deliberate setting, not a fault — but
     * the placeholder it produces is the same green [Image] used for a code we
     * cannot parse, so "every image shows a placeholder" otherwise has no
     * answer anywhere in the log. Said once per launch, not once per message,
     * and ASCII only: the log file carries the platform charset, so a
     * translated placeholder would arrive mangled in a bug report.
     */
    private static void noteImageMessagesDisabled() {
        if (IMAGE_MESSAGES_OFF_NOTED.compareAndSet(false, true)) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("compat", "Incoming image messages are switched off in AtomChat's settings; "
                    + "arriving images show the image placeholder and nothing is downloaded"));
        }
    }

    private MessageHit drawMessage(Canvas canvas, ChatMessage msg, float x, float y, float maxWidth, int index,
                                   boolean grouped, ChatBubble.Group bubbleGroup, AppearanceUi.Resolved appearance) {
        BubbleKind kind = kindOfCached(msg);
        if (kind == BubbleKind.CARD)
            return drawCardMessage(canvas, msg, x, y, maxWidth, index, grouped, appearance.panelAvatarFrame());
        if (msg.isSystem()) {
            return drawSystemMessage(canvas, msg, x, y, maxWidth, index);
        }
        Font font = FontManager.messageFont(UiTokens.FONT_BODY);
        float bubbleMaxWidth = bubbleMaxWidth(msg, maxWidth);
        String raw = msg.getRawText();
        if (kind == BubbleKind.IMAGE_PLACEHOLDER) {
            return drawImagePlaceholderMessage(canvas, msg, x, y, maxWidth, index, grouped, bubbleGroup, appearance);
        }
        if (kind == BubbleKind.IMAGE) {
            return drawImageMessage(canvas, msg, raw, Cicodes.extractImageUrl(raw),
                    x, y, maxWidth, index, grouped, bubbleGroup, appearance);
        }
        float textMaxWidth = Math.max(1F, bubbleMaxWidth(msg, maxWidth) - UiTokens.BUBBLE_PAD * 2F);
        List<RichLine> richLines = wrappedLines(msg, font, textMaxWidth);
        // The bubble must hug the longest visible line. Using the single-line
        // width of the whole message collapsed multi-line messages (e.g. a hard
        // newline between two short lines) to a pill only as wide as the bubble
        // padding, because the old expression forced a 0 width whenever there
        // was more than one line.
        float maxLineWidth = 0.0F;
        for (RichLine line : richLines) {
            maxLineWidth = Math.max(maxLineWidth, RichTextRenderer.width(font, line));
        }
        if(msg.liveBody()!=null && msg.liveBody().customDraw()) maxLineWidth=msg.liveBody().width(SkiaFontRenderer.getHeight(font));
        float bubbleWidth;
        if (maxLineWidth + UiTokens.BUBBLE_PAD * 2.0F <= bubbleMaxWidth) {
            bubbleWidth = Math.min(bubbleMaxWidth, Math.max(UiTokens.BUBBLE_MIN_W, maxLineWidth + UiTokens.BUBBLE_PAD * 2.0F));
        } else {
            bubbleWidth = bubbleMaxWidth;
        }
        float lineHeight = SkiaFontRenderer.getHeight(font);
        float textHeight = Math.max(lineHeight, richLines.size() * lineHeight);

        // Layout formula: name band (first of group only) -> quote pill -> bubble.
        boolean hasQuote = msg.getQuoteName() != null;
        float quoteH = hasQuote ? UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP : 0.0F;
        float band = grouped ? 0.0F : UiTokens.NAME_BAND;
        float bubbleTop = y + band + quoteH;
        float bubbleHeight = textHeight + UiTokens.BUBBLE_PAD_Y;
        // Bubble offset from the list edge; includes the avatar's edge inset so
        // the avatar-bubble gap stays AVATAR_GAP after the avatar moved inward.
        float nameOffset = UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP + avatarEdgeInset();
        float bubbleX = msg.isOwn() ? x + maxWidth - bubbleWidth - nameOffset : x + nameOffset;

        float avatarX = 0.0F;
        float avatarY = 0.0F;
        float avatarSize = 0.0F;
        if (!grouped) {
            // Name hugs the bubble's outer edge: right-aligned for own, left for others.
            drawMessageName(canvas, msg, y, bubbleX, bubbleX + bubbleWidth);
            avatarX = msg.isOwn() ? x + maxWidth - UiTokens.AVATAR_SIZE - avatarEdgeInset()
                    : x + avatarEdgeInset();
            avatarY = y + s(4);
            avatarSize = UiTokens.AVATAR_SIZE;
            // Poke animation: QQ-style wobble — the avatar rocks around its centre
            // (damped ±14° over two and a half oscillations in ~600ms) instead of
            // sliding side to side. The wobble itself is decorative, so with motion
            // off the poke is already suppressed at the click site and this block
            // never arms.
            drawAvatarWithPoke(canvas, msg, avatarX, avatarY, appearance.panelAvatarFrame());
        }
        if (hasQuote) {
            drawQuotePill(canvas, msg, x, maxWidth, y + band, msg.isOwn());
        }
        int fillColor = msg.isOwn() ? ownBubble() : otherBubble();
        int textColor = bubbleText(msg);
        try (var custom = ChatBubble.custom(appearance.panelBubble(), bubbleX, bubbleTop, bubbleWidth, bubbleHeight,
                msg.isOwn(), fillColor, textColor, bubbleGroup)) {
            boolean painted = drawBubblePlate(canvas, custom, bubbleX, bubbleTop, bubbleWidth, bubbleHeight,
                    msg.isOwn(), fillColor, bubbleGroup);
            drawMessageSelection(canvas, msg, richLines, bubbleX + UiTokens.BUBBLE_PAD, bubbleTop + bubbleHeight / 2.0F,
                    lineHeight, font, painted ? custom : null);
        }
        // No backing shadow on bubble text (TextSurface.BUBBLE): the soft shadow
        // is reserved for the capsule family and the name band. A bubble fill and
        // its text colour are chosen as a pair by the theme author, so the shadow
        // adds no legibility the pair does not already intend.
        if(msg.liveBody()!=null && msg.liveBody().customDraw()) msg.liveBody().draw(canvas,bubbleX+UiTokens.BUBBLE_PAD,bubbleTop,
                Math.max(1,bubbleWidth-2*UiTokens.BUBBLE_PAD),bubbleHeight,textColor);
        else RichTextRenderer.drawLines(canvas, font, richLines, bubbleX + UiTokens.BUBBLE_PAD, bubbleTop + bubbleHeight / 2.0F,
                lineHeight, textColor, clickableSpans, true, TextSurface.BUBBLE.shadowed());
        drawDuplicateBadge(canvas, msg, bubbleX, bubbleWidth, bubbleTop, bubbleHeight);

        float bottom = bubbleTop + bubbleHeight;
        // No picture on a text row, so the hit carries no url: a click can never
        // open a preview from here.
        return new MessageHit(msg, index, x, y, maxWidth, bottom, avatarX, avatarY, avatarSize, bubbleTop, bubbleX, bubbleWidth,
                bottom, null);
    }

    /**
     * System lines (death, command feedback, join...) render as a compact
     * centered gray capsule: no avatar, no name, smaller text.
     */
    private MessageHit drawSystemMessage(Canvas canvas, ChatMessage msg, float x, float y, float maxWidth, int index) {
        Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
        List<RichLine> richLines = wrappedLines(msg, font, maxWidth - UiTokens.BUBBLE_PAD * 2.0F);
        float lineHeight = SkiaFontRenderer.getHeight(font);
        float textHeight = Math.max(lineHeight, richLines.size() * lineHeight);
        float bubbleHeight = textHeight + UiTokens.SYSTEM_BUBBLE_PAD_Y;
        float lineMax = 0.0F;
        for (RichLine line : richLines) {
            lineMax = Math.max(lineMax, RichTextRenderer.width(font, line));
        }
        float bubbleWidth = Math.min(maxWidth, Math.max(s(40), lineMax + UiTokens.BUBBLE_PAD * 2.0F));
        float bubbleX = x + (maxWidth - bubbleWidth) / 2.0F;
        float bubbleTop = y + s(2);
        // System capsules share the secondary capsule family (configurable).
        float radius = UiTokens.radius(10, AtomChatAppearance.theme());
        HudShadow.drawPanel(canvas, bubbleX, bubbleTop, bubbleWidth, bubbleHeight, radius);
        CornerGeometry.drawRoundedRect(canvas, bubbleX, bubbleTop, bubbleWidth, bubbleHeight, radius,
                secondaryCapsuleBg());
        drawMessageSelection(canvas, msg, richLines, bubbleX + UiTokens.BUBBLE_PAD, bubbleTop + bubbleHeight / 2.0F,
                lineHeight, font, null);
        // Capsule text takes a backing shadow (TextSurface.CAPSULE); the shadow
        // polarity follows the capsule tint, not the panel.
        RichTextRenderer.drawLines(canvas, font, richLines, bubbleX + UiTokens.BUBBLE_PAD, bubbleTop + bubbleHeight / 2.0F,
                lineHeight, secondaryCapsuleText(), clickableSpans, true, TextSurface.CAPSULE.shadowed(),
                secondaryCapsuleBg());
        float bottom = bubbleTop + bubbleHeight;
        return new MessageHit(msg, index, x, y, maxWidth, bottom, 0.0F, 0.0F, 0.0F, bubbleTop, bubbleX, bubbleWidth, bottom,
                null);
    }

    private static float quoteTextWidth(float bubbleWidth) {
        return Math.max(1F, bubbleWidth - (MessagePaint.quoteTextInset() + UiTokens.QUOTE_PAD_X));
    }

    /**
     * e33chat-style quote capsule: anchored to the avatar edge (right side for
     * own messages, left for others) with a full-row width budget, truncated
     * with an ellipsis only when exceeding that budget.
     *
     * <p>The capsule's name and quoted text are not re-guessed here: the data
     * layer ({@link ChatMessage#getQuoteNameRich()} / {@link ChatMessage#getQuoteTextRich()})
     * slices them out of the original line, keeping the wire's explicit run
     * colours. This method only lays the pieces out around the separators,
     * truncates the result and draws it through {@link RichTextRenderer}, whose
     * colourless runs fall back to {@code capsuleText}. When there is no rich
     * source the plain string pill is drawn unchanged.
     */
    private void drawQuotePill(Canvas canvas, ChatMessage msg, float x, float maxWidth, float pillY, boolean own) {
        Font quoteFont = FontManager.messageFont(UiTokens.FONT_QUOTE);
        float capW = bubbleMaxWidth(msg, maxWidth);
        float textInset = MessagePaint.quoteTextInset();
        float padding = textInset + UiTokens.QUOTE_PAD_X;
        float textMaxW = quoteTextWidth(capW);
        String name = msg.getQuoteName().startsWith("@") ? msg.getQuoteName() : "@" + msg.getQuoteName();
        String quote = name + ": " + msg.getQuoteText();
        boolean imageQuote = msg.getQuoteText() != null
                && Cicodes.isImagePlaceholder(msg.getQuoteText());
        // Quote text takes the capsule family colour, matching the capsule tint
        // it sits on (a bubble-family colour would go dark-on-dark in raven and
        // white-on-sand in elegant — the two reported defects). A backing shadow
        // keeps it legible over the tint; polarity from the capsule background.
        int quoteText = secondaryCapsuleText();
        int capsuleBg = secondaryCapsuleBg();
        // Rich path: name and quoted text come from the data layer, already sliced
        // out of the original line, so an explicitly coloured @Name or quoted text
        // keeps its colour and only colourless runs fall back to the capsule
        // colour here. This method owns the layout, the @/": " separators, the
        // truncation and the RichTextRenderer call — nothing else. The [图片]
        // placeholder keeps the plain path, which draws it in the status green.
        QuoteLayout pillLayout = imageQuote ? null : quoteLayout(msg, quoteFont, textMaxW);
        List<RichLine> pillLines = pillLayout == null ? null : pillLayout.lines();
        String display = pillLayout != null ? null : Cicodes.truncateToWidth(quoteFont, quote, textMaxW);
        float textW = pillLayout != null ? pillLayout.width() : SkiaFontRenderer.getStringWidth(quoteFont, display);
        float pillW = Math.min(capW, textW + padding);
        // Align the quote's outer edge with the bubble's outer edge, not with
        // the avatar. The bubble uses AVATAR_GAP as the horizontal gap to the
        // avatar, so the quote must use the same token.
        // Same edge inset as the avatar so the pill stays aligned with the
        // shifted bubble's outer edge.
        float pillX = own ? x + maxWidth - UiTokens.AVATAR_SIZE - UiTokens.AVATAR_GAP
                - avatarEdgeInset() - pillW
                : x + avatarEdgeInset() + UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP;
        // Quote pill shares the secondary capsule family (configurable), so it
        // reads as the same family as system messages and time dividers.
        HudShadow.drawPanel(canvas, pillX, pillY, pillW, UiTokens.QUOTE_HEIGHT, MessagePaint.quoteRadius());
        MessagePaint.quoteCapsule(canvas, pillX, pillY, pillW, capsuleBg, accent());
        float textStartX = pillX + textInset;
        float quoteCenterY = pillY + UiTokens.QUOTE_HEIGHT / 2.0F;
        if (pillLines != null) {
            RichTextRenderer.drawLines(canvas, quoteFont, pillLines, textStartX, quoteCenterY,
                    SkiaFontRenderer.getHeight(quoteFont), quoteText, null, false, true, capsuleBg);
            return;
        }
        float centerBaselineY = SkiaFontRenderer.centerBaselineY(quoteFont, quoteCenterY);
        if (imageQuote) {
            // Only the [图片]/[Image] placeholder is a status green; the quoted
            // player's name and the colon stay in the normal capsule colour.
            String fullNamePart = name + ": ";
            float placeholderW = SkiaFontRenderer.getStringWidth(quoteFont, msg.getQuoteText());
            String namePart = Cicodes.truncateToWidth(quoteFont, fullNamePart, Math.max(0.0F, textMaxW - placeholderW));
            SkiaFontRenderer.drawText(canvas, quoteFont, namePart, textStartX, centerBaselineY, quoteText,
                    TextSurface.CAPSULE.shadowed(), capsuleBg);
            float namePartW = SkiaFontRenderer.getStringWidth(quoteFont, namePart);
            SkiaFontRenderer.drawText(canvas, quoteFont, msg.getQuoteText(), textStartX + namePartW,
                    centerBaselineY, placeholderGreen(capsuleBg), TextSurface.CAPSULE.shadowed(), capsuleBg);
        } else {
            SkiaFontRenderer.drawText(canvas, quoteFont, display, textStartX, centerBaselineY, quoteText,
                    TextSurface.CAPSULE.shadowed(), capsuleBg);
        }
    }

    /**
     * Status green for the [图片]/[Image] placeholder, adapted to the capsule
     * tint it sits on: the bright green is invisible on a pale capsule, so a
     * dark capsule keeps it and a light capsule gets a deep green. Picks by
     * measured contrast rather than a fixed light/dark threshold — the
     * crossover between the two greens is not the midpoint, so a mid-tone
     * capsule would be badly served by either fixed branch.
     */
    private static int placeholderGreen(int capsuleBg) {
        int bright = Color.makeARGB(255, 85, 255, 85);
        int deep = Color.makeARGB(255, 22, 101, 52);
        return contrast(bright, capsuleBg) >= contrast(deep, capsuleBg) ? bright : deep;
    }

    /** WCAG contrast ratio between two colours; alpha is ignored. */
    private static float contrast(int a, int b) {
        float la = ThemeService.relativeLuminance(a);
        float lb = ThemeService.relativeLuminance(b);
        return (Math.max(la, lb) + 0.05F) / (Math.min(la, lb) + 0.05F);
    }

    /**
     * Draws a message's name hugging its bubble's outer edge. One helper for
     * text and image bubbles so their spacing can never drift apart: the image
     * path centred the name in the band while the text path drew it from the raw
     * baseline, which put the two a cap-height apart.
     */
    private void drawMessageName(Canvas canvas, ChatMessage msg, float rowY, float leftX, float rightX) {
        Font nameFont = FontManager.font(UiTokens.FONT_NAME);
        // Name chrome omits server-attached interactions, while delivery labels
        // and fallback names can change independently of the message object.
        String fallback = msg.getSenderRich().isEmpty() ? host.senderName(msg) : null;
        String statusKey=MessagePaint.deliveryStatusKey(msg);
        String status=statusKey==null?null:tr(statusKey);
        NameLayout name = nameLayout(msg, nameFont, fallback, status);
        List<RichLine> lines = name.lines();
        if (lines.isEmpty()) return;
        float lineHeight = SkiaFontRenderer.getHeight(nameFont);
        float nameWidth = name.width();
        float x = msg.isOwn() ? rightX - nameWidth : leftX;
        // RichTextRenderer.drawLines takes a centerY and internally converts
        // it to the cap-height baseline, matching the old drawText helper.
        float centerY = rowY + UiTokens.NAME_BAND / 2.0F;
        if (RichTextRenderer.hasObfuscated(lines)) {
            RichTextRenderer.drawLines(canvas, nameFont, lines, x, centerY, lineHeight, textPrimary(),
                    clickableSpans, true, true);
            return;
        }
        nameShadows.draw(canvas, nameFont, lines, nameWidth, x, centerY, lineHeight,
                Math.max(1F, (float) shadowDensity.getAsDouble()), SoftShadow.enabled());
        RichTextRenderer.drawLines(canvas, nameFont, lines, x, centerY, lineHeight, textPrimary(),
                clickableSpans, true);
    }

    /**
     * Anti-spam counter badge next to the bubble's vertical centre, outside the
     * bubble's outer edge (own bubbles: left; other bubbles: right). It uses
     * the accent colour so the repeat count never reads as part of the name.
     */
    private float duplicateReserve(ChatMessage msg) {
        return msg.getDuplicateCount() > 1
                ? SkiaFontRenderer.getStringWidth(FontManager.font(UiTokens.FONT_NAME), "x" + msg.getDuplicateCount())
                    + UiTokens.DUPLICATE_BADGE_GAP : 0F;
    }

    private float bubbleMaxWidth(ChatMessage msg, float rowWidth) {
        return com.atom.chat.ui.MessageGeometry.maxBubbleWidth(rowWidth, duplicateReserve(msg));
    }

    private void drawDuplicateBadge(Canvas canvas, ChatMessage msg, float bubbleX, float bubbleWidth,
                                    float bubbleTop, float bubbleHeight) {
        if (msg.getDuplicateCount() <= 1) {
            return;
        }
        Font font = FontManager.font(UiTokens.FONT_NAME);
        String label = "x" + msg.getDuplicateCount();
        float labelW = SkiaFontRenderer.getStringWidth(font, label);
        float x = msg.isOwn() ? bubbleX - labelW - UiTokens.DUPLICATE_BADGE_GAP : bubbleX + bubbleWidth + UiTokens.DUPLICATE_BADGE_GAP;
        if (x < s(4)) {
            x = s(4);
        }
        float centerY = bubbleTop + bubbleHeight / 2.0F;
        SkiaFontRenderer.drawText(canvas, font, label, x,
                SkiaFontRenderer.centerBaselineY(font, centerY), accent(), true);
    }

    private boolean cardHasSender(ChatMessage message) {
        return !message.isSystem();
    }

    private float cardHeaderHeight(ChatMessage message, boolean grouped) {
        if (!cardHasSender(message)) return s(2);
        float band = grouped ? 0 : UiTokens.NAME_BAND;
        return band + (message.getQuoteName() == null ? 0 : UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP);
    }

    private MessageHit drawCardMessage(Canvas canvas, ChatMessage message, float x, float y, float maxWidth,
                                       int index, boolean grouped, AppearanceUi.AvatarFrame frame) {
        var card = message.getCard();
        boolean sender = cardHasSender(message);
        float[] size = com.atom.chat.card.BuiltInCardRenderer.measure(card, bubbleMaxWidth(message, maxWidth));
        float margin = UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP + avatarEdgeInset();
        float bubbleX = message.isOwn() && sender ? x + maxWidth - size[0] - margin : x + margin;
        bubbleX = Math.max(x, Math.min(bubbleX, x + maxWidth - size[0]));
        float top = y + cardHeaderHeight(message, grouped);
        float avatarX = 0, avatarY = 0, avatarSize = 0;
        if (sender && !grouped) {
            drawMessageName(canvas, message, y, bubbleX, bubbleX + size[0]);
            avatarX = message.isOwn() ? x + maxWidth - UiTokens.AVATAR_SIZE - avatarEdgeInset() : x + avatarEdgeInset();
            avatarY = y + s(4);
            avatarSize = UiTokens.AVATAR_SIZE;
            drawAvatarWithPoke(canvas, message, avatarX, avatarY, frame);
        }
        if (sender && message.getQuoteName() != null)
            drawQuotePill(canvas, message, x, maxWidth, y + (grouped ? 0 : UiTokens.NAME_BAND), message.isOwn());
        com.atom.chat.card.BuiltInCardRenderer.draw(canvas, card, bubbleX, top, size[0], size[1], message.isOwn(), cardHits);
        float bottom = top + size[1];
        return new MessageHit(message, index, x, y, maxWidth, bottom, avatarX, avatarY, avatarSize,
                top, bubbleX, size[0], bottom, null);
    }

    private MessageHit drawImageMessage(Canvas canvas, ChatMessage msg, String raw, String imageUrl,
                                        float x, float y, float maxWidth, int index, boolean grouped,
                                        ChatBubble.Group bubbleGroup, AppearanceUi.Resolved appearance) {
        // Bubble offset from the list edge; includes the avatar's edge inset so
        // the avatar-bubble gap stays AVATAR_GAP after the avatar moved inward.
        float nameOffset = UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP + avatarEdgeInset();
        boolean hasQuote = msg.getQuoteName() != null;
        float quoteH = hasQuote ? UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP : 0.0F;
        float band = grouped ? 0.0F : UiTokens.NAME_BAND;
        float bubbleTop = y + band + quoteH;
        float[] size = Cicodes.imageBubbleSize(Cicodes.parseImageMeta(raw), maxWidth, duplicateReserve(msg));
        float imageW = size[0];
        float imageH = size[1];
        float bubbleX = msg.isOwn() ? x + maxWidth - imageW - nameOffset : x + nameOffset;

        float avatarX = 0.0F;
        float avatarY = 0.0F;
        float avatarSize = 0.0F;
        if (!grouped) {
            // Name hugs the bubble's outer edge, exactly like a text bubble.
            drawMessageName(canvas, msg, y, bubbleX, bubbleX + imageW);
            avatarX = msg.isOwn() ? x + maxWidth - UiTokens.AVATAR_SIZE - avatarEdgeInset()
                    : x + avatarEdgeInset();
            avatarY = y + s(4);
            avatarSize = UiTokens.AVATAR_SIZE;
            drawAvatarWithPoke(canvas, msg, avatarX, avatarY, appearance.panelAvatarFrame());
        }
        if (hasQuote) {
            drawQuotePill(canvas, msg, x, maxWidth, y + band, msg.isOwn());
        }
        MessageImage image = images.get(imageUrl, true);
        if (image != null) {
            // Loaded PNG/GIF frames keep their alpha. The CICode already
            // supplied the aspect ratio used for the image bounds.
            try (var custom = ChatBubble.custom(appearance.panelBubble(), bubbleX, bubbleTop, imageW, imageH,
                    msg.isOwn(), msg.isOwn() ? ownBubble() : otherBubble(), bubbleText(msg), bubbleGroup)) {
                if (custom != null) {
                    if (!image.transparent()) custom.drawPanelShadow(canvas);
                    custom.drawImage(canvas, image.image());
                    imageContours.put(index, new ImageContour(custom.copyOutline(), bubbleX, bubbleTop));
                } else {
                    var style = AtomChatConfig.get().effectiveBubbleStyle();
                    if (!image.transparent()) {
                        HudShadow.drawPanel(canvas, ChatBubble.outline(bubbleX, bubbleTop, imageW, imageH,
                                style, msg.isOwn(), 1F, bubbleGroup));
                    }
                    ChatBubble.drawImage(canvas, image.image(), bubbleX, bubbleTop, imageW, imageH, style, msg.isOwn(), bubbleGroup);
                }
            }
        } else {
            int textColor = textSecondary();
            drawBubblePlate(canvas, appearance.panelBubble(), bubbleX, bubbleTop, imageW, imageH,
                    msg.isOwn(), otherBubble(), textColor, bubbleGroup);
            com.atom.chat.ui.LoadingIcon.draw(canvas, bubbleX + imageW / 2F, bubbleTop + imageH / 2F,
                    Math.min(UiTokens.COMPOSER_ICON_SIZE, Math.min(imageW, imageH)),
                    textColor, lastFrameMs, Animations.enabled());
        }
        drawDuplicateBadge(canvas, msg, bubbleX, imageW, bubbleTop, imageH);

        float bottom = bubbleTop + imageH;
        // The url travels on the hit only when the frame found the bitmap: a
        // bubble still showing its loading plate must not answer a click, or the
        // preview would open empty (and the still-downloading image would be
        // fetched a second time).
        return new MessageHit(msg, index, x, y, maxWidth, bottom, avatarX, avatarY, avatarSize, bubbleTop, bubbleX, imageW,
                bottom, image != null ? imageUrl : null);
    }

    /**
     * Image messages with the receiving toggle off: a compact capsule with the
     * green [图片] placeholder — the same mark as the vanilla HUD, and nothing
     * is fetched or decoded. Identity (name + avatar) stays so the sender is
     * still readable.
     */
    private MessageHit drawImagePlaceholderMessage(Canvas canvas, ChatMessage msg, float x, float y,
                                                   float maxWidth, int index, boolean grouped, ChatBubble.Group bubbleGroup,
                                                   AppearanceUi.Resolved appearance) {
        boolean hasQuote = msg.getQuoteName() != null;
        float quoteH = hasQuote ? UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP : 0.0F;
        float band = grouped ? 0.0F : UiTokens.NAME_BAND;
        Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
        String placeholder = tr("atomchat.hud.image");
        float textW = SkiaFontRenderer.getStringWidth(font, placeholder);
        float pillW = Math.min(bubbleMaxWidth(msg, maxWidth), textW + UiTokens.BUBBLE_PAD * 2.0F);
        float lineHeight = SkiaFontRenderer.getHeight(font);
        float pillH = lineHeight + UiTokens.SYSTEM_BUBBLE_PAD_Y;
        // Bubble offset from the list edge; includes the avatar's edge inset so
        // the avatar-bubble gap stays AVATAR_GAP after the avatar moved inward.
        float nameOffset = UiTokens.AVATAR_SIZE + UiTokens.AVATAR_GAP + avatarEdgeInset();
        float pillX = msg.isOwn() ? x + maxWidth - pillW - nameOffset : x + nameOffset;
        float pillTop = y + band + quoteH;

        float avatarX = 0.0F;
        float avatarY = 0.0F;
        float avatarSize = 0.0F;
        if (!grouped) {
            drawMessageName(canvas, msg, y, pillX, pillX + pillW);
            avatarX = msg.isOwn() ? x + maxWidth - UiTokens.AVATAR_SIZE - avatarEdgeInset()
                    : x + avatarEdgeInset();
            avatarY = y + s(4);
            avatarSize = UiTokens.AVATAR_SIZE;
            drawAvatarWithPoke(canvas, msg, avatarX, avatarY, appearance.panelAvatarFrame());
        }
        if (hasQuote) {
            drawQuotePill(canvas, msg, x, maxWidth, y + band, msg.isOwn());
        }
        int fillColor = secondaryCapsuleBg();
        int textColor = placeholderGreen(fillColor);
        drawBubblePlate(canvas, appearance.panelBubble(), pillX, pillTop, pillW, pillH, msg.isOwn(), fillColor, textColor, bubbleGroup);
        SkiaFontRenderer.drawTextCentered(canvas, font, placeholder,
                pillX + pillW / 2.0F, pillTop + pillH / 2.0F, textColor, TextSurface.CAPSULE.shadowed(), fillColor);
        drawDuplicateBadge(canvas, msg, pillX, pillW, pillTop, pillH);
        float bottom = pillTop + pillH;
        // The capsule stands in for a picture that is deliberately not shown, so
        // it never carries a url and never opens a preview.
        return new MessageHit(msg, index, x, y, maxWidth, bottom, avatarX, avatarY, avatarSize, pillTop, pillX, pillW, bottom,
                null);
    }

    private static void drawBubblePlate(Canvas canvas, AppearanceUi.Bubble appearance, float x, float y, float w, float h,
                                        boolean own, int fillColor, int textColor, ChatBubble.Group group) {
        try (var custom = ChatBubble.custom(appearance, x, y, w, h, own, fillColor, textColor, group)) {
            drawBubblePlate(canvas, custom, x, y, w, h, own, fillColor, group);
        }
    }

    private static boolean drawBubblePlate(Canvas canvas, ChatBubble.Custom custom, float x, float y, float w, float h,
                                           boolean own, int fillColor, ChatBubble.Group group) {
        if (custom != null && custom.draw(canvas)) {
            // The custom shadow only paints outside the contour. Wait for
            // the fill to succeed so a fallback has the built-in shadow.
            custom.drawPanelShadow(canvas);
            return true;
        }
        var style = AtomChatConfig.get().effectiveBubbleStyle();
        HudShadow.drawPanel(canvas, ChatBubble.outline(x, y, w, h, style, own, 1F, group));
        ChatBubble.draw(canvas, x, y, w, h, style, own, fillColor, group);
        return false;
    }

    /**
     * Last measured content height and everything it depends on. The walk
     * below measures every row from the fold window to the end of the list —
     * up to 500 rows, each re-wrapping its text and re-deriving its reaction
     * chips — and its answer only changes when the list, the wrap width, the
     * fold point, a layout switch or a reaction changes. Snapshots are stable
     * instances between mutations (see {@code ChatStore#snapshot}), so list
     * identity plus size is an exact "nothing changed" test, with no O(n) work
     * to check it.
     */
    private List<ChatMessage> heightList;
    /** Content-space top and height of each row, filled by the measure walk. */
    private float[] rowTop = new float[0];
    private float[] rowHeight = new float[0];
    /** Content-space top of each row's clock divider, NaN when it has none. */
    private float[] dividerTop = new float[0];
    private int heightSize = -1;
    private int heightFrom = -1;
    private float heightWidth = -1.0F;
    private int heightConfig = -1;
    private int heightInterval;
    private long heightReaction = -1L;
    private float heightValue = -1.0F;

    private int firstRowEndingAfter(int from, int end, float top) {
        // Each optional clock divider ends before its own row ends.
        while (from < end) {
            int middle = (from + end) >>> 1;
            if (rowTop[middle] + rowHeight[middle] < top) from = middle + 1;
            else end = middle;
        }
        return from;
    }

    private float measureContentHeight(List<ChatMessage> messages, float width, int from) {
        refreshFontEpoch();
        int config = (AtomChatConfig.get().imageMessagesEnabled ? 1 : 0)
                | (AtomChatConfig.get().compactMessagesEnabled ? 2 : 0)
                | (AtomChatConfig.get().shareCardsEnabled ? 4 : 0)
                | (AtomChatConfig.get().effectiveBubbleStyle().ordinal() << 3);
        long reaction = com.atom.chat.reaction.ReactionClient.revision() + reactionChips.geometryEpoch() * 1_000_003L
                + com.atom.chat.api.card.CardStateStore.revision() * 31L;
        int interval = AtomChatConfig.get().timestampIntervalMinutes;
        boolean stable = heightValue >= 0F && heightList != null && heightFrom == from && heightWidth == width
                && heightConfig == config && heightReaction == reaction && heightInterval == interval;
        if (stable && heightList == messages && heightSize == messages.size()) {
            FrameSegments.count(FrameSegments.Counter.HEIGHT_HIT);
            return heightValue;
        }
        long frameId = FrameSegments.current();
        long started = FrameSegments.start(frameId);
        int start = stable ? MessageTail.start(heightList, messages, heightSize, from) : from;
        float measured = measureContentHeightUncached(messages, width, from, start);
        FrameSegments.end(frameId, FrameSegments.Stage.MEASURE, started);
        FrameSegments.count(FrameSegments.Counter.MEASURED_ROWS, messages.size() - start);
        if (start > from) FrameSegments.count(FrameSegments.Counter.TAIL_REUSED, start - from);
        // The walk itself is what discovers a chip count that changed, so the
        // key is sampled after it: sampling before would re-measure one extra
        // frame every time a chip appeared.
        heightList = messages;
        heightSize = messages.size();
        heightFrom = from;
        heightWidth = width;
        heightConfig = config;
        heightInterval = interval;
        heightReaction = com.atom.chat.reaction.ReactionClient.revision() + reactionChips.geometryEpoch() * 1_000_003L
                + com.atom.chat.api.card.CardStateStore.revision() * 31L;
        heightValue = measured;
        return measured;
    }

    /**
     * One pass over the fold window producing both the content height and the
     * per-row offsets the draw loop walks. The offsets are the same cursor the
     * height accumulates, recorded instead of thrown away: drawing used to
     * re-derive every row's height above the viewport just to know where the
     * visible rows start, which is another full window walk per frame.
     */
    private float measureContentHeightUncached(List<ChatMessage> messages, float width, int from, int start) {
        int size = messages.size();
        if (rowTop.length < size) {
            int capacity = Math.max(size, rowTop.length + rowTop.length / 2);
            rowTop = java.util.Arrays.copyOf(rowTop, capacity);
            rowHeight = java.util.Arrays.copyOf(rowHeight, capacity);
            dividerTop = java.util.Arrays.copyOf(dividerTop, capacity);
        }
        // Restart before the old final divider and recalculate the gap to the new row.
        float contentHeight = start == from ? 0F : Float.isNaN(dividerTop[start]) ? rowTop[start] : dividerTop[start];
        java.util.Arrays.fill(dividerTop, start, size, Float.NaN);
        for (int i = start; i < size; i++) {
            if (dividerBefore(messages, i)) {
                dividerTop[i] = contentHeight;
                contentHeight += TIME_DIVIDER_H + UiTokens.LIST_GAP;
            }
            boolean grouped = isCompactGrouped(messages, i, from);
            rowTop[i] = contentHeight;
            float h = messageHeight(messages.get(i), width, grouped);
            rowHeight[i] = h;
            contentHeight += h;
            boolean nextGrouped = isCompactGrouped(messages, i + 1, from);
            contentHeight += nextGrouped
                    ? MessageGeometry.groupedGap()
                    : UiTokens.LIST_GAP;
        }
        return contentHeight;
    }

    /**
     * Must match what drawMessage/drawImageMessage actually lay out:
     * name band + (quote pill + gap) + bubble; image bubbles are s(140) tall.
     * A grouped continuation omits the name/avatar band.
     */
    private float messageHeight(ChatMessage msg, float maxWidth, boolean grouped) {
        return messageBodyHeight(msg, maxWidth, grouped)
                + reactionChips.extraHeight(msg, Math.max(UiTokens.REACTION_MIN_WIDTH, bubbleMaxWidth(msg, maxWidth)));
    }

    private float messageBodyHeight(ChatMessage msg, float maxWidth, boolean grouped) {
        BubbleKind kind = kindOfCached(msg);
        if (kind == BubbleKind.CARD) {
            return cardHeaderHeight(msg, grouped) + com.atom.chat.card.BuiltInCardRenderer
                    .measure(msg.getCard(), bubbleMaxWidth(msg, maxWidth))[1];
        }
        if (msg.isSystem()) {
            Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
            float lineHeight = SkiaFontRenderer.getHeight(font);
            int lines = wrappedLines(msg, font, maxWidth - UiTokens.BUBBLE_PAD * 2.0F).size();
            return s(2) + Math.max(lineHeight, lines * lineHeight) + UiTokens.SYSTEM_BUBBLE_PAD_Y;
        }
        float quoteH = msg.getQuoteName() != null ? UiTokens.QUOTE_HEIGHT + UiTokens.QUOTE_GAP : 0.0F;
        float band = grouped ? 0.0F : UiTokens.NAME_BAND;
        if (kind == BubbleKind.IMAGE_PLACEHOLDER) {
            Font font = FontManager.messageFont(UiTokens.FONT_QUOTE);
            return band + quoteH
                    + SkiaFontRenderer.getHeight(font) + UiTokens.SYSTEM_BUBBLE_PAD_Y;
        }
        if (kind == BubbleKind.IMAGE) {
            return band + quoteH
                    + Cicodes.imageBubbleSize(Cicodes.parseImageMeta(msg.getRawText()), maxWidth, duplicateReserve(msg))[1];
        }
        Font font = FontManager.messageFont(UiTokens.FONT_BODY);
        float lineHeight = SkiaFontRenderer.getHeight(font);
        float wrapW = Math.max(1F, bubbleMaxWidth(msg, maxWidth) - UiTokens.BUBBLE_PAD * 2F);
        int lines = wrappedLines(msg, font, wrapW).size();
        return band + quoteH + UiTokens.BUBBLE_PAD_Y + Math.max(lineHeight, lines * lineHeight);
    }

    // ------------------------------------------------------------------ text selection

    public List<MessageTextLine> textLinesForHit(MessageHit hit) {
        List<MessageTextLine> out = new ArrayList<>();
        ChatMessage msg = hit.message();
        BubbleKind kind = kindOfCached(msg);
        if (kind == BubbleKind.IMAGE || kind == BubbleKind.IMAGE_PLACEHOLDER || kind == BubbleKind.CARD) {
            return out;
        }
        Font font = FontManager.messageFont(msg.isSystem() ? UiTokens.FONT_QUOTE : UiTokens.FONT_BODY);
        float textMax = Math.max(1F, hit.bubbleWidth() - UiTokens.BUBBLE_PAD * 2.0F);
        // The hit bubble never wraps tighter than the draw-path width (a short
        // bubble is at least one full line wide), so the cached draw wrap and
        // this query produce identical line splits.
        List<RichLine> richLines = wrappedLines(msg, font, textMax);
        List<String> lines = new ArrayList<>();
        for (RichLine line : richLines) {
            lines.add(line.getPlainText());
        }
        if (lines.isEmpty()) {
            return out;
        }
        float lineH = SkiaFontRenderer.getHeight(font);
        float bubbleH = hit.bubbleBottom() - hit.bubbleY();
        float centerY = hit.bubbleY() + bubbleH / 2.0F;
        float blockTop = centerY - lines.size() * lineH / 2.0F;
        float textX = hit.bubbleX() + UiTokens.BUBBLE_PAD;
        for (int i = 0; i < lines.size(); i++) {
            out.add(new MessageTextLine(msg, i, lines.get(i), textX, blockTop + i * lineH, lineH, richLines.get(i)));
        }
        return out;
    }

    private int charAtLine(MessageTextLine line, float mx) {
        Font font = FontManager.messageFont(line.message().isSystem() ? UiTokens.FONT_QUOTE : UiTokens.FONT_BODY);
        return RichTextLayout.caretAt(line.richLine(),
                RichTextRenderer.measurer(font), mx - line.x()) - line.richLine().textStart();
    }

    /**
     * Draws the active selection highlight for one message before its text is
     * drawn, so the glyphs stay readable above the blue block. The range may
     * start or end in another message. Takes the wrapped lines and flattens
     * them to plain text only once a selection exists — without one the whole
     * list draws through here every frame and the plain copies used to be
     * built and thrown away unread.
     */
    private void drawMessageSelection(Canvas canvas, ChatMessage msg, List<RichLine> richLines, float textX,
                                      float centerY, float lineHeight, Font font, ChatBubble.Custom custom) {
        if (richLines.isEmpty() || !hasSelection()) {
            return;
        }
        List<String> lines = new ArrayList<>(richLines.size());
        for (RichLine line : richLines) {
            lines.add(line.getPlainText());
        }
        int[] range = selectionRangeFor(msg, lines.size());
        if (range == null) {
            return;
        }
        int aLine = range[0];
        int aChar = range[1];
        int fLine = range[2];
        int fChar = range[3];
        float totalH = lines.size() * lineHeight;
        float blockTop = centerY - totalH / 2.0F;
        if (custom != null) canvas.save();
        try {
            if (custom != null) custom.clip(canvas);
            for (int i = 0; i < lines.size(); i++) {
                if (i < aLine || i > fLine) {
                    continue;
                }
                int start;
                int end;
                if (aLine == fLine) {
                    start = aChar;
                    end = fChar;
                } else if (i == aLine) {
                    start = aChar;
                    end = lines.get(i).length();
                } else if (i == fLine) {
                    start = 0;
                    end = fChar;
                } else {
                    start = 0;
                    end = lines.get(i).length();
                }
                start = Math.max(0, Math.min(start, lines.get(i).length()));
                end = Math.max(0, Math.min(end, lines.get(i).length()));
                if (start >= end) {
                    continue;
                }
                String line = lines.get(i);
                RichLine richLine = richLines.get(i);
                float x0 = textX + RichTextLayout.advanceTo(richLine,
                        RichTextRenderer.measurer(font), richLine.textStart() + start);
                float x1 = textX + RichTextLayout.advanceTo(richLine,
                        RichTextRenderer.measurer(font), richLine.textStart() + end);
                float y = blockTop + i * lineHeight;
                CornerGeometry.drawRoundedRect(canvas, Math.min(x0,x1), y, Math.max(1.0F, Math.abs(x1 - x0)), lineHeight, s(1), 0xE02D6FD6);
            }
        } finally {
            if (custom != null) canvas.restore();
        }
    }

    /**
     * @return {@code {startLine, startChar, endLine, endCharExclusive}} for this
     *         message within the current selection, or null when the message is
     *         outside the range. An end char of {@link Integer#MAX_VALUE} means
     *         "to the end of the line".
     */
    private int[] selectionRangeFor(ChatMessage msg, int lineCount) {
        if (currentMessages == null || currentMessages.isEmpty() || lineCount <= 0) {
            return null;
        }
        int ai = indexOfIdentity(currentMessages, selectionAnchorMessage);
        int fi = indexOfIdentity(currentMessages, selectionFocusMessage);
        int mi = indexOfIdentity(currentMessages, msg);
        if (ai < 0 || fi < 0 || mi < 0) {
            return null;
        }
        boolean reverse = ai > fi
                || (ai == fi && (selectionAnchorLine > selectionFocusLine
                || (selectionAnchorLine == selectionFocusLine
                && selectionAnchorChar > selectionFocusChar)));
        int startIdx = reverse ? fi : ai;
        int endIdx = reverse ? ai : fi;
        if (mi < startIdx || mi > endIdx) {
            return null;
        }
        ChatMessage startMsg = reverse ? selectionFocusMessage : selectionAnchorMessage;
        ChatMessage endMsg = reverse ? selectionAnchorMessage : selectionFocusMessage;
        int sl = reverse ? selectionFocusLine : selectionAnchorLine;
        int sc = reverse ? selectionFocusChar : selectionAnchorChar;
        int el = reverse ? selectionAnchorLine : selectionFocusLine;
        int ec = reverse ? selectionAnchorChar : selectionFocusChar;
        if (mi == startIdx && mi == endIdx) {
            if (sl > el || (sl == el && sc > ec)) {
                int tmp = sl;
                sl = el;
                el = tmp;
                tmp = sc;
                sc = ec;
                ec = tmp;
            }
            return new int[]{sl, sc, el, ec};
        }
        if (mi == startIdx) {
            return new int[]{sl, sc, lineCount - 1, Integer.MAX_VALUE};
        }
        if (mi == endIdx) {
            return new int[]{0, 0, el, ec};
        }
        return new int[]{0, 0, lineCount - 1, Integer.MAX_VALUE};
    }

    private static int indexOfIdentity(List<ChatMessage> list, ChatMessage target) {
        if (target == null) {
            return -1;
        }
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).sameAs(target)) {
                return i;
            }
        }
        return -1;
    }

    private ClickableSpan findClickableSpan(float mx, float my) {
        // We paint overscan for scrolling. Its text is clipped and must not respond to input.
        if (viewport == null || !viewport.contains(mx, my)) return null;
        for (ClickableSpan s : clickableSpans) {
            if (mx >= s.x() && mx <= s.x() + s.w() && my >= s.y() && my <= s.y() + s.h()) {
                return s;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ tokens

    /**
     * Reserve the scaled E33Chat hat's reach inside the list clip. AtomChat's
     * circular rim keeps its existing s(1.5) inset. Bubbles and hit areas read
     * this same inset so their positions stay aligned with the avatar.
     */
    private static float avatarEdgeInset() {
        return com.atom.chat.ui.MessageGeometry.avatarInset();
    }

    /** Minecraft language lookup for all AtomChat UI copy. */
    private static String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private int accent() {
        return AtomChatConfig.get().accentColor;
    }

    private int ownBubble() {
        return AtomChatConfig.get().ownBubbleColor;
    }

    private int otherBubble() {
        return AtomChatConfig.get().otherBubbleColor;
    }

    private int textPrimary() {
        return AtomChatConfig.get().textPrimaryColor;
    }

    private int textSecondary() {
        return AtomChatConfig.get().textSecondaryColor;
    }

    /** Shared capsule background for system messages, time dividers, quote pills. */
    private int secondaryCapsuleBg() {
        return AtomChatConfig.get().effectiveSecondaryCapsuleBg();
    }

    private int secondaryCapsuleText() {
        return AtomChatConfig.get().secondaryCapsuleText;
    }

    /** Text inside a chat bubble (body rich text and quoted text). */
    private int bubbleText(ChatMessage msg) {
        return msg != null && msg.isOwn()
                ? AtomChatConfig.get().bubbleTextColor
                : AtomChatConfig.get().otherBubbleTextColor;
    }
}
