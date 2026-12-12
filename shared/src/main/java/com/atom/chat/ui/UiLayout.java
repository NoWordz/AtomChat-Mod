package com.atom.chat.ui;

import com.atom.chat.api.ui.ComposerUi;

import java.util.List;


import com.atom.lib.design.atomchat.UiTokens;
/**
 * Pure layout math: given the panel rect, derives every chrome rect. Rendering
 * (AtomChatScreen.drawPanel) and input hit-testing (mouseClicked/mouseScrolled)
 * must both read from here so the two can never drift, and tests can verify
 * geometry without launching the game.
 */
public final class UiLayout {
    /**
     * Which chrome a page gets:
     * <ul>
     *   <li>{@code CHAT} — composer at the bottom, no tab bar (world/private).</li>
     *   <li>{@code ROOT} — bottom tab bar, no composer (chat list / settings home).</li>
     *   <li>{@code DETAIL} — neither: the list runs to the panel bottom, and the
     *       header's back affordance is the only way out (settings sub-pages).</li>
     * </ul>
     */
    public enum Mode { CHAT, ROOT, DETAIL }

    // Layout is immutable. Retain one geometry per page kind, never a history of drag/zoom sizes.
    private static final ThreadLocal<UiLayout[]> RECENT = ThreadLocal.withInitial(() -> new UiLayout[3]);
    private final boolean docked;
    private final float statusHeight;
    private final Rect panelRect;

    private static UiLayout geometry(float x, float y, float w, float h, float extra, float reply,
                                     Mode mode, boolean docked, float status) {
        // Extensions can change button order, visibility and spacing between calls.
        if (mode == Mode.CHAT && ComposerUi.hasButtonLayoutEdits()) {
            return new UiLayout(x, y, w, h, extra, reply, mode, docked, status);
        }
        var recent = RECENT.get();
        var last = recent[mode.ordinal()];
        if (last != null && last.panelX == x && last.panelY == y && last.panelW == w && last.panelH == h
                && last.inputExtraH == extra && last.replyH == reply && last.docked == docked
                && last.statusHeight == status && !last.customComposerButtons) return last;
        return recent[mode.ordinal()] = new UiLayout(x, y, w, h, extra, reply, mode, docked, status);
    }

    public final float panelX;
    public final float panelY;
    public final float panelW;
    public final float panelH;
    /** Extra height currently added to the input bar while the text wraps. */
    public final float inputExtraH;
    /** Reserved height for the reply banner (0 when no quote is pending). */
    public final float replyH;

    public final Rect header;
    /** Bottom tab bar (root pages only; zero-size on detail pages). */
    public final Rect tabBar;
    /**
     * Section-chip bar on a settings detail page; zero-size elsewhere. Same
     * "one row of equal cells inside a padded bar" shape as {@link #tabBar}, so
     * the chips inherit the shell's spacing instead of inventing their own.
     */
    public final Rect chipBar;
    public final Rect list;
    public final Rect replyBar;
    public final Rect inputBar;
    /** Reserved inline status for a borrowed composer, never a second panel. */
    public final Rect searchStatus;
    public final Rect imageBtn;
    public final Rect emojiBtn;
    public final Rect sendBtn;
    /** Quick-phrase toggle: fourth button between emoji and send. */
    public final Rect phraseBtn;
    /** Button values and exact hit rectangles, in the resolved layout order. */
    public final List<ComposerButtonLayout.Slot> composerButtons;
    private final boolean customComposerButtons;
    /** Vertical center of the input text's FIRST visible line. */
    public final float inputTextCenterY;

