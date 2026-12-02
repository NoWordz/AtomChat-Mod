package com.atom.chat.page;

import com.atom.chat.render.ScrollEdgeFade;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.api.ui.ProfileUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.avatar.AvatarStore;
import com.atom.chat.banner.BannerImage;
import com.atom.chat.banner.BannerStore;
import com.atom.chat.chat.BlockList;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.font.FontManager;
import com.atom.chat.image.PlayerAvatar;
import com.atom.chat.render.SkiaImages;
import com.atom.chat.nav.PageNavAxis;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.render.CardShadowReach;
import com.atom.chat.render.OutlineIconBounds;
import com.atom.chat.ui.Animations;
import com.atom.lib.design.atomchat.AppIcons;
import com.atom.chat.ui.MenuPopup;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.PressScale;
import com.atom.chat.ui.TablerIcons;
import com.atom.chat.ui.UiMotion;
import com.atom.chat.ui.UiSpring;
import com.atom.chat.ui.UiStagger;
import com.atom.lib.design.atomchat.UiTokens;
import static com.atom.lib.design.atomchat.UiTokens.s;
import io.github.humbleui.skija.Canvas;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.stat.Stat;
import net.minecraft.stat.StatHandler;
import net.minecraft.stat.Stats;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.PaintStrokeCap;
import io.github.humbleui.skija.PaintStrokeJoin;
import io.github.humbleui.skija.Path;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.types.Rect;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Profile root page, QQ-home style, banner-card pass (2026-10): a hero banner
 * CARD inset from the panel edges — the custom banner photo cover-cropped,
 * the enlarged pixelated skin face on someone else's page, or the accent ->
 * panelBg gradient — melting into the panel through a bottom gradient, with
 * the circular avatar straddling the card's bottom edge behind a panelBg
 * divider ring plus an outer rim, the name and the signature line under it,
 * a row of three independent stat tiles (icon left, value + label right), the
 * info rows merged into ONE card with hairline dividers, and a bottom
 * identity card sized to its content (UUID row, plus the blocked marker row
 * when blocked) — the page ends where the card ends.
 *
 * <p>The signature line is the QQ personality signature: on the local
 * player's page it shows {@code config.playerSignature} and clicking it
 * borrows the shell's composer field as the IME carrier (same mechanism as
 * the quick-phrase editor) — Enter commits, Esc cancels. On someone else's
 * page it is a non-editable placeholder line.</p>
 *
 * <p>The local AtomChat avatar supports editing, hover and bounce.
 * E33Chat and other players remain read-only, with the skin face and outset hat.
 * Avatar and former edit-badge hits are consumed before banner editing.
 * The local banner still supports click-to-pick and right-click-to-clear.</p>
 */
public final class ProfilePage {
    /** Actions the shell performs on behalf of this page. */
    public interface Handler {
        void openAvatarPicker();

        void clearAvatar();

        /**
         * Opens the system image picker for the profile banner card (local
         * player only); the shell copies the pick into
         * {@code <gameDir>/atomchat/banner.*} and the page hot-loads it.
         */
        void openBannerPicker();

        /**
         * Deletes the custom banner file — delete image = off; the banner
         * falls back to its accent gradient.
         */
        void clearBanner();

        /** Copies text; returns whether the clipboard write succeeded. */
        boolean copyText(String text);

        /**
         * Borrows the composer field as the signature editor's IME carrier:
         * save the composer draft, load the current signature into the field
         * and focus it. The page flips into its editing draw afterwards.
         */
        void beginSignatureEdit();

        /**
         * Releases the borrowed field; {@code commit=true} saves the field
         * text back to {@code config.playerSignature} (and persists), either
         * way the composer draft is restored.
         */
        void endSignatureEdit(boolean commit);
    }

    /**
     * Operator lookup for the role row. Vanilla 1.21.1 only syncs the local
     * player's own permission level (via entity status 24-28 on join/op), so
     * the default resolver answers for self only and returns {@code null}
     * (unknown) for everyone else — the row is hidden rather than guessed.
     * A future server companion plugs in here to resolve every player.
     */
    public interface RoleResolver {
        Boolean isOperator(UUID uuid, String name);
    }

    private final Handler handler;

    private final AvatarStore avatarStore;
    private float avatarHover, badgeHover, menuAnim;
    private final PressScale avatarScale = PressScale.bounce();
    private final PressScale badgeScale = PressScale.bounce();
    private final Map<String, Float> menuItemHover = new HashMap<>();
    private final Map<String, PressScale> menuItemScale = new HashMap<>();
    private boolean avatarMenuOpen;
    private static final long CLEAR_ARM_MS = 3000L;
    private boolean clearArmed;
    private long clearArmedAt;
    private com.atom.chat.config.AtomChatConfig.AvatarStyle avatarInteractionStyle;

    private boolean avatarEditable() {
        return subjectIsSelf() && !PlayerAvatar.isE33Chat();
    }

    private void resetAvatarInteraction() {
        avatarMenuOpen = false;
        clearArmed = false;
        clearArmedAt = 0;
        avatarHover = badgeHover = menuAnim = 0.0F;
        menuItemHover.clear();
        avatarScale.update(false, false, 0, false, UiTokens.PROFILE_AVATAR);
        badgeScale.update(false, false, 0, false, UiTokens.PROFILE_EDIT_BADGE);
        for (PressScale scale : menuItemScale.values()) {
            scale.update(false, false, 0, false, UiTokens.MENU_W);
        }
    }

    private void syncAvatarInteraction() {
        var style = com.atom.chat.config.AtomChatConfig.get().effectiveAvatarStyle();
        if (style != avatarInteractionStyle) {
            resetAvatarInteraction();
            avatarInteractionStyle = style;
        }
    }

    /** Session start (client JOIN); 0 = unknown. */
    private static volatile long sessionStartMs;
    /** Cached stat totals; the synced-stat sum runs at most once a second. */
    private long statsCacheMs;
    private StatTotals statsCache;
    /**
     * Whose profile is shown; {@code null} means the local player. Reserved
     * for the planned "tap a player avatar to open their profile" navigation —
     * the data layer is already subject-parameterised.
     */
    private PlayerRef subject;
    private RoleResolver roleResolver;

    private long lastFrameMs = System.currentTimeMillis();
    /** Page-entrance stagger over the page's blocks (a tab arrival re-arms it). */
    private final UiStagger.Entrance entrance = new UiStagger.Entrance();

    /** Arms the block entrance — the screen calls this on a tab arrival. */
    public void markEntered() {
        markEntered(UiStagger.frameTimeMillis());
    }

    public void markEntered(long nowMs) {
        entrance.markEntered(nowMs);
        staggerHits.clear();
    }
    private final com.atom.chat.ui.StaggerHitMap staggerHits = new com.atom.chat.ui.StaggerHitMap();
    public com.atom.chat.ui.StaggerHitMap staggerHits() { return staggerHits; }


    /**
     * One block of the page inside its entrance slot: the fade and the lift come
     * from the same progress, and a settled slot skips both the layer and the
     * translate (so a resting frame costs exactly what it used to).
     */
    private void drawStaggered(Canvas canvas, UiLayout layout, long now, int slot,
                               UiLayout.Rect band, Runnable block) {
        float alpha = UiStagger.itemAlpha(entrance, slot, now);
        UiStagger.Axis hitAxis = PageNavAxis.current();
        staggerHits.add(band, alpha >= .995F ? 0 : UiStagger.itemStyleSlidePx(entrance, slot, now, hitAxis),
                alpha >= .995F ? 0 : UiStagger.itemRise(entrance, slot, now, hitAxis),
                alpha >= .995F ? 1 : UiStagger.itemStyleZoomScale(entrance, slot, now, hitAxis),
                layout.list.x() + layout.list.w() / 2, layout.list.y() + layout.list.h() / 2);
        if (alpha >= 0.995F) {
            block.run();
            return;
        }
        // The style channel rides the slot's own progress, and the axis decides
        // which channels may move: SLIDE drifts the block in from the right,
        // ZOOM lifts it and settles it from 0.97 around the page's content band
        // (a block is a full-width section, so the band IS its bounds).
        UiStagger.Axis axis = PageNavAxis.current();
        float rise = UiStagger.itemRise(entrance, slot, now, axis);
        float driftDx = UiStagger.itemStyleSlidePx(entrance, slot, now, axis);
        float maskOpacity = com.atom.chat.render.CardBackdrop.pushMaskOpacity(alpha);
        canvas.save();
        try {
            try (Paint layer = new Paint().setAlphaf(alpha)) {
                // The viewport padded by the shadow's reach, and by whichever
                // travel this axis still owes. The content is only ever pushed
                // right and down from its slot, so the extra room is on the
                // right and bottom. The old rect grew upward instead and
                // shaved the bottom shadow tail off by the whole lift.
                canvas.saveLayer(CardShadowReach.layerRect(
                        layout.list.x(), layout.list.y(),
                        layout.list.w(), layout.list.h(), rise, driftDx), layer);
                canvas.translate(0.0F, rise);
                if (axis == UiStagger.Axis.VERTICAL) {
                    com.atom.chat.ui.PanelOpenMotion.applyLayerScale(canvas,
                            new UiLayout.Rect(layout.list.x(), layout.list.y(),
                                    layout.list.w(), layout.list.h()),
                            UiStagger.itemStyleZoomScale(entrance, slot, now, axis));
                } else if (driftDx != 0.0F) {
                    canvas.translate(driftDx, 0.0F);
                }
                block.run();
                canvas.restore();
            }
        } finally {
            com.atom.chat.render.CardBackdrop.restoreMaskOpacity(maskOpacity);
            canvas.restore();
        }
    }

    /** Hover scrim on the banner card (local player's page only). */
    private float bannerHover;
    /**
     * Per-row hover wash alpha, keyed by row index. Each row approaches its
     * own target every frame (the {@link #copyHover} state machine), so the
     * pointer leaving fades the wash out instead of cutting it hard to zero.
     * Since the info-card pass the rows share one card, so the wash is a
     * band inside it (clipped to the card's rounding) rather than a card of
     * its own.
     */
    private final java.util.Map<Integer, Float> rowHover = new java.util.HashMap<>();
    /** Per-tile hover wash alpha, keyed by tile index (draw-only language). */
    private final java.util.Map<Integer, Float> tileHover = new java.util.HashMap<>();
    /** Per-tile hover bounce, keyed by tile index (draw-only; hit tests keep unscaled geometry). */
    private final java.util.Map<Integer, PressScale> tileBounce = new java.util.HashMap<>();
    /**
     * The info card's ONE bounce: the whole card scales as a single surface
     * (the settings about-page's third-party card language). Draw-only —
     * hit tests keep the unscaled geometry.
     */
    private final PressScale infoCardScale = PressScale.bounce();
    private final PressScale identityCardScale = PressScale.bounce();
    private float identityHover, identityPulse;

    private static int accentColor() {
        return com.atom.chat.config.AtomChatConfig.get().accentColor;
    }

    /** The configured panel background's RGB (alpha dropped for re-alphaing). */
    private static int panelRgb() {
        return com.atom.chat.config.AtomChatConfig.get().panelBgColor & 0xFFFFFF;
    }

    // ---- signature line -------------------------------------------------

    /**
     * Signature-edit state. The composer field is borrowed through the
     * {@link Handler} pair; the shell pushes the field's live text here every
     * frame via {@link #setSignatureDraft} so the line can draw it, and the
     * page itself never touches the config — the commit goes through
     * {@code Handler.endSignatureEdit(true)}.
     */
    private boolean signatureEditing;
    private String signatureDraft = "";
    private boolean signatureFieldFocused;
    /** Hover brighten for the signature line (self, not editing). */
    private float signatureHover;

    public boolean isSignatureEditing() {
        return signatureEditing;
    }

    /** Called by the shell right after it focused the borrowed field. */
    public void beginSignatureEdit() {
        signatureEditing = true;
        signatureFieldFocused = true;
    }

