package com.atom.chat.page;

import com.atom.chat.render.ScrollEdgeFade;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.ui.AtomChatAppearance;
import com.atom.chat.nav.PageNavAxis;
import com.atom.chat.ui.UiStagger;
import com.atom.chat.config.AtomChatConfig;

import com.atom.chat.chat.BlockList;
import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.chat.PrivateChatStore;
import com.atom.chat.api.ui.ConversationUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.channel.ChannelFeed;
import com.atom.chat.channel.ChannelInbox;
import com.atom.chat.font.FontManager;
import com.atom.chat.image.PlayerAvatar;
import com.atom.chat.render.SkiaImages;
import com.atom.lib.design.atomchat.SkiaDraw;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.render.CardShadowReach;
import com.atom.chat.settings.SettingsGroupFrontend;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.ui.FoldableSectionHeader;
import com.atom.chat.ui.Animations;
import com.atom.lib.design.atomchat.AppIcons;
import com.atom.chat.ui.PanelOpenMotion;
import com.atom.chat.ui.PressScale;
import com.atom.chat.ui.UiLayout;
import com.atom.chat.ui.UiMotion;
import com.atom.lib.design.atomchat.UiTokens;
import static com.atom.lib.design.atomchat.UiTokens.s;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Color;
import io.github.humbleui.skija.ColorFilter;
import io.github.humbleui.skija.ColorMatrix;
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

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * QQ-style conversation list root page: Public is always first, then every
 * online player (server contact book), then recently-chatted offline players.
 */
public final class ConversationListPage {

    /**
     * Page-entrance stagger: rows rise 18px into place, 25ms apart, capped at
     * 10 items. Navigation records each painted row transform for pointer inversion;
     * the independent press feedback retains its existing draw-only hit policy. Armed by the navigation hooks (clearWorldScroll and the
     * transient-UI reset); long-settled until then, so golden frames and
     * probes never see a half-drawn list.
     */
    private final UiStagger.Entrance entrance = new UiStagger.Entrance();

    /** Arms the same item clock for navigation arrivals and local chip changes. */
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
     * Keeps the rows settled: used when the page envelope already owns the
     * arrival. Two motions over the same content (page drift + row rise) read as
     * a jump, so the navigation arms exactly one of them.
     */
    public void markSettled() {
        entrance.markSettled();
    }
    private static final float ROW_H = UiTokens.s(64);
    private static final float ROW_GAP = UiTokens.s(8);
    private static final float AVATAR = UiTokens.s(44);
    private static final float AVATAR_RADIUS = UiTokens.s(12);
    private static final float ICON_INSET = UiTokens.s(10);
    private static final float DIVIDER_H = UiTokens.SETTINGS_LABEL_H;
    /**
     * Luminance weights of the Rec. 709 primaries, repeated on all three
     * output rows so the colour matrix maps every channel to the same grey.
     * Named because the values are the documentation: the matrix is
     * otherwise an opaque block of sixteen numbers.
     */
    private static final float[] BLOCKED_LUMA = {
            0.2126F, 0.7152F, 0.0722F, 0, 0,
            0.2126F, 0.7152F, 0.0722F, 0, 0,
            0.2126F, 0.7152F, 0.0722F, 0, 0,
            0, 0, 0, 1, 0
    };
    /**
     * Greyscale filter and layer paint for blocked rows, built once instead
     * of per row per frame. Both are immutable once constructed and shared by
     * every row, which is what makes one static pair safe: the filter only
     * wraps the constant matrix above and the paint never has its colour or
     * filter mutated afterwards, so no row can observe another row's state.
     * Deliberately never closed. Skija's managed handles are reclaimed by a
     * Cleaner once unreachable, and closing a shared instance would leave the
     * next frame drawing through a freed native pointer. Process lifetime is
     * the intended lifetime, the same contract AppIcons' paths and
     * SkiaDraw.SHADOW_PAINT already rely on.
     */
    private static final ColorFilter BLOCKED_FILTER =
            ColorFilter.makeMatrix(new ColorMatrix(BLOCKED_LUMA));
    private static final Paint BLOCKED_LAYER =
            new Paint().setColorFilter(BLOCKED_FILTER);

    /**
     * Player-card order, hoisted out of {@link #rows()} so the comparator chain
     * is built once instead of being re-assembled (and re-allocated) every frame.
     */
    private static final Comparator<Row> PLAYER_ORDER = Comparator
            .comparing((Row r) -> r.online() ? 0 : 1)
            .thenComparing(r -> r.online() ? 0 : (r.unread() > 0 ? 0 : 1))
            .thenComparing(r -> r.online() && r.latest() == null ? 1 : 0)
            .thenComparing(r -> r.latest() != null ? -r.latest().getTimestamp() : 0L)
            .thenComparing(r -> r.latest() == null ? r.title().toLowerCase(java.util.Locale.ROOT) : "");

    private final PageHost host;

    /**
     * One bounce spring per row index. {@link #rowHover} gets away with one
     * shared scalar because only one row can carry the wash at a time, but a
     * spring has to hold its own value while it settles, so rows cannot share
     * one - hence a map grown on demand instead of a scalar field.
     */
    private final Map<Integer, PressScale> rowScale = new HashMap<>();
    /**
     * Row of the last click, still inside the pressed phase of its bounce. A row
     * click opens the conversation immediately, so no release ever reaches this
     * page; the dip is therefore a one-shot pulse timed here rather than a state
     * the shell has to hold - the same model {@code EmojiPanel} uses for its
     * cells, which have the same fire-and-forget click.
     */
    private int pressedRow = -1;
    private long pressedRowAtMs;
    private static final long ROW_PULSE_MS = 110;
    private float rowHover;
    /** Row the current {@link #rowHover} alpha belongs to; fades out on exit. */
    private int hoverRowIndex = -1;
    private int hoveredIndex = -1;
    private long lastFrameMs = System.currentTimeMillis();
    private final Map<String, FoldState> folds = new HashMap<>();
    private final Map<String, Float> headerHeights = new HashMap<>();
    private long foldMeasuredAtMs = System.currentTimeMillis();
    private static final float FOLD_TAU_MS = SettingsGroupFrontend.FOLD_TAU_MS;
    private static final float FOLD_MIN_DRAWN = SettingsGroupFrontend.MIN_DRAWN;
    private static final ConversationUi.Group PRIVATE_HEADER = new ConversationUi.Group(
            "atomchat.conversation.private_group", com.atom.chat.ui.TablerIcons.MESSAGE_DOTS, true);