    private UiLayout(float panelX, float panelY, float panelW, float panelH, float inputExtraH, float replyH, Mode mode, boolean docked) {
        this(panelX, panelY, panelW, panelH, inputExtraH, replyH, mode, docked, 0);
    }
    private UiLayout(float panelX, float panelY, float panelW, float panelH, float inputExtraH, float replyH, Mode mode, boolean docked, float statusH) {
        this.docked = docked;
        this.statusHeight = statusH;
        this.panelRect = new Rect(panelX, panelY, panelW, panelH);
        this.panelX = panelX;
        this.panelY = panelY;
        this.panelW = panelW;
        this.panelH = panelH;
        this.inputExtraH = Math.max(0.0F, inputExtraH);
        this.replyH = Math.max(0.0F, replyH);

        // Header is an inset card (same style as the input bar); its edge gap
        // mirrors PANEL_BOTTOM_PAD so top and bottom breathing space match.
        float chromePad = docked ? 0F : UiTokens.LIST_PAD_X;
        float bottomPad = docked ? 0F : UiTokens.PANEL_BOTTOM_PAD;
        this.header = new Rect(panelX + chromePad, panelY + bottomPad,
                panelW - chromePad * 2.0F, UiTokens.HEADER_HEIGHT);
        float listTop = this.header.bottom() + UiTokens.PANEL_TOP_GAP;
        // The message list's visible area ends at the CURRENT input bar top, so
        // when the draft wraps to a second line the list gives up exactly the
        // height the bar gains. Content is therefore never painted underneath
        // the translucent composer — no images can ghost through it.
        customComposerButtons = mode == Mode.CHAT && ComposerUi.hasButtonLayoutEdits();
        var spacing = customComposerButtons ? ComposerUi.spacing() : null;
        float controlW = Math.max(0.0F, panelW - chromePad * 2.0F
                - UiTokens.EDGE_CONTROL_INSET - UiTokens.INPUT_ROW_PAD);
        int keysPerRow = Math.max(1, Math.min(3, (int) ((controlW + UiTokens.COMPOSER_KEY_GAP)
                / (UiTokens.ACTION_BUTTON_SIZE + UiTokens.COMPOSER_KEY_GAP))));
        float keysW = UiTokens.ACTION_BUTTON_SIZE * 3.0F + UiTokens.COMPOSER_KEY_GAP * 2.0F;
        boolean separateSend = keysPerRow < 3 || keysW + UiTokens.COMPOSER_KEY_GAP
                + UiTokens.ACTION_BUTTON_SIZE > controlW;
        int extraButtonRows = separateSend ? (3 + keysPerRow - 1) / keysPerRow : 0;
        var buttons = spacing == null ? null : ComposerButtonLayout.resolve(
                Math.max(0F, panelW - chromePad * 2F - spacing.leadingInset() - spacing.trailingInset()), spacing);
        float buttonExtraH = buttons != null ? buttons.extraHeight()
                : extraButtonRows * (UiTokens.INPUT_ROW_H + UiTokens.COMPOSER_KEY_GAP);
        float inputH = UiTokens.INPUT_HEIGHT + this.inputExtraH + buttonExtraH;
        float inputY = panelY + panelH - inputH - bottomPad;

        this.tabBar = mode == Mode.ROOT
                ? new Rect(panelX + chromePad,
                panelY + panelH - UiTokens.TAB_BAR_H - bottomPad,
                panelW - chromePad * 2.0F,
                UiTokens.TAB_BAR_H)
                : new Rect(0, 0, 0, 0);
        float bottomOfContent = switch (mode) {
            case CHAT -> inputY - statusH;
            case ROOT -> this.tabBar.y();
            // Detail pages use the same outer profile as the left and right
            // edges. Their scroll content then adds ROW_CLIP_INSET below the
            // last card, so the visible breathing room is equal on three
            // sides and the card can still grow under the hover spring.
            case DETAIL -> panelY + panelH - UiTokens.LIST_PAD_X;
        };
        this.list = new Rect(listColumnX(panelX), listTop,
                listColumnW(panelW),
                Math.max(0.0F, bottomOfContent - listTop));

        // Section chips share the tab bar's shape: a full-width bar of equal
        // cells with TAB_EDGE_PAD inside, so chip spacing and alignment come
        // from the same tokens the bottom tabs use. Detail pages only.
        this.chipBar = mode == Mode.DETAIL
                ? new Rect(this.list.x(), this.list.y(), this.list.w(),
                UiTokens.CHIP_PILL_H + UiTokens.TAB_EDGE_PAD * 2.0F)
                : new Rect(0, 0, 0, 0);

        if (mode == Mode.CHAT) {
            float replyY = inputY - this.replyH - statusH;
            this.searchStatus = new Rect(panelX + chromePad, inputY - statusH, panelW - chromePad * 2, statusH);
            this.replyBar = this.replyH > 0.0F
                    ? new Rect(panelX + chromePad, replyY,
                    panelW - chromePad * 2.0F, this.replyH)
                    : new Rect(panelX + chromePad, replyY, 0.0F, 0.0F);
            this.inputBar = new Rect(panelX + chromePad, inputY,
                    panelW - chromePad * 2.0F, inputH);

            if (buttons == null) {
                this.composerButtons = List.of();
                // Two families, two spacing systems, one row. The three square keys
                // belong to the header action family and take that family's edge
                // inset: EDGE_CONTROL_INSET off the bar's left edge and off its top,
                // exactly like the back / filter keys sit in the header card. Send
                // deliberately keeps its own designed gap instead — INPUT_ROW_PAD
                // between the capsule and the bar's right edge, kept from the
                // shipped design rather than unified with the keys.
                float rowLeft = inputBar.x + UiTokens.EDGE_CONTROL_INSET;
                float rowRight = inputBar.x + inputBar.w - UiTokens.INPUT_ROW_PAD;
                // One axis for two heights. The row is as tall as its taller family
                // (the action square), and the shorter Send capsule centres on that
                // axis, so the two shapes read as one line instead of each being
                // pinned to the other's top edge. Anchoring the axis to the taller
                // family keeps EDGE_CONTROL_INSET as the real gap between the key
                // band and the bar's top edge whatever either family measures.
                float rowCenterY = inputBar.y + UiTokens.EDGE_CONTROL_INSET + UiTokens.INPUT_ROW_H / 2.0F;
                float keyTop = rowCenterY - UiTokens.ACTION_BUTTON_SIZE / 2.0F;
                float sendTop = rowCenterY - UiTokens.BUTTON_H / 2.0F;
                this.imageBtn = new Rect(rowLeft, keyTop,
                        UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE);
                this.emojiBtn = new Rect(
                        rowLeft + (1 % keysPerRow) * (UiTokens.ACTION_BUTTON_SIZE + UiTokens.COMPOSER_KEY_GAP),
                        keyTop + (1 / keysPerRow) * (UiTokens.INPUT_ROW_H + UiTokens.COMPOSER_KEY_GAP),
                        UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE);
                this.phraseBtn = new Rect(
                        rowLeft + (2 % keysPerRow) * (UiTokens.ACTION_BUTTON_SIZE + UiTokens.COMPOSER_KEY_GAP),
                        keyTop + (2 / keysPerRow) * (UiTokens.INPUT_ROW_H + UiTokens.COMPOSER_KEY_GAP),
                        UiTokens.ACTION_BUTTON_SIZE, UiTokens.ACTION_BUTTON_SIZE);
                // Send keeps the wider, shorter capsule and is centred on the same
                // axis; rowRight has already given up INPUT_ROW_PAD, so subtracting
                // only BUTTON_W leaves exactly that much on the right.
                float sendW = separateSend ? Math.min(UiTokens.BUTTON_W, controlW)
                        : Math.min(UiTokens.BUTTON_W, controlW - keysW - UiTokens.COMPOSER_KEY_GAP);
                this.sendBtn = new Rect(rowRight - sendW, sendTop + buttonExtraH,
                        Math.max(0.0F, sendW), UiTokens.BUTTON_H);
            } else {
                float rowLeft = inputBar.x + spacing.leadingInset();
                float rowTop = inputBar.y + UiTokens.EDGE_CONTROL_INSET;
                this.composerButtons = buttons.slots().stream().map(slot -> {
                    Rect rect = slot.rect();
                    return new ComposerButtonLayout.Slot(slot.id(), slot.button(),
                            new Rect(rowLeft + rect.x(), rowTop + rect.y(), rect.w(), rect.h()));
                }).toList();
                this.imageBtn = composerRect(ComposerUi.TOOLS_BUTTON);
                this.emojiBtn = composerRect(ComposerUi.EMOJI_BUTTON);
                this.phraseBtn = composerRect(ComposerUi.QUICK_PHRASES_BUTTON);
                this.sendBtn = composerRect(ComposerUi.SEND_BUTTON);
            }

            // The first line's centre sits at the middle of the text band, built
            // from the band's own parts (key inset, row band, half the band) —
            // the band starts directly under the key band — rather than from a
            // button's height, so neither family can push it by
            // measuring differently. That reference is pinned to the bar's top
            // while the bar grows upward, so a second line lands where the first
            // one was and the first one rides up; INPUT_HEIGHT carries the row's
            // growth, which keeps the whole block on the screen pixels it has
            // always occupied.
            this.inputTextCenterY = inputBar.y + UiTokens.EDGE_CONTROL_INSET
                    + UiTokens.INPUT_ROW_H + buttonExtraH + UiTokens.INPUT_TEXT_BAND / 2.0F;
        } else {
            this.searchStatus = new Rect(0, 0, 0, 0);
            this.replyBar = new Rect(0, 0, 0, 0);
            this.inputBar = new Rect(0, 0, 0, 0);
            this.imageBtn = new Rect(0, 0, 0, 0);
            this.emojiBtn = new Rect(0, 0, 0, 0);
            this.sendBtn = new Rect(0, 0, 0, 0);
            this.phraseBtn = new Rect(0, 0, 0, 0);
            this.composerButtons = List.of();
            this.inputTextCenterY = 0.0F;
        }
    }