    /**
     * Ends the edit; {@code commit=true} hands the field text to the shell
     * for the config write-back. No-op when not editing (the shell's key
     * handler and the blur paths can both land here).
     */
    public void endSignatureEdit(boolean commit) {
        if (!signatureEditing) {
            return;
        }
        signatureEditing = false;
        handler.endSignatureEdit(commit);
    }

    /** Per-frame feed of the borrowed field's text and focus state. */
    public void setSignatureDraft(String text, boolean fieldFocused) {
        if (!signatureEditing) {
            return;
        }
        signatureDraft = text == null ? "" : text;
        signatureFieldFocused = fieldFocused;
    }

    /** The signature shown for the current subject; others get none. */
    private String signatureOfSubject() {
        if (!subjectIsSelf()) {
            return com.atom.chat.profile.ProfileSync.record(subjectUuid()).signature();
        }
        String sig = com.atom.chat.config.AtomChatConfig.get().playerSignature;
        return sig == null ? "" : sig;
    }

    /** Per-row/tile copy-button hover alpha (key: row index, 100+i = tile index). */
    private final java.util.Map<Integer, Float> copyHover = new java.util.HashMap<>();
    /** Copy-button bounce, keyed exactly like {@link #copyHover}. */
    private final java.util.Map<Integer, PressScale> copyScale = new java.util.HashMap<>();
    /** Copy feedback: which button shows the check and until when. */
    private long copiedUntil;
    private int copiedKey = -1;
    /** Last frame's pointer + delta, reused by the copy-button hover draw. */
    private float lastVmx;
    private float lastVmy;
    private float lastDtMs;
    /**
     * The identity card's UUID row owns the one copy button now (the name and
     * UUID info rows moved into the card / off the page in the QQ-home pass).
     */
    private static final int UUID_COPY_KEY = 0;
    private static final long COPIED_FEEDBACK_MS = 1_200L;
    private static final Path ROW_COPY_ICON = TablerIcons.COPY;

    /** Copy button docked right after the identity card's UUID label. */
    private UiLayout.Rect copyButtonRect(UiLayout.Rect card) {
        Font labelFont = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        float labelW = SkiaFontRenderer.getStringWidth(labelFont, tr("atomchat.profile.uuid"));
        float size = s(22);
        float cy = card.y() + UiTokens.PROFILE_ROW_PAD + UiTokens.PROFILE_ROW_H / 2.0F;
        return new UiLayout.Rect(
                card.x() + UiTokens.PROFILE_ROW_PAD + labelW + s(8),
                cy - size / 2.0F,
                size, size);
    }

    /**
     * Copy button with hover language identical to the shell back button
     * (inset rounded-square wash). While the copied feedback window is up the
     * glyph flips to a check mark in the accent colour plus a "已复制" hint.
     */
    private void drawCopyButton(Canvas canvas, UiLayout.Rect card, float dtMs) {
        UiLayout.Rect button = copyButtonRect(card);
        boolean copied = copiedKey == UUID_COPY_KEY && System.currentTimeMillis() < copiedUntil;
        boolean hovered = !copied && button.contains(lastVmx, lastVmy);
        float alpha = copyHover.computeIfAbsent(UUID_COPY_KEY, k -> 0.0F);
        alpha = UiMotion.approach(alpha, hovered ? 1.0F : 0.0F, dtMs, UiMotion.HOVER_MS);
        copyHover.put(UUID_COPY_KEY, alpha);
        PressScale copyPress = copyScale.computeIfAbsent(UUID_COPY_KEY, k -> PressScale.bounce());
        copyPress.update(hovered, false, dtMs, Animations.enabled(), button.w());
        copyPress.begin(canvas, button.x() + button.w() / 2.0F, button.y() + button.h() / 2.0F);
        try {
            if (alpha > 0.01F) {
                float inset = s(3);
                // Unified hover language: the accent-dyed, polarity-adaptive
                // cardHover wash (same family as the card it sits in). The old
                // white-90 wash was a light-theme-only habit that lost the theme
                // colour on hover.
                CornerGeometry.drawRoundedRect(canvas, button.x() + inset, button.y() + inset,
                        button.w() - inset * 2.0F, button.h() - inset * 2.0F, UiTokens.radius(8, AtomChatAppearance.theme()),
                        UiTokens.cardHover(alpha, AtomChatAppearance.theme()));
            }
            // The icon follows the secondary text ink (explicit user call): the
            // hue comes with the text colour setting, alpha only rebalances its
            // presence across the hover.
            int iconColor = UiTokens.iconSecondary(210.0F + 45.0F * alpha, AtomChatAppearance.theme());
            float cx = button.x() + button.w() / 2.0F;
            float cy = button.y() + button.h() / 2.0F;
            if (copied) {
                // Check glyph centred, then the hint hugs it with a fixed 4px gap.
                io.github.humbleui.skija.Path check = com.atom.lib.design.atomchat.AppIcons.ICON_CHECK_PATH;
                Rect b = check.getBounds();
                float sc = s(12) / Math.max(b.getWidth(), b.getHeight());
                try (Paint paint = new Paint().setAntiAlias(true)
                        .setColor(accentColor())
                        .setMode(PaintMode.STROKE)
                        // The canvas scales after the paint is built: divide the
                        // stroke by the scale or the glyph draws ~1.4x too thick.
                        .setStrokeWidth(s(1.8F) / sc)
                        .setStrokeCap(PaintStrokeCap.ROUND)
                        .setStrokeJoin(PaintStrokeJoin.ROUND)) {
                    canvas.save();
                    canvas.translate(cx - (b.getLeft() + b.getRight()) / 2.0F * sc,
                            cy - (b.getTop() + b.getBottom()) / 2.0F * sc);
                    canvas.scale(sc, sc);
                    canvas.drawPath(check, paint);
                    canvas.restore();
                }
                Font hintFont = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
                SkiaFontRenderer.drawText(canvas, hintFont, tr("atomchat.settings.color.copied"),
                        cx + s(12) / 2.0F + s(4),
                        SkiaFontRenderer.centerBaselineY(hintFont, cy),
                        accentColor());
                return;
            }
            Rect copyBounds = OutlineIconBounds.of(ROW_COPY_ICON);
            float sc = s(13) / Math.max(copyBounds.getWidth(), copyBounds.getHeight());
            try (Paint paint = new Paint().setAntiAlias(true)
                    .setColor(iconColor)
                    .setMode(PaintMode.STROKE)
                    // Same scale compensation as the check glyph above: the canvas
                    // scale would otherwise fatten the 1.5-unit stroke to ~2.2.
                    .setStrokeWidth(s(1.5F) / sc)
                    .setStrokeCap(PaintStrokeCap.ROUND)
                    .setStrokeJoin(PaintStrokeJoin.ROUND)) {
                canvas.save();
                canvas.translate(cx - (copyBounds.getLeft() + copyBounds.getRight()) / 2.0F * sc,
                        cy - (copyBounds.getTop() + copyBounds.getBottom()) / 2.0F * sc);
                canvas.scale(sc, sc);
                canvas.drawPath(ROW_COPY_ICON, paint);
                canvas.restore();
            }
        } finally {
            canvas.restore();
        }
    }

    private void copyUuid() {
        identityPulse = UiMotion.POPUP_MS;
        String uuid = subjectUuid() != null ? subjectUuid().toString() : "-";
        if (handler.copyText(uuid)) {
            copiedKey = UUID_COPY_KEY;
            copiedUntil = System.currentTimeMillis() + COPIED_FEEDBACK_MS;
        }
    }

    public ProfilePage(Handler handler, AvatarStore avatarStore) {
        this.handler = handler;
        this.avatarStore = avatarStore;
    }

    /** Subject injection point for the future avatar-click profile navigation. */
    public void setSubject(PlayerRef newSubject) {
        this.subject = newSubject;
        clearRowMotion();
    }

    /** Clears the injected subject; the page falls back to the local player. */
    public void resetSubject() {
        this.subject = null;
        clearRowMotion();
    }

    /**
     * Drops the per-row hover alphas and the per-tile bounce states: they
     * belong to the previous subject's rows, and a stale alpha would flash
     * the new subject's first frame for one HOVER_MS window after a switch.
     * (The info card's bounce rides the page, like the avatar's.)
     */
    private void clearRowMotion() {
        resetAvatarInteraction();
        rowHover.clear();
        tileBounce.clear();
    }

    public PlayerRef subject() {
        return subject;
    }

    public void setRoleResolver(RoleResolver newResolver) {
        this.roleResolver = newResolver;
    }

    /** Records the session start; called from the client JOIN event. */
    public static void noteJoin() {
        sessionStartMs = System.currentTimeMillis();
    }

    private UUID subjectUuid() {
        if (subject != null) {
            return subject.uuid();
        }
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.player != null ? client.player.getUuid() : null;
    }

    private String subjectName() {
        if (subject != null) {
            return subject.realName();
        }
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.player != null ? client.player.getName().getString() : "-";
    }

    private boolean subjectIsSelf() {
        if (subject == null) return true;
        var client = MinecraftClient.getInstance();
        UUID own = client != null && client.player != null ? client.player.getUuid() : null;
        return subject.uuid() != null && subject.uuid().equals(own);
    }

    private static String sessionValue() {
        long start = sessionStartMs;
        if (start <= 0) {
            return null;
        }
        long secs = Math.max(0L, (System.currentTimeMillis() - start) / 1000L);
        long h = secs / 3600L;
        long m = (secs % 3600L) / 60L;
        long s = secs % 60L;
        if (h > 0) {
            return tr("atomchat.profile.session.h", h, m);
        }
        if (m > 0) {
            return tr("atomchat.profile.session.m", m, s);
        }
        return tr("atomchat.profile.session.s", s);
    }

    /**
     * Totals for mined blocks and kills need the whole synced stat map, so the
     * combined value is cached for a second; the walk distance is a single
     * custom-stat lookup anyway. Null until the player exists.
     */
    private String statsValue() {
        StatTotals t = statTotals();
        return t == null ? null : tr("atomchat.profile.stats.value", t.mined(), t.killed(), distance(t.walkCm()));
    }

    private record StatTotals(long mined, long killed, long walkCm) {
    }