    private static final class FoldState {
        private boolean expanded;
        private float progress;

        private FoldState(boolean expanded) {
            this.expanded = expanded;
            progress = expanded ? 1.0F : 0.0F;
        }
    }

    public void toggleGroup(Row header) {
        var fold = folds.get(header.id());
        if (fold == null) return;
        fold.expanded = !fold.expanded;
        if (!Animations.enabled()) fold.progress = fold.expanded ? 1.0F : 0.0F;
    }

    private float rowExpansion(Row row) {
        var fold = row.groupId() == null ? null : folds.get(row.groupId());
        return fold == null ? 1.0F : fold.progress;
    }

    private boolean rowInteractive(Row row) {
        var fold = row.groupId() == null ? null : folds.get(row.groupId());
        return fold == null || fold.expanded && fold.progress >= FOLD_MIN_DRAWN;
    }

    private float rowHeight(Row row) {
        return row.kind() == RowKind.DIVIDER ? headerHeights.getOrDefault(row.id(), DIVIDER_H)
                : ROW_H * rowExpansion(row);
    }

    private float rowAdvance(List<Row> rows, int index) {
        float gap = index + 1 < rows.size() ? ROW_GAP * rowExpansion(rows.get(index + 1)) : 0.0F;
        return rowHeight(rows.get(index)) + gap;
    }

    public enum RowKind { PUBLIC, PLAYER, DIVIDER, CHANNEL, ADDON }

    public record Row(RowKind kind, PlayerRef player, ChatMessage latest,
                      int unread, boolean online, boolean blocked, ChannelInbox.Row channel,
                      String id, String groupId, ConversationUi.Item contribution) {
        public Row(RowKind kind, PlayerRef player, ChatMessage latest, int unread, boolean online, boolean blocked) {
            this(kind, player, latest, unread, online, blocked, null);
        }

        public Row(RowKind kind, PlayerRef player, ChatMessage latest, int unread, boolean online,
                   boolean blocked, ChannelInbox.Row channel) {
            this(kind, player, latest, unread, online, blocked, channel, null, null, null);
        }

        private Row inSlot(String id, String groupId) {
            return new Row(kind, player, latest, unread, online, blocked, channel, id, groupId, contribution);
        }

        public Object clickIdentity() {
            String route = contribution instanceof ConversationUi.Channel addon ? addon.pageId() : null;
            return new RowIdentity(id, groupId, kind, route);
        }

        public String title() {
            if (contribution instanceof ConversationUi.Channel addon) return tr(addon.titleKey());
            if (channel != null) return channel.entry().label();
            if (kind == RowKind.PUBLIC) return tr("atomchat.conversation.world");
            return player != null ? player.realName() : "";
        }
    }

    private record RowIdentity(String id, String groupId, RowKind kind, String route) {}

    public record RowHit(Row row, int index, float x, float y, float w, float h) {
        public boolean contains(float px, float py) {
            return px >= x && px <= x + w && py >= y && py <= y + h;
        }
    }

    public ConversationListPage(PageHost host) {
        this.host = host;
    }

    /** Title/name colour — follows the interface text colour setting. */
    private static int textPrimary() {
        return com.atom.chat.config.AtomChatConfig.get().textPrimaryColor;
    }