    private Rect composerRect(String id) {
        for (var slot : composerButtons) {
            if (slot.id().equals(id)) return slot.rect();
        }
        return new Rect(0, 0, 0, 0);
    }

    public boolean builtInComposerButton(String id) {
        if (!customComposerButtons) {
            return switch (id) {
                case ComposerUi.TOOLS_BUTTON -> imageBtn.w() > 0;
                case ComposerUi.EMOJI_BUTTON -> emojiBtn.w() > 0;
                case ComposerUi.QUICK_PHRASES_BUTTON -> phraseBtn.w() > 0;
                case ComposerUi.SEND_BUTTON -> sendBtn.w() > 0;
                default -> false;
            };
        }
        for (var slot : composerButtons) {
            if (slot.id().equals(id)) return slot.builtIn() && slot.rect().w() > 0;
        }
        return false;
    }

    /**
     * One equal cell inside {@link #chipBar}, inset on all four sides exactly
     * like the bottom tab bar's capsule. Rendering and hit-testing both call
     * this, so a chip can never drift from where it is drawn.
     */
    public Rect chipRect(int index, int count) {
        if (index < 0 || count <= 0 || chipBar.w() <= 0.0F) {
            return new Rect(0, 0, 0, 0);
        }
        float cellW = chipBar.w() / count;
        float inset = UiTokens.TAB_EDGE_PAD;
        return new Rect(chipBar.x() + cellW * index + inset, chipBar.y() + inset,
                cellW - inset * 2.0F, chipBar.h() - inset * 2.0F);
    }