    private StatTotals statTotals() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null) {
            return null;
        }
        long now = UiStagger.frameTimeMillis();
        if (statsCache != null && now - statsCacheMs < 1000L) {
            return statsCache;
        }
        StatHandler stats = client.player.getStatHandler();
        long mined = 0L;
        long killed = 0L;
        for (Object2IntMap.Entry<Stat<?>> entry : stats.statMap.object2IntEntrySet()) {
            Stat<?> stat = entry.getKey();
            if (stat.getType() == Stats.MINED) {
                mined += entry.getIntValue();
            } else if (stat.getType() == Stats.KILLED) {
                killed += entry.getIntValue();
            }
        }
        long walkCm = stats.getStat(Stats.CUSTOM.getOrCreateStat(Stats.WALK_ONE_CM));
        statsCache = new StatTotals(mined, killed, walkCm);
        statsCacheMs = now;
        return statsCache;
    }

    private static String distance(long cm) {
        if (cm >= 100_000L) {
            return String.format(java.util.Locale.ROOT, "%.1f km", cm / 100_000.0);
        }
        return (cm / 100L) + " m";
    }

    /** Title/value colour — follows the interface text colour setting. */
    private static int textPrimary() {
        return com.atom.chat.config.AtomChatConfig.get().textPrimaryColor;
    }

    /** Muted label colour — follows the secondary text colour setting. */
    private static int sec(int alpha) {
        int c = com.atom.chat.config.AtomChatConfig.get().textSecondaryColor;
        return Color.makeARGB(alpha, (c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF);
    }

    private static String tr(String key) {
        return Text.translatable(key).getString();
    }

    private static String tr(String key, Object... args) {
        return Text.translatable(key, args).getString();
    }

    /** One copyable info row. */
    public record InfoRow(String label, String value) {
    }

    /**
     * One dashboard tile under the banner card: icon at the left edge, the
     * big value and the small label stacked to its right.
     */
    public record StatTile(String label, String value, String copy, Path icon) {
    }

    /**
     * Height of everything stacked above the bottom identity card, measured
     * from the list's top edge (no scroll). Shared by {@link #measureContent}
     * and {@link #idCardRect} so the card's content-sized height can
     * never disagree with the measured total. The info rows live in ONE card,
     * so they contribute contiguous row heights with no inter-row gaps.
     */
    private static float contentAboveCard(int rowCount) {
        return UiTokens.PROFILE_BANNER_MARGIN_TOP
                + UiTokens.PROFILE_BANNER_H
                + UiTokens.PROFILE_HERO_BELOW_H
                + UiTokens.PROFILE_TILE_H
                + UiTokens.SETTINGS_ROW_GAP
                + rowCount * UiTokens.PROFILE_ROW_H
                + UiTokens.SETTINGS_ROW_GAP;
    }

    /**
     * Height of the bottom identity card: the {@link UiTokens#PROFILE_IDCARD_MIN_H}
     * base (pad above and below ONE UUID row) plus the blocked marker row
     * (row gap + row) when the subject is on the block list. Shared by
     * {@link #measureContent} and {@link #idCardRect} so hit geometry and
     * scroll extent cannot disagree.
     */
    private float idCardH() {
        float cardH = UiTokens.PROFILE_IDCARD_MIN_H;
        if (BlockList.isBlocked(subjectName())) {
            cardH += UiTokens.SETTINGS_ROW_GAP + UiTokens.PROFILE_ROW_H;
        }
        return cardH;
    }

    /**
     * The identity card is content-sized — the {@link #idCardH} base plus the
     * blocked row when blocked), followed by the same hover clearance every
     * horizontally inset card keeps. Overflow scrolls, as before.
     */
    private float measuredContent;

    private record PlacedBlock(UiContributions.Entry<ProfileUi.Block> entry, float top, float height,
                               float naturalTop) {
        float scroll(float pageScroll) { return pageScroll + (naturalTop - top); }
    }

    private record PageContent(List<PlacedBlock> blocks, List<ProfileUi.InfoRow> rows,
                               List<UiContributions.Entry<ProfileUi.Action>> identityActions,
                               boolean identityActionList, float height) {
        PlacedBlock original(String id) {
            for (var block : blocks) {
                if (block.entry().id().equals(id) && block.entry().value() == ProfileUi.OriginalBlock.KEEP)
                    return block;
            }
            return null;
        }
    }

    private ProfileUi.Scope profileScope() {
        return subject == null ? ProfileUi.Scope.SELF : ProfileUi.Scope.DETAIL;
    }

    private static boolean extensionsEnabled() {
        return !com.atom.chat.onboarding.TutorialSandbox.active();
    }

    private List<UiContributions.Entry<ProfileUi.Action>> profileActions(ProfileUi.ActionArea area) {
        return ProfileUi.resolveActions(profileScope(), area, extensionsEnabled());
    }

    private PageContent pageContent() {
        var rows = infoRows();
        var actions = profileActions(ProfileUi.ActionArea.IDENTITY);
        boolean actionList = actions.stream().anyMatch(entry -> entry.value() instanceof ProfileUi.Button);
        float statsTop = UiTokens.PROFILE_BANNER_MARGIN_TOP + UiTokens.PROFILE_BANNER_H
                + UiTokens.PROFILE_HERO_BELOW_H;
        float informationTop = statsTop + UiTokens.PROFILE_TILE_H + UiTokens.SETTINGS_ROW_GAP;
        float identityTop = contentAboveCard(rows.size());
        float position = UiTokens.PROFILE_BANNER_MARGIN_TOP;
        List<PlacedBlock> blocks = new ArrayList<>();
        for (var entry : ProfileUi.resolveBlocks(profileScope(), extensionsEnabled())) {
            float naturalTop = position;
            float height = 2 * UiTokens.PROFILE_ROW_H;
            if (entry.value() == ProfileUi.OriginalBlock.KEEP) {
                switch (entry.id()) {
                    case ProfileUi.INTRO -> {
                        naturalTop = UiTokens.PROFILE_BANNER_MARGIN_TOP;
                        height = statsTop - naturalTop;
                    }
                    case ProfileUi.STATS -> {
                        naturalTop = statsTop;
                        height = UiTokens.PROFILE_TILE_H;
                    }
                    case ProfileUi.INFORMATION -> {
                        naturalTop = informationTop;
                        height = rows.size() * UiTokens.PROFILE_ROW_H;
                    }
                    case ProfileUi.IDENTITY -> {
                        naturalTop = identityTop;
                        height = idCardH();
                        if (actionList) height += actions.size() * (UiTokens.PROFILE_ROW_H + UiTokens.SETTINGS_ROW_GAP);
                    }
                }
            }
            blocks.add(new PlacedBlock(entry, position, height, naturalTop));
            position += height;
            // The stat row originally touches the intro's layout band. Every other
            // pair of cards has the usual gap, including contributed neighbours.
            if (entry.value() != ProfileUi.OriginalBlock.KEEP || !entry.id().equals(ProfileUi.INTRO))
                position += UiTokens.SETTINGS_ROW_GAP;
        }
        if (!blocks.isEmpty()) {
            var last = blocks.get(blocks.size() - 1);
            position = last.top() + last.height();
        }
        return new PageContent(blocks, rows, actions, actionList, position + UiTokens.ROW_CLIP_INSET);
    }

    public float measureContent(UiLayout layout) {
        return measuredContent = pageContent().height();
    }

    // ------------------------------------------------------------------
    // Data
    // ------------------------------------------------------------------

    /**
     * Dashboard tiles (0.1.11 redesign): ping / session / stats as one row of
     * three under the hero banner, identity rows stay as grouped rows below.
     */
    private List<StatTile> statTiles() {
        MinecraftClient client = MinecraftClient.getInstance();
        List<StatTile> tiles = new ArrayList<>();
        UUID uuid = subjectUuid();
        PlayerListEntry entry = uuid != null && client.player != null && client.player.networkHandler != null
                ? client.player.networkHandler.getPlayerListEntry(uuid)
                : null;
        String ping = tr("atomchat.profile.ping.value", entry != null ? entry.getLatency() : -1);
        tiles.add(new StatTile(tr("atomchat.profile.ping"), ping, ping, TablerIcons.ANTENNA_BARS_4));
        // The session timer counts the LOCAL player's join time, so on someone
        // else's profile it was showing your own uptime under their name. Hide it
        // for other players instead of guessing (same rule as the OP row).
        if (subjectIsSelf()) {
            String session = sessionValue();
            if (session != null) {
                tiles.add(new StatTile(tr("atomchat.profile.session"), session, session,
                        AppIcons.ICON_CLOCK_PATH));
            }
        }
        StatTotals totals = statTotals();
        if (totals != null) {
            tiles.add(new StatTile(tr("atomchat.profile.stats"),
                    tr("atomchat.profile.stats.mined", totals.mined()), statsValue(),
                    TablerIcons.TRENDING_UP));
        } else {
            tiles.add(new StatTile(tr("atomchat.profile.stats"), "-", "-",
                    TablerIcons.TRENDING_UP));
        }
        return tiles;
    }

    /**
     * The compact identity rows. The QQ-home pass moved the nickname and the
     * UUID out of here — the name lives once under the avatar, the UUID lives
     * in the bottom identity card — so what remains is the role (when
     * resolvable) and the current server.
     */
    private List<ProfileUi.InfoRow> infoRows() {
        MinecraftClient client = MinecraftClient.getInstance();
        List<UiContributions.Entry<ProfileUi.InfoRow>> rows = new ArrayList<>();
        UUID uuid = subjectUuid();
        String name = subjectName();
        Boolean operator = roleResolver != null ? roleResolver.isOperator(uuid, name) : null;
        if (operator != null) {
            // Unknown (null) hides the row instead of guessing a role.
            rows.add(new UiContributions.Entry<>(ProfileUi.ROLE, new ProfileUi.InfoRow(tr("atomchat.profile.role"),
                    tr(operator ? "atomchat.profile.role.op" : "atomchat.profile.role.member"))));
        }
        String server;
        if (client != null && client.getCurrentServerEntry() != null && client.getCurrentServerEntry().address != null
                && !client.getCurrentServerEntry().address.isBlank()) {
            server = client.getCurrentServerEntry().address;
        } else if (client != null && client.getServer() != null) {
            server = tr("atomchat.profile.server.singleplayer");
        } else {
            server = "-";
        }
        rows.add(new UiContributions.Entry<>(ProfileUi.SERVER,
                new ProfileUi.InfoRow(tr("atomchat.profile.server"), server)));
        return ProfileUi.resolveInformation(profileScope(), rows, extensionsEnabled()).stream()
                .map(UiContributions.Entry::value).toList();
    }

    // ------------------------------------------------------------------
    // Geometry (single source for render / hit / menu)
    // ------------------------------------------------------------------

    /**
     * The banner CARD, inset from the list edges by UiTokens.ROW_CLIP_INSET
     * (it must not touch the panel sides) and from the top by its own margin.
     */
    public UiLayout.Rect tutorialHero(UiLayout layout, float scrollY) {
        var banner=bannerRect(layout,scrollY);
        return new UiLayout.Rect(layout.list.x(),banner.y(),layout.list.w(),signatureRect(layout,scrollY).bottom()-banner.y());
    }

    private UiLayout.Rect bannerRect(UiLayout layout, float scrollY) {
        return new UiLayout.Rect(
                layout.list.x() + UiTokens.ROW_CLIP_INSET,
                layout.list.y() + UiTokens.PROFILE_BANNER_MARGIN_TOP - scrollY,
                layout.list.w() - UiTokens.ROW_CLIP_INSET * 2.0F,
                UiTokens.PROFILE_BANNER_H);
    }

    /**
     * The avatar straddles the banner's bottom edge: its centre sits exactly
     * on that edge (half over the banner, half in the content area).
     */
    private UiLayout.Rect avatarRect(UiLayout layout, float scrollY) {
        UiLayout.Rect banner = bannerRect(layout, scrollY);
        float size = UiTokens.PROFILE_AVATAR;
        return new UiLayout.Rect(
                banner.x() + (banner.w() - size) / 2.0F,
                banner.bottom() - size / 2.0F,
                size, size);
    }

    /** Shared occlusion guard for both buttons and the banner hover. */
    private boolean onAvatarArea(UiLayout layout, float scrollY, float vmx, float vmy) {
        return avatarHitBounds(layout, scrollY).contains(vmx, vmy) || badgeRect(layout, scrollY).contains(vmx, vmy);
    }

    private UiLayout.Rect avatarHitBounds(UiLayout layout, float scrollY) {
        UiLayout.Rect avatar = avatarRect(layout, scrollY);
        float outset = PlayerAvatar.isE33Chat()
                ? avatar.w() * UiTokens.E33CHAT_PROFILE_HAT_OUTSET_RATIO
                : com.atom.chat.render.AvatarRing.SEPARATOR_PX + s(1.25F);
        UiLayout.Rect bounds = new UiLayout.Rect(
                avatar.x() - outset, avatar.y() - outset,
                avatar.w() + outset * 2.0F, avatar.h() + outset * 2.0F);
        return bounds;
    }

    private UiLayout.Rect badgeRect(UiLayout layout, float scrollY) {
        UiLayout.Rect avatar = avatarRect(layout, scrollY);
        float badge = UiTokens.PROFILE_EDIT_BADGE;
        return new UiLayout.Rect(
                avatar.right() - badge + s(2),
                avatar.bottom() - badge + s(2),
                badge, badge);
    }

    private float nameBaseline(UiLayout layout, float scrollY) {
        return avatarRect(layout, scrollY).bottom() + UiTokens.PROFILE_NAME_BAND;
    }

    private float signatureBaseline(UiLayout layout, float scrollY) {
        return nameBaseline(layout, scrollY) + UiTokens.PROFILE_SIGN_BAND;
    }

    /**
     * Tap target of the signature line (and, while editing, its input row):
     * the full list width so a centred short line is still an easy hit, with
     * a little touch slop past the glyph box on both sides.
     */
    private UiLayout.Rect signatureRect(UiLayout layout, float scrollY) {
        float top = nameBaseline(layout, scrollY) + s(6);
        return new UiLayout.Rect(
                layout.list.x(), top, layout.list.w(),
                UiTokens.PROFILE_SIGN_BAND + s(10));
    }

    private UiLayout.Rect tileRect(UiLayout layout, int index, float scrollY, int tileCount) {
        float top = layout.list.y() + UiTokens.PROFILE_BANNER_MARGIN_TOP
                + UiTokens.PROFILE_BANNER_H + UiTokens.PROFILE_HERO_BELOW_H - scrollY;
        int count = Math.max(1, tileCount);
        float columnW = layout.list.w() - UiTokens.ROW_CLIP_INSET * 2.0F;
        float w = (columnW - UiTokens.PROFILE_TILE_GAP * (count - 1)) / count;
        return new UiLayout.Rect(
                layout.list.x() + UiTokens.ROW_CLIP_INSET
                        + index * (w + UiTokens.PROFILE_TILE_GAP),
                top, w, UiTokens.PROFILE_TILE_H);
    }

    /**
     * The info card: ONE card holding every info row contiguously (the
     * banner-card pass merged the old per-row cards), inset by the profile
     * ROW_CLIP_INSET like the rest of the stack.
     */
    private UiLayout.Rect infoCardRect(UiLayout layout, int rowCount, float scrollY) {
        return new UiLayout.Rect(
                layout.list.x() + UiTokens.ROW_CLIP_INSET,
                layout.list.y() + UiTokens.PROFILE_BANNER_MARGIN_TOP
                        + UiTokens.PROFILE_BANNER_H + UiTokens.PROFILE_HERO_BELOW_H
                        + UiTokens.PROFILE_TILE_H + UiTokens.SETTINGS_ROW_GAP - scrollY,
                layout.list.w() - UiTokens.ROW_CLIP_INSET * 2.0F,
                rowCount * UiTokens.PROFILE_ROW_H);
    }

    /** Row {@code index} inside the info card: full card width, contiguous. */
    private UiLayout.Rect rowRect(UiLayout layout, int index, int rowCount, float scrollY) {
        UiLayout.Rect card = infoCardRect(layout, rowCount, scrollY);
        return new UiLayout.Rect(
                card.x(),
                card.y() + index * UiTokens.PROFILE_ROW_H,
                card.w(),
                UiTokens.PROFILE_ROW_H);
    }

    /**
     * The bottom identity card: UUID (copyable) plus the blocked marker when
     * the subject is blocked. Its height is content-sized — the same number
     * {@link #measureContent} reports via {@link #idCardH}, so hit geometry
     * and scroll extent cannot disagree. Inset by ROW_CLIP_INSET
     * like every other card on the page.
     */
    private UiLayout.Rect idCardRect(UiLayout layout, int rowCount, float scrollY) {
        float cardTop = layout.list.y() + contentAboveCard(rowCount) - scrollY;
        return new UiLayout.Rect(
                layout.list.x() + UiTokens.ROW_CLIP_INSET, cardTop,
                layout.list.w() - UiTokens.ROW_CLIP_INSET * 2.0F, idCardH());
    }

    /**
     * The "click to change" chip docked at the banner card's bottom-right
     * corner (local player's page only). A pill inset s(8) from the card's
     * edge — that clears the cardRadius corner curve, so the chip never hangs
     * over the card's rounded-off area.
     */
    private String bannerBadgeLabel() {
        return tr(com.atom.chat.profile.ProfileSync.unsynced()
                ? "atomchat.profile.unsynced.badge" : "atomchat.profile.banner.change");
    }

    private UiLayout.Rect bannerBadgeRect(UiLayout layout, float scrollY) {
        UiLayout.Rect banner = bannerRect(layout, scrollY);
        Font font = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
        float h = s(20);
        float w = SkiaFontRenderer.getStringWidth(font, bannerBadgeLabel()) + s(16);
        return new UiLayout.Rect(
                banner.right() - s(8) - w,
                banner.bottom() - s(8) - h,
                w, h);
    }

    private UiLayout.Rect menuRect(UiLayout layout, float scrollY,
                                   List<UiContributions.Entry<ProfileUi.Action>> entries) {
        UiLayout.Rect avatar = avatarRect(layout, scrollY);
        Font font = FontManager.font(UiTokens.FONT_BUTTON);
        float width = UiTokens.MENU_W;
        for (var entry : entries) {
            width = Math.max(width, UiTokens.PROFILE_AVATAR_MENU_TEXT_X + UiTokens.PROFILE_AVATAR_MENU_END_PAD
                    + SkiaFontRenderer.getStringWidth(font, actionLabel(entry, false)));
        }
        float w = Math.min(width, Math.max(0.0F, layout.list.w()));
        float h = Math.min(entries.size() * (UiTokens.MENU_H / 2.0F), Math.max(0.0F, layout.list.h()));
        float x = Math.max(layout.list.x(), Math.min(avatar.x() + (avatar.w() - w) / 2.0F,
                layout.list.right() - w));
        float y = avatar.bottom() + UiTokens.PROFILE_AVATAR_MENU_GAP;
        if (y + h > layout.list.bottom()) {
            y = avatar.y() - UiTokens.PROFILE_AVATAR_MENU_GAP - h;
        }
        y = Math.max(layout.list.y(), Math.min(y, layout.list.bottom() - h));
        return new UiLayout.Rect(x, y, w, h);
    }

    private static UiLayout.Rect menuItemRect(UiLayout.Rect menu, int index, int count) {
        float rowH = menu.h() / count;
        return new UiLayout.Rect(menu.x(), menu.y() + index * rowH, menu.w(), rowH);
    }

    private List<UiContributions.Entry<ProfileUi.Action>> avatarActions(PlacedBlock intro) {
        return intro != null && avatarEditable() ? profileActions(ProfileUi.ActionArea.AVATAR_MENU) : List.of();
    }

    private static boolean isNative(UiContributions.Entry<ProfileUi.Action> entry, String id) {
        return entry.id().equals(id) && entry.value() == ProfileUi.OriginalAction.KEEP;
    }

    private static String actionLabel(UiContributions.Entry<ProfileUi.Action> entry, boolean armed) {
        if (entry.value() instanceof ProfileUi.Button button) return button.label();
        return switch (entry.id()) {
            case ProfileUi.CHANGE_AVATAR -> tr("atomchat.profile.avatar.change");
            case ProfileUi.RESTORE_SKIN -> tr(armed ? "atomchat.profile.avatar.clear.confirm" : "atomchat.profile.avatar.clear");
            default -> tr("atomchat.profile.uuid");
        };
    }

    private UiContributions.Entry<ProfileUi.Action> avatarActionAt(UiLayout layout, float scrollY, float x, float y,
            List<UiContributions.Entry<ProfileUi.Action>> actions) {
        if (actions.isEmpty() || !layout.list.contains(x, y)) return null;
        var menu = menuRect(layout, scrollY, actions);
        for (int i = 0; i < actions.size(); i++) {
            if (menuItemRect(menu, i, actions.size()).contains(x, y)) return actions.get(i);
        }
        return null;
    }

    private static UiLayout.Rect identityActionRect(UiLayout.Rect card, int index) {
        float gap = UiTokens.SETTINGS_ROW_GAP;
        return new UiLayout.Rect(card.x(), card.bottom() + gap + index * (UiTokens.PROFILE_ROW_H + gap),
                card.w(), UiTokens.PROFILE_ROW_H);
    }

    private UiContributions.Entry<ProfileUi.Action> identityActionAt(PageContent content, UiLayout layout,
                                                                    float scrollY, float x, float y) {
        var identity = content.original(ProfileUi.IDENTITY);
        if (identity == null || !layout.list.contains(x, y) || content.identityActions().isEmpty()) return null;
        float identityScroll = identity.scroll(scrollY);
        var card = idCardRect(layout, content.rows().size(), identityScroll);
        if (!content.identityActionList()) {
            return copyButtonRect(card).contains(x, y) ? content.identityActions().get(0) : null;
        }
        for (int i = 0; i < content.identityActions().size(); i++) {
            if (identityActionRect(card, i).contains(x, y)) return content.identityActions().get(i);
        }
        return null;
    }

    private enum PointerAction {
        DISMISS_AVATAR_MENU, PICK_AVATAR, ARM_CLEAR_AVATAR, CLEAR_AVATAR, MANAGE_AVATAR,
        PICK_BANNER, CLEAR_BANNER, EDIT_SIGNATURE, FINISH_SIGNATURE
    }

    private ProfileUi.Subject profileSubject() {
        return new ProfileUi.Subject(subjectUuid(), Objects.toString(subjectName(), "-"));
    }

    private record PointerId(ProfileUi.Subject subject, ProfileUi.Scope scope, Object action, boolean editingSignature) {}

    public com.atom.chat.ui.input.ClickTarget clickTarget(float x, float y, UiLayout layout, float scrollY, int button) {
        if (button != 0 && button != 1) return null;
        syncAvatarInteraction();
        Object action = pointerAction(x, y, layout, scrollY, button, pageContent());
        if (action == null) return com.atom.chat.ui.input.ClickTarget.blocked();
        var id = new PointerId(profileSubject(), profileScope(), action, signatureEditing);
        return com.atom.chat.ui.input.ClickTarget.action(id, () -> {
            Object current = pointerAction(x, y, layout, scrollY, button, pageContent());
            if (!id.equals(new PointerId(profileSubject(), profileScope(), current, signatureEditing))) return;
            if (button == 0) onClick(x, y, layout, scrollY);
            else onRightClick(x, y, layout, scrollY);
        });
    }

    private Object pointerAction(float x, float y, UiLayout layout, float scrollY, int button, PageContent content) {
        var intro = content.original(ProfileUi.INTRO);
        if (intro != null) {
            float introScroll = intro.scroll(scrollY);
            if (button == 0 && signatureEditing && signatureRect(layout, introScroll).contains(x, y))
                return PointerAction.FINISH_SIGNATURE;
            var menu = avatarActions(intro);
            if (avatarMenuOpen && !menu.isEmpty()) {
                if (button == 1) return PointerAction.DISMISS_AVATAR_MENU;
                var action = avatarActionAt(layout, introScroll, x, y, menu);
                if (action == null) return PointerAction.DISMISS_AVATAR_MENU;
                if (isNative(action, ProfileUi.RESTORE_SKIN)) {
                    if (!customAvatarActive()) return null;
                    return clearAvatarArmed() ? PointerAction.CLEAR_AVATAR : PointerAction.ARM_CLEAR_AVATAR;
                }
                return action;
            }
            if (!layout.list.contains(x, y)) return signatureEditing && button == 0 ? PointerAction.FINISH_SIGNATURE : null;
            if (button == 0 && avatarEditable()) {
                if (badgeRect(layout, introScroll).contains(x, y)) return PointerAction.PICK_AVATAR;
                if (!menu.isEmpty() && avatarRect(layout, introScroll).contains(x, y))
                    return PointerAction.MANAGE_AVATAR;
            }
            if (onAvatarArea(layout, introScroll, x, y)) return null;
            if (subjectIsSelf() && bannerRect(layout, introScroll).contains(x, y)) {
                if (button == 0) return PointerAction.PICK_BANNER;
                if (customBannerActive()) return PointerAction.CLEAR_BANNER;
            }
            if (button == 0 && subjectIsSelf() && signatureRect(layout, introScroll).contains(x, y))
                return PointerAction.EDIT_SIGNATURE;
        }
        if (button == 1) return null;
        var action = identityActionAt(content, layout, scrollY, x, y);
        if (action != null) return action;
        return signatureEditing ? PointerAction.FINISH_SIGNATURE : null;
    }

    private boolean clearAvatarArmed() {
        return clearArmed && UiStagger.frameTimeMillis() - clearArmedAt <= CLEAR_ARM_MS;
    }

    private void dismissAvatarMenu() {
        avatarMenuOpen = false;
        clearArmed = false;
    }

    public boolean onClick(float x, float y, UiLayout layout, float scrollY) {
        syncAvatarInteraction();
        var content = pageContent();
        var intro = content.original(ProfileUi.INTRO);
        if (signatureEditing) {
            // Keep the original blur-commit rule. Hiding the editor cancels its draft.
            boolean onLine = intro != null && signatureRect(layout, intro.scroll(scrollY)).contains(x, y);
            endSignatureEdit(intro != null);
            if (onLine) return true;
        }
        var menu = avatarActions(intro);
        if (avatarMenuOpen && !menu.isEmpty()) {
            var action = avatarActionAt(layout, intro.scroll(scrollY), x, y, menu);
            if (action == null) {
                dismissAvatarMenu();
            } else if (isNative(action, ProfileUi.RESTORE_SKIN)) {
                if (customAvatarActive()) {
                    if (clearAvatarArmed()) {
                        dismissAvatarMenu();
                        handler.clearAvatar();
                    } else {
                        clearArmed = true;
                        clearArmedAt = UiStagger.frameTimeMillis();
                    }
                }
            } else {
                dismissAvatarMenu();
                if (isNative(action, ProfileUi.CHANGE_AVATAR)) handler.openAvatarPicker();
                else activateAddon(action);
            }
            return true;
        }
        if (intro != null && layout.list.contains(x, y)) {
            float introScroll = intro.scroll(scrollY);
            if (avatarEditable()) {
                if (badgeRect(layout, introScroll).contains(x, y)) {
                    handler.openAvatarPicker();
                    return true;
                }
                if (!menu.isEmpty() && avatarRect(layout, introScroll).contains(x, y)) {
                    clearArmed = false;
                    avatarMenuOpen = true;
                    return true;
                }
            }
            if (onAvatarArea(layout, introScroll, x, y)) return true;
            if (subjectIsSelf() && bannerRect(layout, introScroll).contains(x, y)) {
                handler.openBannerPicker();
                return true;
            }
            if (subjectIsSelf() && signatureRect(layout, introScroll).contains(x, y)) {
                handler.beginSignatureEdit();
                return true;
            }
        }
        var action = identityActionAt(content, layout, scrollY, x, y);
        if (action == null) return false;
        if (isNative(action, ProfileUi.COPY_UUID)) copyUuid();
        else activateAddon(action);
        return true;
    }

    private void activateAddon(UiContributions.Entry<ProfileUi.Action> action) {
        if (action.value() instanceof ProfileUi.Button button)
            button.activate(profileSubject());
    }

    public boolean onRightClick(float x, float y, UiLayout layout, float scrollY) {
        syncAvatarInteraction();
        var intro = pageContent().original(ProfileUi.INTRO);
        if (avatarMenuOpen && !avatarActions(intro).isEmpty()) {
            dismissAvatarMenu();
            return true;
        }
        if (intro == null || !layout.list.contains(x, y)) return false;
        float introScroll = intro.scroll(scrollY);
        if (onAvatarArea(layout, introScroll, x, y)) return true;
        if (subjectIsSelf() && customBannerActive() && bannerRect(layout, introScroll).contains(x, y)) {
            handler.clearBanner();
            return true;
        }
        return false;
    }

    private boolean customAvatarActive() {
        return (avatarStore != null && avatarStore.isSet()) || com.atom.chat.profile.ProfileSync.hasOwnImage(com.atom.chat.profile.ProfileField.AVATAR);
    }

    private Image profileBannerImage() {
        if (subjectIsSelf()) {
            if (!com.atom.chat.config.AtomChatConfig.get().customBannerEnabled) return null;
            if (BannerStore.isSet()) return BannerImage.current(BannerStore.current());
        }
        return com.atom.chat.profile.ProfileSync.image(subjectUuid(), com.atom.chat.profile.ProfileField.BANNER);
    }

    private static boolean customBannerActive() {
        return com.atom.chat.config.AtomChatConfig.get().customBannerEnabled
                && (BannerStore.isSet() || com.atom.chat.profile.ProfileSync.hasOwnImage(com.atom.chat.profile.ProfileField.BANNER));
    }

    // ------------------------------------------------------------------
    // Rendering
    // ------------------------------------------------------------------

    public void render(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY) {
        staggerHits.clear();
        syncAvatarInteraction();
        var content = pageContent();
        var intro = content.original(ProfileUi.INTRO);
        var menu = avatarActions(intro);
        if (menu.isEmpty()) dismissAvatarMenu();
        if (intro == null && signatureEditing) endSignatureEdit(false);
        float introScroll = intro == null ? scrollY : intro.scroll(scrollY);
        long now = UiStagger.frameTimeMillis();
        float dt = Math.min(50.0F, Math.max(1.0F, now - lastFrameMs));
        lastFrameMs = now;
        lastVmx = vmx;
        lastVmy = vmy;
        lastDtMs = dt;
        // A SLIDE block starts up to ITEM_STYLE_SLIDE_PX right of the viewport,
        // so the clip's right edge is widened by exactly the drift budget while
        // travel remains — otherwise a block's rounded corner is shaved flat on
        // the way in. Once every slot has landed the clip is the plain viewport
        // again, so a resting frame draws no wider than it used to.
        float driftClipPad = PageNavAxis.current() == UiStagger.Axis.HORIZONTAL && !UiStagger.itemsSettled(entrance, now)
                ? UiStagger.ITEM_STYLE_SLIDE_PX : 0.0F;
        try (var scrollClip = ScrollEdgeFade.clip(canvas, layout.list.x() - CardShadowReach.PAD, layout.list.y(),
                layout.list.w() + driftClipPad + CardShadowReach.PAD * 2, layout.list.h(),
                scrollY, measuredContent - layout.list.h())) {
            drawBlocks(canvas, layout, content, vmx, vmy, scrollY, now);
            if (!menu.isEmpty()) {
                var bounds = menuRect(layout, introScroll, menu);
                if (avatarMenuOpen) staggerHits.add(bounds, 0, 0, 1);
                drawAvatarMenu(canvas, bounds, menu);
            }
        }

        UiLayout.Rect avatar = avatarRect(layout, introScroll);
        boolean overAvatar = !menu.isEmpty() && layout.list.contains(vmx, vmy) && avatar.contains(vmx, vmy);
        UiLayout.Rect badge = badgeRect(layout, introScroll);
        boolean overBadge = intro != null && avatarEditable()
                && layout.list.contains(vmx, vmy) && badge.contains(vmx, vmy);
        avatarHover = UiMotion.approach(avatarHover, overAvatar ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        badgeHover = UiMotion.approach(badgeHover, overBadge ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        boolean overSign = intro != null && subjectIsSelf() && !signatureEditing
                && signatureRect(layout, introScroll).contains(vmx, vmy);
        signatureHover = UiMotion.approach(signatureHover, overSign ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        boolean overBanner = intro != null && subjectIsSelf() && !signatureEditing
                && !onAvatarArea(layout, introScroll, vmx, vmy)
                && bannerRect(layout, introScroll).contains(vmx, vmy);
        bannerHover = UiMotion.approach(bannerHover, overBanner ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        avatarScale.update(overAvatar, false, dt, Animations.enabled(), avatar.w());
        badgeScale.update(overBadge, false, dt, Animations.enabled(), badge.w());

        var information = content.original(ProfileUi.INFORMATION);
        if (information != null) {
            float infoScroll = information.scroll(scrollY);
            int count = content.rows().size();
            for (int i = 0; i < count; i++) {
                boolean over = rowRect(layout, i, count, infoScroll).contains(vmx, vmy);
                float alpha = rowHover.getOrDefault(i, 0.0F);
                rowHover.put(i, UiMotion.approach(alpha, over ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS));
            }
            UiLayout.Rect infoCard = infoCardRect(layout, count, infoScroll);
            infoCardScale.update(infoCard.contains(vmx, vmy), false, dt, Animations.enabled(), infoCard.w());
        }
        var identity = content.original(ProfileUi.IDENTITY);
        if (identity != null) {
            UiLayout.Rect rect = idCardRect(layout, content.rows().size(), identity.scroll(scrollY));
            boolean over = layout.list.contains(vmx, vmy) && rect.contains(vmx, vmy);
            identityHover = UiMotion.approach(identityHover, over ? 1F : 0F, dt, UiMotion.HOVER_MS);
            identityCardScale.update(over, identityPulse > 0F, dt, Animations.enabled(), rect.w());
        }
        identityPulse = Math.max(0F, identityPulse - dt);
        var overAction = avatarMenuOpen ? avatarActionAt(layout, introScroll, vmx, vmy, menu) : null;
        if (!menu.isEmpty()) {
            var bounds = menuRect(layout, introScroll, menu);
            for (var action : menu) {
                boolean over = action.equals(overAction) && (!isNative(action, ProfileUi.RESTORE_SKIN) || customAvatarActive());
                float alpha = menuItemHover.getOrDefault(action.id(), 0.0F);
                menuItemHover.put(action.id(), UiMotion.approach(alpha, over ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS));
                MenuPopup.updateRowBounce(menuItemScale.computeIfAbsent(action.id(), key -> PressScale.bounce()),
                        over, dt, bounds.w());
            }
        }
        // Popup fade respects the decorative-motion switch like every other
        // overlay: when animations are off the duration is 0 and the menu
        // simply appears/disappears.
        menuAnim = UiMotion.approach(menuAnim, avatarMenuOpen ? 1.0F : 0.0F, dt,
                Animations.ms(UiMotion.POPUP_MS));
    }

    private void drawBlocks(Canvas canvas, UiLayout layout, PageContent content, float x, float y,
                            float scrollY, long now) {
        int slot = 0;
        for (var block : content.blocks()) {
            float localScroll = block.scroll(scrollY);
            float top = layout.list.y() + block.top() - scrollY;
            var band = new UiLayout.Rect(layout.list.x(), top, layout.list.w(), block.height());
            if (block.entry().value() instanceof ProfileUi.TextBlock text) {
                drawStaggered(canvas, layout, now, slot++, band, () -> drawAddonCard(canvas, band, text.title(), text.description()));
                continue;
            }
            switch (block.entry().id()) {
                case ProfileUi.INTRO -> {
                    drawStaggered(canvas, layout, now, slot++, bannerRect(layout, localScroll),
                            () -> drawBanner(canvas, layout, localScroll));
                    float avatarY = avatarHitBounds(layout, localScroll).y();
                    var avatarBand = new UiLayout.Rect(layout.list.x(), avatarY, layout.list.w(),
                            signatureRect(layout, localScroll).bottom() - avatarY);
                    drawStaggered(canvas, layout, now, slot++, avatarBand, () -> {
                        drawAvatar(canvas, layout, x, y, localScroll);
                        drawNameSignature(canvas, layout, x, y, localScroll);
                    });
                }
                case ProfileUi.STATS -> drawStaggered(canvas, layout, now, slot++, band,
                        () -> drawStatTiles(canvas, layout, x, y, localScroll));
                case ProfileUi.INFORMATION -> drawStaggered(canvas, layout, now, slot++,
                        infoCardRect(layout, content.rows().size(), localScroll),
                        () -> drawInfoRows(canvas, layout, x, y, localScroll, content.rows()));
                case ProfileUi.IDENTITY -> {
                    var card = idCardRect(layout, content.rows().size(), localScroll);
                    var actions = content.identityActions();
                    boolean listed = content.identityActionList();
                    drawStaggered(canvas, layout, now, slot++, listed ? band : card, () -> {
                        drawIdentityCard(canvas, layout, card, !listed && !actions.isEmpty());
                        if (listed) drawIdentityActions(canvas, layout, card, actions, x, y);
                    });
                }
            }
        }
    }

    private void drawIdentityActions(Canvas canvas, UiLayout layout, UiLayout.Rect card,
            List<UiContributions.Entry<ProfileUi.Action>> actions, float x, float y) {
        for (int i = 0; i < actions.size(); i++) {
            var rect = identityActionRect(card, i);
            if (rect.bottom() < layout.list.y() || rect.y() > layout.list.bottom()) continue;
            var action = actions.get(i);
            String label = isNative(action, ProfileUi.COPY_UUID)
                    ? tr("atomchat.profile.uuid") : actionLabel(action, false);
            AtomChatAppearance.drawCard(canvas, rect.x(), rect.y(), rect.w(), rect.h(),
                    UiTokens.profileRowRadius(AtomChatAppearance.theme()), rect.contains(x, y) ? 1F : 0F);
            Font font = FontManager.font(UiTokens.PROFILE_ROW_FONT);
            float pad = UiTokens.PROFILE_ROW_PAD;
            SkiaFontRenderer.drawText(canvas, font, SkiaFontRenderer.truncate(font, label, Math.max(0F, rect.w() - 3 * pad)),
                    rect.x() + pad, SkiaFontRenderer.centerBaselineY(font, rect.y() + rect.h() / 2), textPrimary());
            drawIconCentered(canvas, isNative(action, ProfileUi.COPY_UUID) ? ROW_COPY_ICON : TablerIcons.ARROW_UP_RIGHT,
                    rect.right() - pad, rect.y() + rect.h() / 2, UiTokens.CONTEXT_ICON_SIZE, sec(175));
        }
    }

    private void drawAddonCard(Canvas canvas, UiLayout.Rect band, String title, String description) {
        float inset = UiTokens.ROW_CLIP_INSET;
        var card = new UiLayout.Rect(band.x() + inset, band.y(), band.w() - 2 * inset, band.h());
        AtomChatAppearance.drawCard(canvas, card.x(), card.y(), card.w(), card.h(),
                UiTokens.profileRowRadius(AtomChatAppearance.theme()), 0F);
        float pad = UiTokens.PROFILE_ROW_PAD;
        Font label = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        Font value = FontManager.font(UiTokens.PROFILE_ROW_VALUE_FONT);
        float maxWidth = Math.max(0F, card.w() - pad * 2);
        float row = UiTokens.PROFILE_ROW_H;
        SkiaFontRenderer.drawText(canvas, label, SkiaFontRenderer.truncate(label, title, maxWidth),
                card.x() + pad, SkiaFontRenderer.centerBaselineY(label, card.y() + row / 2), textPrimary());
        SkiaFontRenderer.drawText(canvas, value, SkiaFontRenderer.truncate(value, description, maxWidth),
                card.x() + pad, SkiaFontRenderer.centerBaselineY(value, card.y() + row * 1.5F), sec(175));
    }

    /**
     * The hero banner CARD, in three priority layers:
     * <ol>
     *   <li>Local player with a custom banner set: the image cover-cropped
     *       (centred scale-crop, never stretched) and left full bleed — the
     *       old melt gradient over it washed the photo's bottom into a band
     *       of panel colour.</li>
     *   <li>Local player with no banner: the accent -> panelBg gradient.</li>
     *   <li>Someone else's profile: their skin render enlarged — the skin
     *       pipeline samples only the 8x8 face, so that face is drawn
     *       height-fitting and centred with nearest-neighbour sampling (the
     *       crisp Minecraft-pixel enlargement) over the accent ground, then
     *       the same darkening gradient.</li>
     * </ol>
     * On the gradient layers the darkening gradient melts the card's bottom
     * edge into the content ground, so the avatar ring below reads on a
     * quiet surface; the photo keeps its own colours edge to edge. The local
     * player's page carries the "click to change" chip at the bottom-right
     * and a hover scrim.
     */
    private void drawBanner(Canvas canvas, UiLayout layout, float scrollY) {
        UiLayout.Rect banner = bannerRect(layout, scrollY);
        if (banner.bottom() < layout.list.y() || banner.y() > layout.list.bottom()) {
            return;
        }
        float radius = UiTokens.settingsTileRadius(AtomChatAppearance.theme());
        com.atom.chat.render.SoftShadow.drawCard(canvas, banner.x(), banner.y(), banner.w(), banner.h(), radius);
        canvas.save();
        try {
            CornerGeometry.clip(canvas, banner.x(), banner.y(), banner.w(), banner.h(), radius);
            Image custom = profileBannerImage();
            if (custom != null) {
                // Cover crop at draw time: the banner's aspect follows the
                // panel width, which the decode cache cannot know about. No
                // melt gradient on top — the photo stays full bleed.
                SkiaImages.drawImageCover(canvas, custom,
                        banner.x(), banner.y(), banner.w(), banner.h(), 0.0F, SamplingMode.LINEAR);
            } else if (subjectIsSelf()) {
                // Fallback: plain accent -> panelBg gradient, same melt.
                CornerGeometry.drawVerticalGradient(canvas, banner.x(), banner.y(), banner.w(), banner.h(), 0.0F,
                        accentColor(), UiTokens.withAlpha(panelRgb(), 255));
                com.atom.chat.render.DotTexture.drawHalo(canvas,
                        new UiLayout.Rect(banner.x() + banner.w()*0.35F, banner.y() + banner.h()*0.06F,
                                banner.w()*0.65F, banner.h()*0.72F),
                        UiTokens.withAlpha(UiTokens.onAccent(accentColor()), UiTokens.DOT_SECONDARY_TINT_ALPHA));
            } else {
                // Someone else: their skin render enlarged over the accent
                // ground. The pipeline samples only the 8x8 face, so the
                // enlargement is the honest ceiling of the current skin
                // pipeline — nearest-neighbour keeps the pixels crisp instead
                // of smearing them.
                CornerGeometry.drawVerticalGradient(canvas, banner.x(), banner.y(), banner.w(), banner.h(), 0.0F,
                        accentColor(), UiTokens.withAlpha(panelRgb(), 255));
                Image face = PlayerAvatar.face(subjectUuid(), subjectName());
                if (face != null) {
                    float side = Math.min(banner.w(), banner.h());
                    float faceX = banner.x() + (banner.w() - side) / 2.0F;
                    // In E33Chat style the face and its outset hat must be
                    // drawn as separate square layers. Native style keeps the
                    // existing face image and nearest-neighbour enlargement.
                    if (!PlayerAvatar.drawE33Chat(canvas, subjectUuid(), subjectName(),
                            faceX, banner.y(), side,
                            side * UiTokens.E33CHAT_PROFILE_HAT_OUTSET_RATIO)) {
                        SkiaImages.drawRoundedImage(canvas, face,
                                faceX, banner.y(), side, side, 0.0F, SamplingMode.DEFAULT);
                    }
                }
                CornerGeometry.drawVerticalGradient(canvas, banner.x(), banner.y(), banner.w(), banner.h(), 0.0F,
                        UiTokens.withAlpha(panelRgb(), 140), UiTokens.withAlpha(panelRgb(), 255));
            }
            if (subjectIsSelf()) {
                if (bannerHover > 0.01F) {
                    // White image scrim, the avatar's hover language: a photo
                    // bitmap's polarity is unknown to the theme, so the lift
                    // is a literal white wash, weighted by the fade.
                    CornerGeometry.drawRoundedRect(canvas, banner.x(), banner.y(), banner.w(), banner.h(),
                            0.0F, Color.makeARGB((int) (24.0F * bannerHover), 255, 255, 255));
                }
                drawBannerBadge(canvas, layout, scrollY);
            }
        } finally {
            canvas.restore();
        }
        CornerGeometry.drawEdgeHighlight(canvas, banner.x(), banner.y(), banner.w(), banner.h(),
                radius, UiTokens.s(1.0F), UiTokens.hairline(AtomChatAppearance.theme()));
    }

    /**
     * The "click to change" chip: a fixed dark glass pill over an arbitrary
     * banner surface (photo or gradient) — the polarity-independent scrim
     * language the avatar's edit badge uses, so it stays literal.
     */
    private void drawBannerBadge(Canvas canvas, UiLayout layout, float scrollY) {
        UiLayout.Rect chip = bannerBadgeRect(layout, scrollY);
        float chipRadius = UiTokens.radius(chip.h() / (2.0F * UiTokens.SCALE), AtomChatAppearance.theme());
        CornerGeometry.drawRoundedRect(canvas, chip.x(), chip.y(), chip.w(), chip.h(),
                chipRadius, Color.makeARGB(215, 20, 22, 30));
        if (bannerHover > 0.01F) {
            CornerGeometry.drawRoundedRect(canvas, chip.x(), chip.y(), chip.w(), chip.h(),
                    chipRadius, Color.makeARGB((int) (60.0F * bannerHover), 255, 255, 255));
        }
        Font font = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
        SkiaFontRenderer.drawText(canvas, font, bannerBadgeLabel(),
                chip.x() + s(8), SkiaFontRenderer.centerBaselineY(font, chip.y() + chip.h() / 2.0F),
                Color.makeARGB(255, 255, 255, 255));
    }

    private void drawAvatar(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY) {
        UiLayout.Rect avatar = avatarRect(layout, scrollY);
        float outset = PlayerAvatar.isE33Chat()
                ? avatar.w() * UiTokens.E33CHAT_PROFILE_HAT_OUTSET_RATIO : 0.0F;
        if (avatar.bottom() + outset < layout.list.y() || avatar.y() - outset > layout.list.bottom()) {
            return;
        }
        if (PlayerAvatar.drawE33Chat(canvas, subjectUuid(), subjectName(),
                avatar.x(), avatar.y(), avatar.w(), outset)) {
            return;
        }
        avatarScale.begin(canvas, avatar.x() + avatar.w() / 2.0F, avatar.y() + avatar.h() / 2.0F);
        try {
            // The panelBg ring under the bitmap is the QQ separator: an opaque
            // panel-coloured circle one hairline wider than the avatar
            // (AvatarRing owns the pad) — the old s(2) pad plus the outline left
            // a visible strip of panel colour between bitmap and rim.
            float ring = com.atom.chat.render.AvatarRing.SEPARATOR_PX;
            CornerGeometry.drawRoundedRect(canvas, avatar.x() - ring, avatar.y() - ring,
                    avatar.w() + ring * 2.0F, avatar.h() + ring * 2.0F,
                    (avatar.w() + ring * 2.0F) / 2.0F, UiTokens.withAlpha(panelRgb(), 255));
            // The local custom avatar when the subject is self and one is
            // set (decoded off-thread; the skin shows while the decode is in
            // flight), the real skin otherwise — PlayerAvatar owns that chain.
            Image face = PlayerAvatar.face(subjectUuid(), subjectName());
            if (face != null) {
                SkiaImages.drawRoundedImage(canvas, face, avatar.x(), avatar.y(), avatar.w(), avatar.h(),
                        avatar.w() / 2.0F, SamplingMode.LINEAR);
            } else {
                // Fixed neutral placeholder for an absent face (content colour,
                // not chrome): reads on both polarities, so it stays literal.
                CornerGeometry.drawRoundedRect(canvas, avatar.x(), avatar.y(), avatar.w(), avatar.h(),
                        avatar.w() / 2.0F, Color.makeARGB(255, 120, 130, 145));
            }
            // Hover feedback regardless of whether an avatar is set: with no
            // custom avatar the tap opens the picker directly, so the affordance
            // must not vanish exactly when the avatar is clickable.
            if (avatarHover > 0.01F && avatarEditable()) {
                // Image scrim, not a card wash: the white lift sits on the avatar
                // bitmap itself, whose polarity no theme token knows about.
                CornerGeometry.drawRoundedRect(canvas, avatar.x(), avatar.y(), avatar.w(), avatar.h(),
                        avatar.w() / 2.0F, Color.makeARGB((int) (40.0F * avatarHover), 255, 255, 255));
            }
            // Hairline rim concentric with the avatar's own edge: AvatarRing
            // centres the stroke ON the bitmap edge and its separator's outer
            // edge lands on the stroke's outer edge, so the bitmap, the
            // separator and the rim share one outer boundary (the reported
            // "avatar and its rim must touch"). Not pixel-nudged: an offset
            // centre splits that boundary and leaves a seam on one side.
            // Polarity-adaptive UiTokens.rim, same ring language as the
            // swatches.
            com.atom.chat.render.AvatarRing.draw(canvas, avatar.x() + avatar.w() / 2.0F, avatar.y() + avatar.h() / 2.0F,
                    avatar.w() / 2.0F, UiTokens.rim(AtomChatAppearance.theme()));
        } finally {
            canvas.restore();
        }

        // Persistent edit badge at the avatar's bottom-right; only the local
        // player's avatar is editable.
        if (avatarEditable()) {
            UiLayout.Rect badge = badgeRect(layout, scrollY);
            float badgeRadius = UiTokens.radius(badge.w() / (2.0F * UiTokens.SCALE), AtomChatAppearance.theme());
            badgeScale.begin(canvas, badge.x() + badge.w() / 2.0F, badge.y() + badge.h() / 2.0F);
            try {
                // Badge is a fixed dark glass chip over an arbitrary avatar
                // bitmap: the fixed dark base plus white glyph/overlay is the
                // polarity-independent scrim language, so it stays literal.
                CornerGeometry.drawRoundedRect(canvas, badge.x(), badge.y(), badge.w(), badge.h(),
                        badgeRadius, Color.makeARGB(215, 20, 22, 30));
                if (badgeHover > 0.01F) {
                    CornerGeometry.drawRoundedRect(canvas, badge.x(), badge.y(), badge.w(), badge.h(),
                            badgeRadius, Color.makeARGB((int) (60.0F * badgeHover), 255, 255, 255));
                }
                drawIconCentered(canvas, AppIcons.ICON_EDIT_PATH,
                        badge.x() + badge.w() / 2.0F, badge.y() + badge.h() / 2.0F,
                        UiTokens.PROFILE_EDIT_BADGE * 0.55F, Color.makeARGB(255, 255, 255, 255));
            } finally {
                canvas.restore();
            }
        }
    }

    /** Name centred under the avatar, signature line under the name. */
    private void drawNameSignature(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY) {
        float nameBaseline = nameBaseline(layout, scrollY);
        float signBaseline = signatureBaseline(layout, scrollY);
        if (nameBaseline - UiTokens.PROFILE_NAME_FONT > layout.list.bottom()
                || signBaseline < layout.list.y()) {
            return;
        }
        float cx = layout.list.x() + layout.list.w() / 2.0F;
        Font nameFont = FontManager.boldFont(UiTokens.PROFILE_NAME_FONT);
        SkiaFontRenderer.drawTextCentered(canvas, nameFont, subjectName(), cx, nameBaseline, textPrimary());

        Font signFont = FontManager.font(UiTokens.PROFILE_SIGN_FONT);
        if (signatureEditing) {
            drawSignatureEditor(canvas, layout, signFont, scrollY);
            return;
        }
        String sig = signatureOfSubject();
        // Small pencil after the text on the owner's line only — the visible
        // "this is editable" affordance, riding the same brightness the line
        // itself shows under the pointer. Other players' placeholder stays
        // pen-free. The signature hit rect already spans the full list width,
        // so the pen needs no hit geometry of its own.
        float penSize = s(11);
        boolean own = subjectIsSelf();
        String text;
        int alpha;
        if (own && sig.isEmpty()) {
            // Unset own signature: the placeholder doubles as the tap-me
            // affordance, brightening under the pointer like the set line.
            text = tr("atomchat.profile.signature.placeholder");
            alpha = (int) (170 + 60 * signatureHover);
        } else if (!own) {
            // Other players' signatures are read-only; only unset text uses the placeholder.
            text = sig.isEmpty() ? tr("atomchat.profile.signature.placeholder") : sig;
            alpha = 200;
        } else {
            text = sig;
            alpha = (int) (220 + 35 * signatureHover);
        }
        // Reserve the pen's room up front so a near-max-width line never
        // pushes it past the list edge.
        float maxW = layout.list.w() - UiTokens.PROFILE_ROW_PAD * 2.0F;
        if (own) {
            maxW -= penSize + s(6);
        }
        String shown = SkiaFontRenderer.truncate(signFont, text, maxW);
        SkiaFontRenderer.drawTextCentered(canvas, signFont, shown, cx, signBaseline, sec(alpha));
        if (own) {
            float textW = SkiaFontRenderer.getStringWidth(signFont, shown);
            // drawTextCentered re-anchors the line with the cap-height
            // baseline, so signBaseline already IS the text's visual midline
            // — the pen rides it directly.
            drawIconCentered(canvas, AppIcons.ICON_EDIT_PATH,
                    cx + textW / 2.0F + s(6) + penSize / 2.0F,
                    signBaseline,
                    penSize, sec(alpha));
        }
    }

    /**
     * The inline signature editor: a form row on the signature band — the
     * label anchors what is being edited, the borrowed field's text draws
     * after it with a blinking accent caret, the key hint hugs the right edge
     * and an accent underline closes the row. Nothing here writes the config;
     * the commit path is {@link #endSignatureEdit} via the shell.
     */
    private void drawSignatureEditor(Canvas canvas, UiLayout layout, Font signFont, float scrollY) {
        // The editor row's geometry comes from the shared anchor computation,
        // so the drawn row and the shell-facing IME anchor can never drift.
        SignatureAnchor anchor = signatureEditorAnchor(layout, scrollY);
        float signBaseline = anchor.baselineY();
        float pad = UiTokens.PROFILE_ROW_PAD;
        String label = tr("atomchat.profile.signature.label");
        Font labelFont = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        SkiaFontRenderer.drawText(canvas, labelFont, label, layout.list.x() + pad, signBaseline, textPrimary());
        String hint = tr("atomchat.profile.signature.hint");
        Font hintFont = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
        float hintW = SkiaFontRenderer.getStringWidth(hintFont, hint);
        String shown = SkiaFontRenderer.truncate(signFont, signatureDraft, anchor.textMaxW());
        SkiaFontRenderer.drawText(canvas, signFont, shown, anchor.textX(), signBaseline, textPrimary());
        // Caret: the borrowed field is focused, so blink at the shown text's
        // end (the composer's own blink cadence, 500ms half-period).
        if (signatureFieldFocused && Animations.caretVisible(System.currentTimeMillis())) {
            float caretX = anchor.textX() + SkiaFontRenderer.getStringWidth(signFont, shown);
            float h = SkiaFontRenderer.textHeight(signFont);
            CornerGeometry.drawRoundedRect(canvas, caretX, signBaseline - h * 0.85F, s(1.5F), h, s(0.75F),
                    accentColor());
        }
        SkiaFontRenderer.drawText(canvas, hintFont, hint,
                layout.list.right() - pad - hintW, signBaseline, sec(170));
        CornerGeometry.drawRoundedRect(canvas, layout.list.x() + pad, signBaseline + s(4),
                layout.list.w() - pad * 2.0F, s(1.5F), s(0.75F), accentColor());
    }

    /** Text anchor geometry of the signature edit row, in virtual coordinates. */
    public record SignatureAnchor(float textX, float baselineY, float textMaxW, float lineH) {
    }

    /**
     * The signature editor's text anchor — the ONE computation both the draw
     * ({@link #drawSignatureEditor}) and the shell-facing {@link
     * #signatureImeAnchor} read: the draft's left edge, its baseline, its
     * width budget and the band's line height. No second set of constants.
     */
    private SignatureAnchor signatureEditorAnchor(UiLayout layout, float scrollY) {
        float pad = UiTokens.PROFILE_ROW_PAD;
        String label = tr("atomchat.profile.signature.label");
        Font labelFont = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        float textX = layout.list.x() + pad
                + SkiaFontRenderer.getStringWidth(labelFont, label) + s(10);
        String hint = tr("atomchat.profile.signature.hint");
        Font hintFont = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
        float hintW = SkiaFontRenderer.getStringWidth(hintFont, hint);
        float textMaxW = layout.list.right() - pad - textX - hintW - s(12);
        return new SignatureAnchor(textX, signatureBaseline(layout, scrollY),
                Math.max(s(24), textMaxW), UiTokens.PROFILE_SIGN_BAND);
    }

    /**
     * IME anchor for the shell: while the signature is being edited, the
     * shell parks a hidden EditBox's composing anchor on the signature band
     * instead of the docked input bar, and these are the geometry to feed
     * it — the draft text's start x and baseline y in this mod's virtual
     * coordinates, its max width and the band's line height. The values come
     * from the same {@link #signatureEditorAnchor} the draw uses, so the
     * anchor cannot drift from the drawn row. Not editing: {@code null} —
     * the shell keeps the EditBox parked on the docked input bar.
     */
    public SignatureAnchor signatureImeAnchor(UiLayout layout, float scrollY) {
        if (!signatureEditing) return null;
        var intro = pageContent().original(ProfileUi.INTRO);
        return intro == null ? null : signatureEditorAnchor(layout, intro.scroll(scrollY));
    }

    /**
     * Dashboard tiles: three independent cards, each a horizontal row — the
     * glyph at the left edge, the big value and the small label stacked to
     * its right. The tiles have no hit test of their own (onClick owns the
     * banner, the avatar, the badge, the menu and the copy buttons), so the
     * hover wash plus the PressScale bounce are pointer-language only — the
     * bounce is draw-only around the tile's centre, and the press half stays
     * dormant because the page is never told a tile is held down.
     */
    private void drawStatTiles(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY) {
        List<StatTile> tiles = statTiles();
        Font valueFont = FontManager.font(UiTokens.PROFILE_TILE_VALUE_FONT);
        Font labelFont = FontManager.font(UiTokens.PROFILE_TILE_LABEL_FONT);
        float iconPad = s(10);
        float iconSize = s(16);
        for (int i = 0; i < tiles.size(); i++) {
            UiLayout.Rect tile = tileRect(layout, i, scrollY, tiles.size());
            if (tile.bottom() < layout.list.y() || tile.y() > layout.list.bottom()) {
                continue;
            }
            float hover = tileHover.computeIfAbsent(i, k -> 0.0F);
            boolean over = tile.contains(vmx, vmy);
            hover = UiMotion.approach(hover, over ? 1.0F : 0.0F,
                    lastDtMs, UiMotion.HOVER_MS);
            tileHover.put(i, hover);
            // Same one-bounce-per-control language as the settings rows: hit
            // tests keep using the unscaled rect, the scale is draw-only.
            PressScale bounce = tileBounce.computeIfAbsent(i, k -> PressScale.bounce());
            bounce.update(over, false, lastDtMs, Animations.enabled(), tile.w());
            bounce.begin(canvas, tile.x() + tile.w() / 2.0F, tile.y() + tile.h() / 2.0F);
            try {
                AtomChatAppearance.drawCard(canvas, tile.x(), tile.y(), tile.w(), tile.h(),
                        UiTokens.profileRowRadius(AtomChatAppearance.theme()), hover);
                float cy = tile.y() + tile.h() / 2.0F;
                drawIconCentered(canvas, tiles.get(i).icon(),
                        tile.x() + iconPad + iconSize / 2.0F, cy, iconSize,
                        UiTokens.iconSecondary(180.0F + 45.0F * hover, AtomChatAppearance.theme()));
                float textX = tile.x() + iconPad + iconSize + s(8);
                float valueMaxW = tile.right() - s(10) - textX;
                String value = SkiaFontRenderer.truncate(valueFont, tiles.get(i).value(),
                        Math.max(s(16), valueMaxW));
                SkiaFontRenderer.drawText(canvas, valueFont, value, textX,
                        SkiaFontRenderer.centerBaselineY(valueFont, cy - s(5)), textPrimary());
                SkiaFontRenderer.drawText(canvas, labelFont, tiles.get(i).label(), textX,
                        SkiaFontRenderer.centerBaselineY(labelFont, cy + s(12)), sec(200));
            } finally {
                canvas.restore();
            }
        }
    }

    /**
     * The info card: ONE card holding every info row (the banner-card pass
     * merged the old per-row cards — the owner's intent was always one
     * surface). Rows sit contiguously at {@link UiTokens#PROFILE_ROW_H} each;
     * between them a hairline divider, indented to the row pad so it starts
     * where the label starts. The card bounces as ONE surface (the settings
     * about-page's third-party card language) and each row washes on hover;
     * there is no press half — the rows carry no action of their own, the
     * hover is the pointer language the design calls for. The bounce keeps
     * the card-level clip as its frame: the wash already ends flush at the
     * card's edges (clipped to its rounding), and at this card width the 4px
     * per-side budget compresses to ~1.016, which moves the label/value text
     * at most ~4px — well inside the row pad — so the clip never cuts a
     * visible hard edge into a scaled card.
     */
    private void drawInfoRows(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY,
                              List<ProfileUi.InfoRow> rows) {
        if (rows.isEmpty()) {
            return;
        }
        Font labelFont = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        Font valueFont = FontManager.font(UiTokens.PROFILE_ROW_VALUE_FONT);
        UiLayout.Rect card = infoCardRect(layout, rows.size(), scrollY);
        if (card.bottom() < layout.list.y() || card.y() > layout.list.bottom()) {
            return;
        }
        // One bounce around the card's centre, wrapped around the whole draw
        // (draw-only; hit tests keep the unscaled rect). The card-level clip
        // inside stays: the wash ends flush at the card's edges anyway, and
        // the ~1.016 scale at this width keeps the text inside the pad.
        infoCardScale.begin(canvas, card.x() + card.w() / 2.0F, card.y() + card.h() / 2.0F);
        try {
            AtomChatAppearance.drawCard(canvas, card.x(), card.y(), card.w(), card.h(),
                    UiTokens.profileRowRadius(AtomChatAppearance.theme()), 0.0F);
            canvas.save();
            try {
                // Hover washes and dividers clip to the card's rounding, so the
                // first and last rows' bands never bleed past the corners.
                CornerGeometry.clip(canvas, card.x(), card.y(), card.w(), card.h(),
                        UiTokens.profileRowRadius(AtomChatAppearance.theme()));
                float pad = UiTokens.PROFILE_ROW_PAD;
                for (int i = 0; i < rows.size(); i++) {
                    UiLayout.Rect row = rowRect(layout, i, rows.size(), scrollY);
                    if (row.bottom() < layout.list.y() || row.y() > layout.list.bottom()) {
                        continue;
                    }
                    float rowAlpha = rowHover.computeIfAbsent(i, k -> 0.0F);
                    if (rowAlpha > 0.01F) {
                        // Whole-row hover wash, the accent-dyed cardHover family.
                        CornerGeometry.drawRoundedRect(canvas, row.x(), row.y(), row.w(), row.h(),
                                0.0F, UiTokens.cardHover(rowAlpha, AtomChatAppearance.theme()));
                    }
                    if (i > 0) {
                        // Hairline divider, 1px at the card-edge alpha, indented
                        // to the row pad on both sides.
                        CornerGeometry.drawRoundedRect(canvas, card.x() + pad, row.y(),
                                card.w() - pad * 2.0F, UiTokens.s(1.0F), 0.0F, UiTokens.hairline(AtomChatAppearance.theme()));
                    }
                    float cy = row.y() + row.h() / 2.0F;
                    SkiaFontRenderer.drawText(canvas, labelFont, rows.get(i).label(),
                            row.x() + pad,
                            SkiaFontRenderer.centerBaselineY(labelFont, cy),
                            textPrimary());
                    String value = rows.get(i).value();
                    float valueMaxW = row.w() - pad * 2
                            - SkiaFontRenderer.getStringWidth(labelFont, rows.get(i).label());
                    // drawTextRight already centres on cy internally — passing a
                    // pre-converted baseline double-converts and draws the text high.
                    SkiaFontRenderer.drawTextRight(canvas, valueFont,
                            SkiaFontRenderer.truncate(valueFont, value, Math.max(s(24), valueMaxW)),
                            row.right() - pad,
                            cy,
                            textPrimary());
                }
            } finally {
                canvas.restore();
            }
        } finally {
            canvas.restore();
        }
    }

    /**
     * The bottom identity card: one big card filling the remaining list
     * height. It carries the UUID (copy-full-value via the docked button —
     * long values truncate with the ellipsis and still copy whole) and, when
     * the subject is on the block list, the blocked marker row. There is no
     * "first met" row: the mod keeps no such field anywhere.
     */
    private void drawIdentityCard(Canvas canvas, UiLayout layout, UiLayout.Rect card,
                                  boolean inlineCopy) {
        if (card.bottom() < layout.list.y() || card.y() > layout.list.bottom()) {
            return;
        }
        identityCardScale.begin(canvas, card.x() + card.w()/2F, card.y() + card.h()/2F);
        try {
        AtomChatAppearance.drawCard(canvas, card.x(), card.y(), card.w(), card.h(),
                UiTokens.profileRowRadius(AtomChatAppearance.theme()), identityHover);
        float pad = UiTokens.PROFILE_ROW_PAD;
        Font labelFont = FontManager.font(UiTokens.PROFILE_ROW_FONT);
        Font valueFont = FontManager.font(UiTokens.PROFILE_ROW_VALUE_FONT);
        // UUID row: label left, truncated value right, copy button after the
        // label (the same docking language the info rows used to carry).
        float rowY = card.y() + pad;
        float cy = rowY + UiTokens.PROFILE_ROW_H / 2.0F;
        String uuidLabel = tr("atomchat.profile.uuid");
        SkiaFontRenderer.drawText(canvas, labelFont, uuidLabel, card.x() + pad,
                SkiaFontRenderer.centerBaselineY(labelFont, cy), textPrimary());
        String uuid = subjectUuid() != null ? subjectUuid().toString() : "-";
        float copySize = inlineCopy ? s(22) : 0F;
        float valueMaxW = card.w() - pad * 2
                - SkiaFontRenderer.getStringWidth(labelFont, uuidLabel) - s(8) - copySize - s(10);
        SkiaFontRenderer.drawTextRight(canvas, valueFont,
                SkiaFontRenderer.truncate(valueFont, uuid, Math.max(s(24), valueMaxW)),
                card.right() - pad, cy, textPrimary());
        if (inlineCopy) drawCopyButton(canvas, card, lastDtMs);
        // Blocked marker row, only when the subject is actually blocked — the
        // marker red is the destructive-confirm literal the clear-skin row
        // uses, on purpose: this is a warning, not a theme colour.
        if (BlockList.isBlocked(subjectName())) {
            float row2Y = rowY + UiTokens.PROFILE_ROW_H + UiTokens.SETTINGS_ROW_GAP;
            float cy2 = row2Y + UiTokens.PROFILE_ROW_H / 2.0F;
            SkiaFontRenderer.drawText(canvas, labelFont, tr("atomchat.profile.blockstate"),
                    card.x() + pad, SkiaFontRenderer.centerBaselineY(labelFont, cy2), textPrimary());
            SkiaFontRenderer.drawTextRight(canvas, valueFont, tr("atomchat.profile.blocked.yes"),
                    card.right() - pad, cy2, Color.makeARGB(255, 235, 64, 52));
        }
        } finally { canvas.restore(); }
    }

    private void drawAvatarMenu(Canvas canvas, UiLayout.Rect menu,
                                List<UiContributions.Entry<ProfileUi.Action>> actions) {
        if (menuAnim < 0.01F) return;
        boolean clearEnabled = customAvatarActive();
        boolean armed = clearEnabled && clearAvatarArmed();
        Font font = FontManager.font(UiTokens.FONT_BUTTON);
        canvas.save();
        try (Paint layer = new Paint()) {
            // Same entrance language as the bubble context menu: layer alpha
            // fade plus a subtle scale from the menu's top centre.
            layer.setColor(Color.makeARGB((int) (255.0F * menuAnim), 0, 0, 0));
            canvas.saveLayer(Rect.makeXYWH(menu.x() - UiTokens.PROFILE_AVATAR_MENU_SHADOW_PAD, menu.y() - UiTokens.PROFILE_AVATAR_MENU_SHADOW_PAD,
                    menu.w() + (2 * UiTokens.PROFILE_AVATAR_MENU_SHADOW_PAD), menu.h() + (2 * UiTokens.PROFILE_AVATAR_MENU_SHADOW_PAD)), layer);
            float sc = 0.94F + 0.06F * menuAnim;
            canvas.translate(menu.x() + menu.w() / 2.0F, menu.y());
            canvas.scale(sc, sc);
            canvas.translate(-(menu.x() + menu.w() / 2.0F), -menu.y());
            // The one right-click-menu language (MenuPopup owns the plate for
            // every menu in the mod): fixed dark surface (35,39,47), radius
            // and shadow tokens. Popups keep their own fixed polarity, so no
            // theme token applies.
            MenuPopup.drawSurface(canvas, menu.x(), menu.y(), menu.w(), menu.h());
            for (int i = 0; i < actions.size(); i++) {
                var action = actions.get(i);
                var rect = menuItemRect(menu, i, actions.size());
                float cy = rect.y() + rect.h() / 2.0F;
                boolean restore = isNative(action, ProfileUi.RESTORE_SKIN);
                boolean clearArmed = restore && armed;
                // Each item bounces around its own rect centre, so the icon and
                // label travel with the capsule instead of drifting out of it.
                MenuPopup.beginRowBounce(canvas, menuItemScale.computeIfAbsent(action.id(), key -> PressScale.bounce()),
                        menu.x() + menu.w() / 2.0F, cy);
                try {
                    // The wash, inset and bounce budget all live in MenuPopup —
                    // the shared language of every right-click menu.
                    MenuPopup.drawRowWash(canvas, menu.x(), rect.y(), menu.w(), rect.h(),
                            menuItemHover.getOrDefault(action.id(), 0.0F));
                    boolean rowEnabled = !restore || clearEnabled;
                    // Literal ink colours on the fixed dark menu: armed red is the
                    // destructive-confirm language, grey the disabled state, white
                    // the resting label — none of them follow the theme.
                    int labelColor;
                    if (clearArmed) {
                        labelColor = Color.makeARGB(255, 235, 64, 52);
                    } else if (!rowEnabled) {
                        labelColor = Color.makeARGB(255, 130, 140, 155);
                    } else {
                        labelColor = Color.makeARGB(255, 255, 255, 255);
                    }
                    Path icon = restore ? AppIcons.ICON_TAB_PROFILE_PATH
                            : isNative(action, ProfileUi.CHANGE_AVATAR) ? AppIcons.ICON_EDIT_PATH : TablerIcons.ARROW_UP_RIGHT;
                    drawIconCentered(canvas, icon, menu.x() + UiTokens.PROFILE_AVATAR_MENU_ICON_X, cy,
                            UiTokens.CONTEXT_ICON_SIZE, labelColor);
                    String label = actionLabel(action, clearArmed);
                    if (action.value() instanceof ProfileUi.Button) {
                        float available = menu.w() - UiTokens.PROFILE_AVATAR_MENU_TEXT_X - UiTokens.PROFILE_AVATAR_MENU_END_PAD;
                        label = SkiaFontRenderer.truncate(font, label, Math.max(0F, available));
                    }
                    SkiaFontRenderer.drawText(canvas, font, label, menu.x() + UiTokens.PROFILE_AVATAR_MENU_TEXT_X,
                            SkiaFontRenderer.centerBaselineY(font, cy), labelColor);
                } finally {
                    MenuPopup.endRowBounce(canvas);
                }
            }
            // Close the saveLayer; the finally below closes the outer save().
            // A saveLayer per frame with no matching restore leaks one matrix
            // level per frame and drags the whole UI off-screen.
            canvas.restore();
        } finally {
            canvas.restore();
        }
    }

    private static void drawIconCentered(Canvas canvas, Path icon, float cx, float cy, float size, int color) {
        Rect b = OutlineIconBounds.of(icon);
        if (b == null || b.isEmpty()) {
            return;
        }
        float scale = size / Math.max(b.getWidth(), b.getHeight());
        canvas.save();
        try {
            canvas.translate(cx - (b.getLeft() + b.getRight()) / 2.0F * scale,
                    cy - (b.getTop() + b.getBottom()) / 2.0F * scale);
            canvas.scale(scale, scale);
            try (Paint paint = new Paint().setColor(color).setAntiAlias(true)
                    .setMode(PaintMode.STROKE)
                    .setStrokeWidth(UiTokens.iconStroke(size) / scale)
                    .setStrokeCap(PaintStrokeCap.ROUND)
                    .setStrokeJoin(PaintStrokeJoin.ROUND)) {
                canvas.drawPath(icon, paint);
            }
        } finally {
            canvas.restore();
        }
    }
}