    /** Preview/time/muted colour — follows the secondary text colour setting. */
    private static int textSecondary(int alpha) {
        int c = com.atom.chat.config.AtomChatConfig.get().textSecondaryColor;
        return Color.makeARGB(alpha, (c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF);
    }

    private static String tr(String key, Object... args) {
        return Text.translatable(key, args).getString();
    }

    /**
     * The row list rebuilds at most every 250ms: render/measure/hit ask for it
     * every frame, but the underlying data (unread counts, latest messages,
     * online set) changes at human speed. Cheap bound instead of change hooks
     * in three stores.
     */
    private static final long ROWS_REBUILD_MS = 250L;
    private List<Row> cachedRows = List.of();
    private long rowsBuiltAt = Long.MIN_VALUE / 2L;
    private boolean rowsDirty = true;
    private long channelRevision = -1;
    private long extensionRevision = -1;
    private final ChannelFeed channelFeed = new ChannelFeed();

    public ChannelFeed channelFeed() { return channelFeed; }

    /** Row list in display order (cached; see {@link #ROWS_REBUILD_MS}). */
    public List<Row> rows() {
        long now = UiStagger.frameTimeMillis();
        long revision = ChannelInbox.INSTANCE.revision(System.nanoTime());
        long uiRevision = UiContributions.revision();
        if (rowsDirty || channelRevision != revision || extensionRevision != uiRevision
                || now - rowsBuiltAt >= ROWS_REBUILD_MS) {
            cachedRows = buildRows();
            channelRevision = revision;
            extensionRevision = uiRevision;
            rowsBuiltAt = now;
            rowsDirty = false;
        }
        return cachedRows;
    }

    /** Forces the next {@link #rows()} call to rebuild (rarely needed — the throttle covers it). */
    public void invalidateRows() {
        rowsDirty = true;
    }

    private List<Row> buildRows() {
        MinecraftClient client = MinecraftClient.getInstance();
        List<Row> all = new ArrayList<>();
        all.add(new Row(RowKind.PUBLIC, null, latestPublic(), ChatStore.publicUnread(), true, false));

        // Only online players get a conversation card. Offline partners keep
        // their history on disk (when persistence is on) and their card reappears
        // the moment they join — listing every former teammate forever cost a
        // skin resolve and a sort pass per rebuild for rows nobody can message.
        List<PlayerRef> online = onlinePlayers();
        for (PlayerRef p : online) {
            if (p.equals(ownRef(client))) {
                continue;
            }
            ChatMessage latest = PrivateChatStore.latest(p);
            boolean blocked = BlockList.isBlocked(p);
            all.add(new Row(RowKind.PLAYER, p, latest, PrivateChatStore.unread(p), true, blocked));
        }

        // Sort only player rows after Public by the agreed rules: dynamic chats
        // first (latest activity descending), static/no-history by name. Public
        // is always row 0.
        List<Row> sortedPlayers = new ArrayList<>(all.subList(1, all.size()));
        sortedPlayers.sort(PLAYER_ORDER);
        var defaults = new ArrayList<UiContributions.Entry<ConversationUi.Item>>();
        var hostRows = new HashMap<String, Row>();
        addHostRow(defaults, hostRows, ConversationUi.PUBLIC, all.get(0));
        for (var channel : ChannelInbox.INSTANCE.rows(System.nanoTime())) {
            var key = channel.entry().key();
            String id = ConversationUi.serverChannel(key.backend(), key.channel());
            addHostRow(defaults, hostRows, id,
                    new Row(RowKind.CHANNEL, null, null, channel.unread(), true, false, channel, id, null, null));
        }
        defaults.add(new UiContributions.Entry<>(ConversationUi.PRIVATE, PRIVATE_HEADER));
        var privateItems = new ArrayList<UiContributions.Entry<ConversationUi.Member>>();
        for (var row : sortedPlayers) {
            String name = row.player().realName();
            if (name == null) continue;
            String id = ConversationUi.player(name);
            privateItems.add(new UiContributions.Entry<>(id, ConversationUi.HostRow.INSTANCE));
            hostRows.put(id, row);
        }

        var result = new ArrayList<Row>();
        boolean sandbox = com.atom.chat.onboarding.TutorialSandbox.active();
        for (var item : sandbox ? defaults : ConversationUi.items().resolve(defaults)) {
            if (item.value() instanceof ConversationUi.Member member) {
                addMember(result, hostRows, item.id(), null, member);
            } else if (item.value() instanceof ConversationUi.Group group) {
                String id = item.id();
                List<UiContributions.Entry<ConversationUi.Member>> members =
                        ConversationUi.PRIVATE.equals(id) ? privateItems : List.of();
                if (!sandbox) members = ConversationUi.members(id).resolve(members);
                var children = new ArrayList<Row>();
                for (var entry : members) addMember(children, hostRows, entry.id(), id, entry.value());
                if (children.isEmpty() && group == PRIVATE_HEADER) continue;
                folds.computeIfAbsent(id, key -> new FoldState(group.initiallyExpanded()));
                result.add(new Row(RowKind.DIVIDER, null, null, 0, false, false, null, id, null, group));
                result.addAll(children);
            }
        }
        return List.copyOf(result);
    }

    private static void addHostRow(List<UiContributions.Entry<ConversationUi.Item>> defaults,
                                   Map<String, Row> rows, String id, Row row) {
        defaults.add(new UiContributions.Entry<>(id, ConversationUi.HostRow.INSTANCE));
        rows.put(id, row);
    }

    private static void addMember(List<Row> rows, Map<String, Row> hostRows, String id, String groupId,
                                  ConversationUi.Member member) {
        if (member instanceof ConversationUi.Channel addon) {
            if (addon.available()) rows.add(new Row(RowKind.ADDON, null, null, addon.unreadCount(), true,
                    false, null, id, groupId, addon));
        } else {
            Row hostRow = hostRows.get(id);
            if (hostRow != null) rows.add(hostRow.inSlot(id, groupId));
        }
    }

    static Row divider() {
        return new Row(RowKind.DIVIDER, null, null, 0, false, false, null,
                ConversationUi.PRIVATE, null, PRIVATE_HEADER);
    }

    private static List<PlayerRef> onlinePlayers() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getNetworkHandler() == null) {
            return List.of();
        }
        List<PlayerRef> out = new ArrayList<>();
        for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
            String name = entry.getProfile().getName();
            if (name == null || name.isBlank()) {
                continue;
            }
            out.add(PlayerRef.of(entry.getProfile().getId(), name));
        }
        return out;
    }

    private static boolean isOnline(PlayerRef player) {
        if (player == null) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.getNetworkHandler() == null) {
            return false;
        }
        for (PlayerListEntry entry : client.getNetworkHandler().getPlayerList()) {
            if (player.uuid() != null && player.uuid().equals(entry.getProfile().getId())) {
                return true;
            }
            if (player.realName() != null && player.realName().equalsIgnoreCase(entry.getProfile().getName())) {
                return true;
            }
        }
        return false;
    }

    private static PlayerRef ownRef(MinecraftClient client) {
        if (client == null || client.player == null) {
            return null;
        }
        return PlayerRef.of(client.player.getUuid(), client.player.getName().getString());
    }

    private float measuredContent;

    public float measureContent(UiLayout layout) {
        if (channelFeed.active() != null) return measuredContent = channelFeed.measure(layout);
        // Measurement takes the frame's expansion snapshot. Draw and hit only
        // read it, so all three consumers walk exactly the same row geometry.
        long now = UiStagger.frameTimeMillis();
        float dt = Math.min(50.0F, Math.max(0.0F, now - foldMeasuredAtMs));
        foldMeasuredAtMs = now;
        List<Row> rows = rows();
        for (var fold : folds.values()) {
            float target = fold.expanded ? 1.0F : 0.0F;
            fold.progress = Animations.enabled()
                    ? UiMotion.expApproach(fold.progress, target, dt, FOLD_TAU_MS) : target;
        }
        headerHeights.clear();
        float width = FoldableSectionHeader.bounds(layout.list, 0, DIVIDER_H).w();
        for (var row : rows) {
            if (row.contribution() instanceof ConversationUi.Group group) {
                headerHeights.put(row.id(), FoldableSectionHeader.height(tr(group.titleKey()), width, true));
            }
        }
        float total = UiTokens.ROOT_CONTENT_GAP;
        for (int i = 0; i < rows.size(); i++) {
            total += rowAdvance(rows, i);
        }
        return measuredContent = total;
    }

    static boolean showEmptyPlayerNotice(List<Row> rows) {
        return rows.stream().noneMatch(row -> row.kind() == RowKind.PLAYER || row.kind() == RowKind.CHANNEL || row.kind() == RowKind.ADDON);
    }

    public void render(Canvas canvas, UiLayout layout, float vmx, float vmy, float scrollY) {
        var channel = channelFeed.active();
        if (channel != null) {
            staggerHits.clear();
            channelFeed.render(canvas, layout, channel, scrollY, measuredContent - layout.list.h(), vmx, vmy,
                    textPrimary(), textSecondary(255), ConversationListPage::tr);
            return;
        }
        long now = UiStagger.frameTimeMillis();
        staggerHits.clear();
        float dt = Math.min(50.0F, Math.max(1.0F, now - lastFrameMs));
        lastFrameMs = now;
        List<Row> rows = rows();
        int hovered = -1;
        float emptyTop = 0.0F;
        // The nav style as an axis, resolved once per frame: SLIDE moves rows
        // horizontally only, ZOOM lifts and scales them. One mapping per
        // surface, so the two styles cannot leak into each other.
        UiStagger.Axis axis = PageNavAxis.current();
        // A SLIDE row starts up to ITEM_STYLE_SLIDE_PX right of its slot,
        // which is past the viewport's right edge (the clip only clears the
        // row gap on each side) - the rounded corner would be shaved off on
        // the way in. Widening the right edge by exactly the drift budget
        // while travel remains keeps it whole; once every slot has landed
        // the clip is the plain viewport again.
        float driftClipPad = axis == UiStagger.Axis.HORIZONTAL && !UiStagger.itemsSettled(entrance, now)
                ? UiStagger.ITEM_STYLE_SLIDE_PX : 0.0F;
        try (var scrollClip = ScrollEdgeFade.clip(canvas, layout.list.x() - CardShadowReach.PAD, layout.list.y(),
                layout.list.w() + driftClipPad + CardShadowReach.PAD * 2, layout.list.h(),
                scrollY, measuredContent - layout.list.h())) {
            staggerHits.clipVertically(layout.list.y(), layout.list.bottom());
            float y = contentTop(layout, scrollY);
            // Stagger position = the row's slot inside the VISIBLE viewport, so
            // scrolling never re-plays an entrance for rows already on screen
            // (the index is taken from the sorted draw order rather than the
            // absolute list index).
            int staggerIndex = 0;
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                float h = rowHeight(row);
                float expansion = rowExpansion(row);
                if (expansion >= FOLD_MIN_DRAWN
                        && y + h >= layout.list.y() && y <= layout.list.bottom()) {
                    if (row.kind() == RowKind.DIVIDER) {
                        RowHit rect = rowRect(i, layout, y);
                        boolean over = rect.contains(vmx, vmy) && layout.list.contains(vmx, vmy);
                        PressScale press = rowScale.computeIfAbsent(i, k -> PressScale.bounce());
                        press.update(over, pressedRow == i && now - pressedRowAtMs < ROW_PULSE_MS,
                                dt, Animations.enabled(), rect.w());
                        // A hairline left un-faded would hang alone while the
                        // cards beside it are still transparent.
                        float rowAlpha = UiStagger.itemAlpha(entrance, staggerIndex, now);
                        float rowRise = UiStagger.itemRise(entrance, staggerIndex, now, axis);
                        float styleDx = styleDriftDx(axis, staggerIndex, now);
                        staggerHits.add(new UiLayout.Rect(rect.x(), y, rect.w(), h), styleDx,
                                rowRise, UiStagger.itemStyleZoomScale(entrance, staggerIndex, now, axis));
                        canvas.save();
                        Paint dividerLayer = null;
                        try {
                            if (rowAlpha < 0.995F) {
                                dividerLayer = new Paint().setAlphaf(rowAlpha);
                                // Union of the slot and the travel, plus the
                                // shadow's reach: saveLayer clips at its rect.
                                canvas.saveLayer(CardShadowReach.layerRect(
                                        rect.x(), y, rect.w(), h, rowRise, styleDx), dividerLayer);
                            }
                            canvas.translate(0.0F, rowRise);
                            applyStyleMotion(canvas, axis, new UiLayout.Rect(rect.x(), y, rect.w(), h),
                                    styleDx, staggerIndex, now);
                            press.begin(canvas, rect.x() + rect.w() / 2.0F, y + h / 2.0F);
                            try {
                                drawDivider(canvas, row, new UiLayout.Rect(rect.x(), y, rect.w(), h));
                            } finally {
                                canvas.restore();
                            }
                        } finally {
                            if (dividerLayer != null) {
                                dividerLayer.close();
                                canvas.restore();
                            }
                            canvas.restore();
                        }
                        staggerIndex++;
                    } else {
                        RowHit rect = rowRect(i, layout, y);
                        boolean over = rect.contains(vmx, vmy) && layout.list.contains(vmx, vmy);
                        if (over) {
                            hovered = i;
                        }
                        boolean pulsing = pressedRow == i
                                && now - pressedRowAtMs < ROW_PULSE_MS;
                        // Entrance rise (unit V): draw-only, never gates input.
                        // The offset and the fade are the SAME progress value,
                        // so a row is never seen fully opaque in a shifted
                        // position — that read as a jump.
                        float rowAlpha = UiStagger.itemAlpha(entrance, staggerIndex, now);
                        float rowRise = UiStagger.itemRise(entrance, staggerIndex, now, axis);
                        // The style channel rides that SAME progress (never a
                        // second clock): SLIDE drifts the row in from the right,
                        // ZOOM settles it from 0.97. The axis decides which one,
                        // so a SLIDE row never also rises.
                        float styleDx = styleDriftDx(axis, staggerIndex, now);
                        boolean stylePainted = rowAlpha < .995F || expansion < 1.0F;
                        PressScale bounce = rowScale.computeIfAbsent(i, k -> PressScale.bounce());
                        bounce.update(over, pulsing, dt, Animations.enabled(), rect.w());
                        float bounceScale = bounce.scale();
                        float hitScale = stylePainted ? UiStagger.itemStyleZoomScale(entrance, staggerIndex, now, axis) : 1;
                        if (row.kind() == RowKind.PUBLIC) hitScale *= bounceScale;
                        staggerHits.add(new UiLayout.Rect(rect.x(), y, rect.w(), h), stylePainted ? styleDx : 0,
                                rowRise + (UiTokens.SETTINGS_FOLD_LIFT * (1 - expansion)),
                                hitScale);
                        if (expansion < 1.0F) {
                            canvas.save();
                            try {
                                // The clip runs to the row's sunk position so the
                                // entrance's rise is not shaved off at the slot edge.
                                CornerGeometry.clip(canvas, layout.list.x() - CardShadowReach.PAD, y,
                                        layout.list.w() + styleDx + CardShadowReach.PAD * 2, h + rowRise, 0.0F);
                                // The fold's own fade multiplies the entrance's:
                                // one layer, so the row cannot be opaque under a
                                // fold that is still opening.
                                // The fold opens the row downward on top of its
                                // entrance travel, so the layer has to hold
                                // both before the shadow reach is added.
                                float foldLift = UiTokens.SETTINGS_FOLD_LIFT * (1.0F - expansion);
                                try (Paint alpha = new Paint().setAlphaf(expansion * rowAlpha)) {
                                    canvas.saveLayer(CardShadowReach.layerRect(
                                            layout.list.x(), y, layout.list.w(), h,
                                            foldLift + rowRise, styleDx), alpha);
                                    float maskOpacity = com.atom.chat.render.CardBackdrop.pushMaskOpacity(expansion * rowAlpha);
                                    try {
                                        canvas.translate(0.0F, foldLift + rowRise);
                                        applyStyleMotion(canvas, axis,
                                                new UiLayout.Rect(rect.x(), y, rect.w(), h),
                                                styleDx, staggerIndex, now);
                                        drawRow(canvas, row, rect.x(), y, rect.w(),
                                                i == hoverRowIndex ? rowHover : 0.0F, bounceScale);
                                    } finally {
                                        com.atom.chat.render.CardBackdrop.restoreMaskOpacity(maskOpacity);
                                        // Composite before the alpha Paint is closed.
                                        canvas.restore();
                                    }
                                }
                            } finally {
                                canvas.restore();
                            }
                        } else {
                            canvas.save();
                            canvas.translate(0.0F, rowRise);
                            // Settled alpha implies a settled style channel
                            // (0 drift / scale 1), so the fast path stays a
                            // plain draw.
                            if (rowAlpha >= 0.995F) {
                                drawRow(canvas, row, rect.x(), y, rect.w(),
                                        i == hoverRowIndex ? rowHover : 0.0F, bounceScale);
                            } else {
                                // Union of the slot and the travel, plus the
                                // shadow's reach: saveLayer clips at its rect.
                                try (Paint layer = new Paint().setAlphaf(rowAlpha)) {
                                    canvas.saveLayer(CardShadowReach.layerRect(
                                            rect.x(), y, rect.w(), h, rowRise, styleDx), layer);
                                    applyStyleMotion(canvas, axis,
                                            new UiLayout.Rect(rect.x(), y, rect.w(), h),
                                            styleDx, staggerIndex, now);
                                    float maskOpacity = com.atom.chat.render.CardBackdrop.pushMaskOpacity(rowAlpha);
                                    try {
                                        drawRow(canvas, row, rect.x(), y, rect.w(),
                                                i == hoverRowIndex ? rowHover : 0.0F, bounceScale);
                                    } finally {
                                        com.atom.chat.render.CardBackdrop.restoreMaskOpacity(maskOpacity);
                                        canvas.restore();
                                    }
                                }
                            }
                            canvas.restore();
                        }
                        if (row.kind() == RowKind.PUBLIC) {
                            emptyTop = y + h + ROW_GAP;
                        }
                        staggerIndex++;
                    }
                }
                y += rowAdvance(rows, i);
            }
        }
        hoveredIndex = hovered;
        rowHover = UiMotion.approach(rowHover, hovered >= 0 ? 1.0F : 0.0F, dt, UiMotion.HOVER_MS);
        if (hovered >= 0) {
            hoverRowIndex = hovered;
        } else if (rowHover <= 0.0F) {
            hoverRowIndex = -1;
        }
        if (showEmptyPlayerNotice(rows)) {
            float available = layout.list.bottom() - emptyTop;
            if (available > 0.0F) {
                UiLayout.Rect area = new UiLayout.Rect(layout.list.x(), emptyTop,
                        layout.list.w(), Math.min(s(120), available));
                SettingsSectionPage.drawEmptyState(canvas, area, "atomchat.conversation.no_players");
            }
        }
    }



    /** The style channel's drift for one stagger slot; 0 under ZOOM or once settled. */
    private float styleDriftDx(UiStagger.Axis axis, int staggerIndex, long now) {
        return UiStagger.itemStyleSlidePx(entrance, staggerIndex, now, axis);
    }

    /** Applies the item's style transform: ZOOM scales around {@code rect}, SLIDE drifts. */
    private void applyStyleMotion(Canvas canvas, UiStagger.Axis axis, UiLayout.Rect rect,
                                  float styleDx, int staggerIndex, long now) {
        if (axis == UiStagger.Axis.VERTICAL) {
            PanelOpenMotion.applyLayerScale(canvas, rect,
                    UiStagger.itemStyleZoomScale(entrance, staggerIndex, now, axis));
        } else if (styleDx != 0.0F) {
            canvas.translate(styleDx, 0.0F);
        }
    }

    private void drawDivider(Canvas canvas, Row row, UiLayout.Rect bounds) {
        var group = (ConversationUi.Group) row.contribution();
        var fold = folds.get(row.id());
        FoldableSectionHeader.draw(canvas, bounds, tr(group.titleKey()), group.icon(), true,
                fold == null ? 1.0F : fold.progress);
    }

    private static float cardX(UiLayout layout) {
        return UiLayout.cardColumnX(layout.panelX);
    }

    /** Width of a card; see {@link #cardX}. */
    private static float cardW(UiLayout layout) {
        return UiLayout.cardColumnW(layout.panelW);
    }

    /**
     * Top edge of the row band once the page scroll is applied. Both the draw
     * loop and {@link #hit} start their running offset here rather than each
     * subtracting the scroll themselves, so the rows they see can never drift
     * apart by an offset.
     */
    private static float contentTop(UiLayout layout, float scrollY) {
        return layout.list.y() + UiTokens.ROOT_CONTENT_GAP - scrollY;
    }

    /**
     * Card rect for the row at {@code index}, whose band starts at {@code y} on
     * the scrolled axis (see {@link #contentTop}).
     * The draw loop and {@link #hit} both take their geometry from this one
     * object rather than each building it, so a card can never be drawn
     * somewhere it cannot be clicked, and the horizontal inset is defined once.
     * Inset horizontally only, on purpose: the band is already ROW_GAP clear of
     * its neighbours, and ROW_H is what the card's own content is centred
     * against, so insetting the height would move the text rather than protect
     * it.
     */
    private RowHit rowRect(int index, UiLayout layout, float y) {
        List<Row> rows = rows();
        Row row = rows.get(index);
        float height = rowHeight(row);
        UiLayout.Rect bounds = row.kind() == RowKind.DIVIDER
                ? FoldableSectionHeader.bounds(layout.list, y, height)
                : new UiLayout.Rect(cardX(layout), y, cardW(layout), height);
        return new RowHit(row, index, bounds.x(), bounds.y(), bounds.w(), bounds.h());
    }

    /**
     * Hit-tests cards and the fold heading through the same geometry as drawing.
     * The band keeps a running offset instead of asking rowRect for every index,
     * because hit() runs on every mouse move and a per-index prefix sum would
     * make that quadratic in the row count.
     */
    public RowHit hit(float vmx, float vmy, UiLayout layout, float scrollY) {
        if (!layout.list.contains(vmx, vmy)) {
            return null;
        }
        List<Row> rows = rows();
        float y = contentTop(layout, scrollY);
        for (int i = 0; i < rows.size(); i++) {
            Row row = rows.get(i);
            RowHit hit = rowRect(i, layout, y);
            if (rowInteractive(row) && hit.contains(vmx, vmy)) {
                return hit;
            }
            y += rowAdvance(rows, i);
        }
        return null;
    }

    public void pulseRow(int index) {
        pressedRow = index;
        pressedRowAtMs = System.currentTimeMillis();
    }

    /**
     * Draws one row with the hover highlight and the spring scale sampled for this frame.
     *
     * <p>Hover scales this row: the width-budget bounce only ever lifts the
     * row's edge by {@code PressScale.BUDGET_PX}, which the list's
     * {@link UiTokens#LIST_GAP} spacing has room for, so the row can breathe
     * where a motionless press-only row would sit dead under the pointer.</p>
     */
    private void drawRow(Canvas canvas, Row row, float x, float y, float w, float hoverAlpha, float bounceScale) {
        // Pivot on the row's own centre so a scaling row never shifts its
        // neighbours, and pair save/restore through finally so a throw out of
        // the draw layer cannot leak the matrix into the rest of the frame.
        canvas.save();
        try {
            if (bounceScale != 1.0F) {
                float cx = x + w / 2.0F;
                float cy = y + ROW_H / 2.0F;
                canvas.translate(cx, cy);
                canvas.scale(bounceScale, bounceScale);
                canvas.translate(-cx, -cy);
            }
            if (row.blocked()) {
                drawBlockedRow(canvas, row, x, y, w, hoverAlpha);
            } else {
                drawNormalRow(canvas, row, x, y, w, hoverAlpha);
            }
        } finally {
            canvas.restore();
        }
    }

    private void drawNormalRow(Canvas canvas, Row row, float x, float y, float w, float hoverAlpha) {
        // Settings-page card stack: soft shadow, fill, polarity hairline, hover wash.
        AtomChatAppearance.drawCard(canvas, x, y, w, ROW_H, UiTokens.settingsRowRadius(AtomChatAppearance.theme()), hoverAlpha);
        drawRowContent(canvas, row, x, y, w);
    }

    private void drawBlockedRow(Canvas canvas, Row row, float x, float y, float w, float hoverAlpha) {
        // The filter and its paint are class constants (see BLOCKED_LAYER), so
        // this path allocates no native handle at all. saveLayer still pushes a
        // stack entry of its own, so the pairing below is unchanged: two
        // pushes, two pops, with the outer save balanced in a finally so a
        // throw out of the layer cannot leak the matrix.
        canvas.save();
        try {
            canvas.saveLayer(CardShadowReach.layerRect(x, y, w, ROW_H, 0, 0), BLOCKED_LAYER);
            AtomChatAppearance.drawCard(canvas, x, y, w, ROW_H, UiTokens.settingsRowRadius(AtomChatAppearance.theme()), hoverAlpha);
            drawRowContent(canvas, row, x, y, w);
            canvas.restore();
        } finally {
            canvas.restore();
        }
    }

    private void drawRowContent(Canvas canvas, Row row, float x, float y, float w) {
        float iconSize = AVATAR;
        float iconRadius = AVATAR_RADIUS;
        float iconInset = ICON_INSET;
        float iconX = x + iconInset;
        float iconY = y + (ROW_H - iconSize) / 2.0F;

        if (row.kind == RowKind.PUBLIC) {
            com.atom.chat.render.PublicChatAvatarPaint.draw(canvas, iconX, iconY, iconSize,
                    Color.makeARGB(60, 255, 255, 255), textPrimary());
            float radius = iconSize / 2F;
            com.atom.chat.render.AvatarRing.drawAddon(canvas, iconX + radius, iconY + radius, radius,
                    UiTokens.rim(AtomChatAppearance.theme()), com.atom.chat.render.ChatAppearance.current().panelAvatarFrame());
        } else if (row.kind == RowKind.CHANNEL || row.kind == RowKind.ADDON) {
            CornerGeometry.drawRoundedRect(canvas, iconX, iconY, iconSize, iconSize, iconRadius,
                    Color.makeARGB(60, 255, 255, 255));
            Path icon = row.contribution() instanceof ConversationUi.Channel addon && addon.icon() != null
                    ? addon.icon() : AppIcons.ICON_GLOBE_PATH;
            drawIconCentered(canvas, icon,
                    iconX + iconSize / 2.0F, iconY + iconSize / 2.0F, s(26),
                    textPrimary());
        } else if (row.player() != null) {
            drawPlayerAvatar(canvas, row.player(), iconX, iconY, iconSize);
        }

        Font nameFont = FontManager.font(UiTokens.FONT_NAME);
        Font subFont = FontManager.font(UiTokens.FONT_QUOTE);
        Font timeFont = FontManager.font(UiTokens.FONT_QUOTE);
        float textX = iconX + iconSize + s(12);
        float nameCenterY = y + ROW_H / 2.0F - s(9);
        float previewCenterY = y + ROW_H / 2.0F + s(12);

        String time = row.kind == RowKind.PUBLIC ? formatMessageTime(latestPublic()) : "";
        if (row.kind == RowKind.PLAYER && row.latest() != null) {
            time = formatMessageTime(row.latest());
        }
        float timeW = time.isEmpty() ? 0.0F : SkiaFontRenderer.getStringWidth(timeFont, time);
        float timeX = x + w - s(10) - timeW;

        float badgeW = 0.0F;
        String badgeText = "";
        boolean mentionBadge = false;
        int mentions = row.kind == RowKind.PUBLIC ? ChatStore.mentionUnread() : 0;
        if (mentions > 0) {
            // Amber @-mention badge, distinct from the plain unread counter.
            mentionBadge = true;
            badgeText = "@" + (mentions > 99 ? "99+" : mentions);
            badgeW = Math.max(s(18), SkiaFontRenderer.getStringWidth(timeFont, badgeText) + s(9));
        } else if (row.unread() > 0) {
            badgeText = row.unread() > 99 ? "99+" : String.valueOf(row.unread());
            badgeW = Math.max(s(18), SkiaFontRenderer.getStringWidth(timeFont, badgeText) + s(9));
        }
        // Status dot sits immediately after the player's name. Public has none.
        float dotSpace = row.kind == RowKind.PLAYER ? s(14) : 0.0F;
        float nameMaxW = Math.max(0.0F, timeX - textX - s(8) - dotSpace);
        String name = truncateToWidth(nameFont, row.title(), nameMaxW);
        SkiaFontRenderer.drawText(canvas, nameFont, name, textX,
                SkiaFontRenderer.centerBaselineY(nameFont, nameCenterY),
                textPrimary());
        if (row.kind == RowKind.PLAYER) {
            float drawnNameW = SkiaFontRenderer.getStringWidth(nameFont, name);
            float dotR = s(3);
            float dotX = textX + drawnNameW + s(6);
            float dotY = nameCenterY;
            int dotColor = row.online()
                    ? Color.makeARGB(255, 82, 196, 110)
                    : Color.makeARGB(255, 224, 82, 82);
            CornerGeometry.drawRoundedRect(canvas, dotX - dotR, dotY - dotR, dotR * 2, dotR * 2, dotR, dotColor);
        }
        if (!time.isEmpty()) {
            SkiaFontRenderer.drawText(canvas, timeFont, time, timeX,
                    SkiaFontRenderer.centerBaselineY(timeFont, nameCenterY),
                    textSecondary(255));
        }

        float maxPreviewW = Math.max(0.0F, x + w - textX - s(8) - (badgeW > 0 ? badgeW + s(8) : 0.0F));
        String preview = row.channel() == null ? previewText(row)
                : row.channel().entry().key().backend() + " · " + tr("atomchat.channels.read_only");
        if (row.contribution() instanceof ConversationUi.Channel addon && addon.summaryKey() != null) {
            preview = tr(addon.summaryKey());
        }
        if (preview == null || preview.isBlank()) {
            preview = tr("atomchat.conversation.start");
        }
        preview = truncateToWidth(subFont, preview, maxPreviewW);
        SkiaFontRenderer.drawText(canvas, subFont, preview, textX,
                SkiaFontRenderer.centerBaselineY(subFont, previewCenterY),
                textSecondary(220));

        if (badgeW > 0) {
            Font badgeFont = FontManager.font(UiTokens.FONT_QUOTE);
            float bh = s(18);
            float bx = x + w - s(10) - badgeW;
            float by = y + ROW_H / 2.0F + s(12) - bh / 2.0F;
            int badgeColor = mentionBadge ? Color.makeARGB(255, 245, 158, 11) : Color.makeARGB(255, 244, 67, 54);
            CornerGeometry.drawRoundedRect(canvas, bx, by, badgeW, bh,
                    UiTokens.radius(bh / (2.0F * UiTokens.SCALE), AtomChatAppearance.theme()), badgeColor);
            SkiaFontRenderer.drawTextCentered(canvas, badgeFont, badgeText,
                    bx + badgeW / 2.0F, by + bh / 2.0F, Color.makeARGB(255, 255, 255, 255));
        }
    }

    private static void drawPlayerAvatar(Canvas canvas, PlayerRef player, float x, float y, float size) {
        if (PlayerAvatar.drawE33Chat(canvas, player.uuid(), player.realName(), x, y, size)) {
            return;
        }
        Image face = PlayerAvatar.face(player.uuid(), player.realName());
        if (face != null) {
            SkiaImages.drawRoundedImage(canvas, face, x, y, size, size, size / 2.0F, SamplingMode.LINEAR);
        } else {
            CornerGeometry.drawRoundedRect(canvas, x, y, size, size, size / 2.0F, Color.makeARGB(255, 120, 130, 145));
        }
        // Hairline rim concentric with the bitmap (face or placeholder):
        // AvatarRing centres the stroke ON the bitmap's edge, so half of it
        // covers the avatar and half sits past it, and the separator's outer
        // edge lands exactly on the stroke's outer edge — no panel colour can
        // show through between bitmap and rim. Not pixel-nudged on purpose:
        // that moves the whole ring and opens a one-side seam. Polarity-adaptive
        // UiTokens.rim separates the circle from the row card behind. Same ring
        // language as the swatches.
        com.atom.chat.render.AvatarRing.draw(canvas, x + size / 2.0F, y + size / 2.0F,
                size / 2.0F, UiTokens.rim(AtomChatAppearance.theme()));
    }

    private static String previewText(Row row) {
        if (row.kind == RowKind.PUBLIC) {
            ChatMessage latest = latestPublic();
            if (latest == null) {
                return tr("atomchat.conversation.empty");
            }
            return previewForPublic(latest);
        }
        ChatMessage latest = row.latest();
        if (latest == null) {
            return tr("atomchat.conversation.start");
        }
        if (latest.isOwn()) {
            return tr("atomchat.conversation.me") + ": " + friendlyContent(latest);
        }
        return friendlyContent(latest);
    }

    private static ChatMessage latestPublic() {
        List<ChatMessage> messages = ChatStore.get().snapshot();
        return messages.isEmpty() ? null : messages.get(messages.size() - 1);
    }

    private static String previewForPublic(ChatMessage msg) {
        if (msg.isSystem()) {
            String content = friendlyContent(msg);
            return content.isEmpty() ? tr("atomchat.conversation.empty") : content;
        }
        String name = msg.getSenderName();
        if (name == null || name.isBlank()) {
            name = tr("atomchat.sender.player");
        }
        String content = friendlyContent(msg);
        return name + ": " + (content.isEmpty() ? tr("atomchat.conversation.empty") : content);
    }

    private static String friendlyContent(ChatMessage msg) {
        String raw = msg.getRawText();
        if (hasImageCode(raw)) {
            return tr("atomchat.hud.image");
        }
        String text = msg.getContentText();
        return text == null ? "" : text.trim();
    }

    private static boolean hasImageCode(String text) {
        return text != null
                && (text.contains("[[CICode,url=") || text.contains("[CICode,url="));
    }

    /** HH:mm for today's rows; {@code ofPattern} is a formatter-tree build, not a lookup. */
    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("HH:mm");

    private static String formatMessageTime(ChatMessage msg) {
        if (msg == null) {
            return "";
        }
        ZonedDateTime dt = Instant.ofEpochMilli(msg.getTimestamp()).atZone(ZoneId.systemDefault());
        LocalDate date = dt.toLocalDate();
        LocalDate today = LocalDate.now();
        if (date.equals(today)) {
            return CLOCK.format(dt);
        }
        if (date.equals(today.minusDays(1))) {
            return tr("atomchat.time.yesterday");
        }
        if (date.equals(today.minusDays(2))) {
            return tr("atomchat.time.beforeYesterday");
        }
        return tr("atomchat.time.date", dt.getMonthValue(), dt.getDayOfMonth());
    }

    private static String truncateToWidth(Font font, String text, float maxW) {
        // Binary search in SkiaFontRenderer: the old per-char walk re-shaped a
        // fresh "t + …" string per character trimmed for every list row, every
        // frame, and its unique keys flushed WIDTH_CACHE on the way through.
        // Edge answers match the old walk exactly (empty text and a
        // zero/negative budget both come back untouched).
        return SkiaFontRenderer.truncate(font, text, maxW);
    }

    private static void drawIconCentered(Canvas canvas, Path icon, float cx, float cy,
                                         float size, int color) {
        Rect b = icon.getBounds();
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