    /**
     * Left edge of a card inside the list content column, and the column's width:
     * the content column inset on each side by {@link UiTokens#ROW_CLIP_INSET},
     * the clearance a hover-scaled card needs so the clip cannot shear its rounded
     * ends flat.
     *
     * <p>One rule, two readers. The conversation list's row cards and the
     * notification banner both take their x and width from here instead of each
     * building an equal-looking expression: the banner is handed the panel rect
     * rather than a {@link UiLayout} (its caller owns the signature), so it cannot
     * read {@link #list} directly, and a copy of this arithmetic on that side is
     * exactly how the banner came to wear a width no other surface in the shell
     * uses. UiLayoutTest binds these values to {@link #list} plus
     * {@code ROW_CLIP_INSET} so the panel-derived form and the layout can never
     * drift apart.
     */
    public static float cardColumnX(float panelX) {
        return listColumnX(panelX) + UiTokens.ROW_CLIP_INSET;
    }

    public Rect jumpLatest() {
        float size = LayoutTokens.JUMP_SIZE;
        float inset = LayoutTokens.JUMP_EDGE_INSET;
        return new Rect(list.right() - size - inset,
                list.bottom() - size - inset, size, size);
    }

    /** Width of a card inside the list content column; see {@link #cardColumnX}. */
    public static float cardColumnW(float panelW) {
        return listColumnW(panelW) - UiTokens.ROW_CLIP_INSET * 2.0F;
    }

    /**
     * Left edge of the list content column inside the panel, and its width. The
     * constructor builds {@link #list} from these two, and the notification banner
     * (which never receives a {@link UiLayout}) reaches the same column through
     * them, so the one definition has one reader per shape.
     */
    private static float listColumnX(float panelX) {
        return panelX + UiTokens.LIST_PAD_X;
    }

    /** Width of the list content column inside the panel; see {@link #listColumnX}. */
    private static float listColumnW(float panelW) {
        return panelW - UiTokens.LIST_PAD_X * 2.0F;
    }

    public static UiLayout of(float panelX, float panelY, float panelW, float panelH) {
        return of(panelX, panelY, panelW, panelH, 0F, 0F);
    }

    public static UiLayout of(float panelX, float panelY, float panelW, float panelH, float inputExtraH) {
        return of(panelX, panelY, panelW, panelH, inputExtraH, 0.0F);
    }

    public static UiLayout of(float panelX, float panelY, float panelW, float panelH, float inputExtraH, float replyH) {
        return of(panelX, panelY, panelW, panelH, inputExtraH, replyH, false);
    }

    public static UiLayout of(float panelX, float panelY, float panelW, float panelH, float inputExtraH, float replyH, boolean docked) {
        return geometry(panelX, panelY, panelW, panelH, inputExtraH, replyH, Mode.CHAT, docked, 0);
    }
    public static UiLayout of(float panelX, float panelY, float panelW, float panelH, float inputExtraH, float replyH, boolean docked, boolean search) {
        return geometry(panelX, panelY, panelW, panelH, inputExtraH, replyH, Mode.CHAT, docked, search ? UiTokens.SEARCH_STATUS_HEIGHT : 0);
    }

    public static UiLayout ofRoot(float panelX, float panelY, float panelW, float panelH) {
        return ofRoot(panelX, panelY, panelW, panelH, false);
    }

    public static UiLayout ofRoot(float panelX, float panelY, float panelW, float panelH, boolean docked) {
        return geometry(panelX, panelY, panelW, panelH, 0.0F, 0.0F, Mode.ROOT, docked, 0);
    }

    /**
     * A pushed page with no composer and no tab bar: the list keeps the height
     * the root layout would have handed to the tab bar.
     */
    public static UiLayout ofDetail(float panelX, float panelY, float panelW, float panelH) {
        return ofDetail(panelX, panelY, panelW, panelH, false);
    }

    public static UiLayout ofDetail(float panelX, float panelY, float panelW, float panelH, boolean docked) {
        return geometry(panelX, panelY, panelW, panelH, 0.0F, 0.0F, Mode.DETAIL, docked, 0);
    }

    public Rect rect() {
        return panelRect;
    }

    /**
     * Width the input text may occupy. Independent of how tall the bar is, so
     * it is safe to query before the wrap (and therefore the extra height) is
     * recomputed.
     */
    public float inputTextMaxWidth() {
        return inputBar.w() - UiTokens.INPUT_TEXT_X * 2.0F;
    }
    public float inputTextX() { return inputBar.x() + UiTokens.INPUT_TEXT_X; }

    public record Rect(float x, float y, float w, float h) {
        public float right() {
            return x + w;
        }

        public float bottom() {
            return y + h;
        }

        public boolean contains(float px, float py) {
            return px >= x && px <= right() && py >= y && py <= bottom();
        }

        public boolean contains(Rect other) {
            return other.x >= x && other.right() <= right() && other.y >= y && other.bottom() <= bottom();
        }
    }
}
