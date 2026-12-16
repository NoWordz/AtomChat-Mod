package com.atom.chat.ui;

import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.api.ui.ChatHeader;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.api.ui.ComposerUi;
import java.util.List;
import com.atom.chat.api.ui.TextUi;


import com.atom.lib.design.atomchat.UiTokens;
import com.atom.chat.nav.AppPage;
import com.atom.chat.nav.NavPage;
import com.atom.chat.settings.SettingsSection;
import io.github.humbleui.skija.Canvas;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * The header's own chrome (D20): the back button's rect and hover, the fixed
 * header a pushed page draws, and every title the shell bar can carry.
 *
 * <p><b>The back button's size is not this class's to choose.</b> Its side is
 * {@link UiTokens#ACTION_BUTTON_SIZE}, the same token the composer keys use, so
 * the header affordance and those keys cannot drift apart; the rect is pinned to
 * the header card's left edge ({@link UiTokens#EDGE_CONTROL_INSET}) and centred
 * vertically. A second hand-rolled size here is exactly the bug this comment
 * exists to prevent.</p>
 *
 * <p>The screen supplies one device-aligned header for all navigation pages.
 * Titles and changing controls fade through that fixed frame. The clock and
 * controls shared by both pages keep their presentation during the fade.</p>
 *
 * <p><b>Titles say what the page is.</b> A private page names the partner by
 * <em>real</em> profile name (never a decorated label — that would leak display
 * formatting into navigation), a settings sub-page names its section, and the
 * root pages name their tabs. Missing pieces fall back exactly as they did: a
 * private page with no partner, a settings page with no section yet.</p>
 *
 * <p>Ports on {@link Host}: the language lookup, the current private partner (the
 * shell owns that state), the two header rects (the settled chat layout's and the
 * detail layout's), this frame's dt and the header's text colour. The ports exist
 * so this class — and its test — name no Minecraft API; the header itself is
 * drawn by {@link ShellHeader}, which already lives here.</p>
 *
 * <p>One copy, in the shared layer: every type it touches ({@link ShellHeader},
 * {@link NavPage}, {@link AppPage}, {@link SettingsSection}, {@link UiLayout},
 * {@link UiTokens}, {@link UiMotion}) already lives at this same name on every
 * target. A twin pair would be byte-identical, which {@code verify_targets}
 * rejects.</p>
 */
public final class HeaderChrome {
    /** What the screen hands over: labels, the partner, the rects and the colours. */
    public interface Host {
        /** D7: the language lookup for a title key. */
        String label(String key);

        /**
         * The current private partner's real profile name, or null when the
         * private page has no partner (the tab falls back to its own label).
         */
        String activePrivateName();

        /** The settled chat layout's header rect — where the back button lives. */
        UiLayout.Rect headerRect();

        /** The detail layout's header rect — where a pushed page's header lives. */
        UiLayout.Rect pushedHeaderRect();

        /** This frame's dt, the clock the hover spring runs on. */
        float frameDt();

        /** The header's text colour (the theme's, D9). */
        int textPrimary();

        default java.time.LocalTime time() { return ShellHeader.currentTime(); }
    }

    private record Title(String text, Boolean online, boolean wrap) {}

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private final Host host;
    private final HeaderFade<String, Title> titleFade = new HeaderFade<>();
    private final HeaderFade<Boolean, UiLayout.Rect> backFade = new HeaderFade<>();
    private final HeaderFade<NavPage, ShellHeader.HeaderAction> actionFade = new HeaderFade<>();
    private long clockMinute = Long.MIN_VALUE;
    private String clockText;

    /** Back-button hover wash, stepped by the shell's frame and by a pushed header. */
    private float backButtonHover;

    public HeaderChrome(Host host) {
        this.host = host;
    }

    /**
     * Shared hit rect for the world-chat header's SVG back button. It is fixed
     * to the left edge of the header card and vertically centered. The side comes
     * from ACTION_BUTTON_SIZE, the same token the composer keys use, so the
     * header button and those keys stay one size instead of drifting apart.
     */
    private static final ChatHeader.Button BACK = new ChatHeader.Button((c,w,h,m,p)->{}, ()->{});
    private static final ChatHeader.Button FILTER = new ChatHeader.Button((c,w,h,m,p)->{}, ()->{});
    private static final List<UiContributions.Entry<ChatHeader.Button>> DEFAULTS = List.of(
            new UiContributions.Entry<>(ChatHeader.BACK, BACK), new UiContributions.Entry<>(ChatHeader.FILTER, FILTER));
    public record Slot(String id, ChatHeader.Button button, UiLayout.Rect rect) {}
    private List<Slot> slots;
    private Slot pressed;
    private static final class Motion {
        final PressScale scale = PressScale.bounce();
        float hover;
    }
    private final java.util.Map<String, Motion> motions = new java.util.HashMap<>();
    public void press(Slot slot) { pressed = slot; }
    public Slot customAt(float x, float y) {
        if (slots != null) for (Slot slot : slots)
            if (slot.button != BACK && slot.button != FILTER && slot.rect.contains(x,y)) return slot;
        return null;
    }
    void arrange(UiLayout.Rect header, AppPage page) {
        slots = null;
        if (!ChatHeader.buttons().hasEdits() || com.atom.chat.onboarding.TutorialSandbox.active()
                || (page != AppPage.WORLD_CHAT && page != AppPage.PRIVATE_CHAT)) return;
        var row = new java.util.ArrayList<Slot>();
        float size = UiTokens.ACTION_BUTTON_SIZE, gap = UiTokens.EDGE_CONTROL_INSET;
        float x = header.x() + gap;
        for (var entry : ChatHeader.buttons().resolve(DEFAULTS)) {
            if (page != AppPage.WORLD_CHAT && entry.value() == FILTER) continue;
            if (x + size > header.right() - gap) break;
            row.add(new Slot(entry.id(), entry.value(), new UiLayout.Rect(x,header.y()+(header.h()-size)/2,size,size)));
            x += size + gap;
        }
        motions.keySet().removeIf(id -> row.stream().noneMatch(slot -> slot.id.equals(id)));
        slots = row;
    }
    private UiLayout.Rect rect(ChatHeader.Button button) {
        for (Slot slot : slots) if (slot.button == button) return slot.rect;
        return new UiLayout.Rect(-10000,-10000,0,0);
    }
    public UiLayout.Rect backButton() {
        if (slots != null) return rect(BACK);
        float size = UiTokens.ACTION_BUTTON_SIZE;
        UiLayout.Rect header = host.headerRect();
        float y = header.y() + (header.h() - size) / 2.0F;
        return new UiLayout.Rect(header.x() + UiTokens.EDGE_CONTROL_INSET, y, size, size);
    }

    /** Adjacent action shares the chat filter's size, gap and vertical alignment. */
    public UiLayout.Rect adjacentButton() {
        if (slots != null) return rect(FILTER);
        var back = backButton();
        return new UiLayout.Rect(back.right() + UiTokens.EDGE_CONTROL_INSET, back.y(), back.w(), back.h());
    }

    public boolean isBackButtonHit(float vmx, float vmy) {
        return backButton().contains(vmx, vmy);
    }

    /**
     * The hover spring, one step per frame: the shell calls this on its settled
     * frames, {@link #drawPushedHeader} calls it before it paints. Both keep the
     * original position — this only moved the arithmetic, not the call order.
     */
    public void stepBackButtonHover(float vmx, float vmy) {
        backButtonHover = UiMotion.approach(backButtonHover,
                isBackButtonHit(vmx, vmy) ? 1.0F : 0.0F, host.frameDt(), UiMotion.HOVER_MS);
    }

    /** The stepped hover value, for the header renders the shell keeps. */
    public float backButtonHover() {
        return backButtonHover;
    }

    /** Fixed header (with back affordance) for a pushed settings sub-page. */
    public void drawPushedHeader(Canvas canvas, float vmx, float vmy, NavPage nav) {
        drawPushedHeader(canvas, vmx, vmy, nav, null);
    }

    public void drawPushedHeader(Canvas canvas, float vmx, float vmy, NavPage nav, ShellHeader.HeaderAction action) {
        stepBackButtonHover(vmx, vmy);
        ShellHeader.renderAt(canvas, host.pushedHeaderRect(), shellTitleFor(nav), true,
                backButton(), backButtonHover, host.textPrimary(), null, action, host.time());
    }

    /** The shared fixed header for every navigation destination. */
    public void drawNavigationHeader(Canvas canvas, UiLayout.Rect header, NavPage nav, float mx, float my,
                                     Boolean online, ShellHeader.HeaderAction action, long nowMs) {
        arrange(header, nav.page());
        boolean showBack = !nav.isRoot() && (slots == null || backButton().w() > 0);
        if (slots != null && action != null) {
            var r = adjacentButton();
            action = r.w() == 0 ? null : new ShellHeader.HeaderAction(r, action.hover(), action.icon(), action.color());
        }
        if (showBack) stepBackButtonHover(mx, my);
        long duration = Animations.ms(UiMotion.PAGE_NAV_MS);
        String title = shellTitleFor(nav);
        var titleLayer = titleFade.draw(title == null ? "" : title,
                new Title(title, online, nav.page() == AppPage.SETTINGS_SECTION), nowMs, duration);
        var backLayer = backFade.draw(showBack ? Boolean.TRUE : null, showBack ? backButton() : null, nowMs, duration);
        var actionLayer = actionFade.draw(action == null ? null : nav, action, nowMs, duration);
        Title visible = titleLayer.value();
        ShellHeader.renderNavigation(canvas, header, visible.text(), backLayer.value(), backButtonHover,
                host.textPrimary(), visible.online(), actionLayer.value(), clockAt(nowMs),
                titleLayer.opacity(), backLayer.opacity(), actionLayer.opacity(),
                backFade.acceptsVisible(Boolean.TRUE) && showBack, actionFade.accepts(nav), visible.wrap(),
                slots == null || slots.isEmpty() ? null : slots.get(slots.size()-1).rect);
        if (slots != null) for (var slot : slots) {
            if (slot.button == BACK || slot.button == FILTER) continue;
            var r = slot.rect;
            boolean inside = r.contains(mx,my), down = slot.equals(pressed);
            if (slot.button.feedback() == ComposerUi.Feedback.CUSTOM) {
                ClickRipples.block(r);
                ComposerUi.paint(slot.button.painter(), canvas, r.x(),r.y(),r.w(),r.h(),inside,down);
                continue;
            }
            Motion motion = motions.computeIfAbsent(slot.id, ignored -> new Motion());
            motion.hover = UiMotion.approach(motion.hover, inside ? 1F : 0F, host.frameDt(), UiMotion.HOVER_MS);
            ShellHeader.drawIconButton(canvas, r, motion.hover, down, motion.scale, slot.button.icon(),
                    host.textPrimary(), 1F, true, slot.button.painter(), inside);
        }
    }

    public boolean isVisibleBackButtonHit(float mx, float my) {
        return isBackButtonHit(mx, my) && (!Animations.enabled() || backFade.acceptsVisible(Boolean.TRUE));
    }

    public boolean isActionVisible(NavPage nav) {
        return !Animations.enabled() || actionFade.accepts(nav);
    }

    private String clockAt(long nowMs) {
        long minute = Math.floorDiv(nowMs, 60_000L);
        if (clockMinute != minute) {
            clockMinute = minute;
            clockText = CLOCK.format(Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()));
        }
        return clockText;
    }

    public String shellTitleFor(NavPage nav) {
        String title = builtInTitle(nav);
        if (com.atom.chat.onboarding.TutorialSandbox.active()) return title;
        String route = nav.page() == AppPage.SETTINGS_SECTION && nav.section() != null
                ? com.atom.chat.api.ui.SettingsUi.sectionRoute(nav.section()) : NavigationUi.route(nav);
        return TextUi.resolve(TextUi.Surface.HEADER, route, title, host::label);
    }

    private String builtInTitle(NavPage nav) {
        if (nav.page() == AppPage.PRIVATE_CHAT && nav.target() != null) {
            return nav.target().realName();
        }
        if (nav.page() == AppPage.SETTINGS_SECTION && nav.section() != null) {
            return settingsTitle(nav.section());
        }
        if (nav.page().isAddon()) {
            var page = com.atom.chat.api.ui.NavigationUi.page(nav.param());
            if (page != null) return host.label(page.titleKey());
        }
        return shellTitleFor(nav.page());
    }

    public String settingsTitle(SettingsSection section) {
        return switch (section) {
            case APPEARANCE -> host.label("atomchat.settings.appearance");
            case CHAT -> host.label("atomchat.settings.chat");
            case PRIVACY -> host.label("atomchat.settings.privacy");
            case ABOUT -> host.label("atomchat.settings.about");
        };
    }

    public String shellTitleFor(AppPage page) {
        return switch (page) {
            case CHAT_LIST -> host.label("atomchat.tab.chat");
            case PROFILE -> host.label("atomchat.page.profile.title");
            case SETTINGS -> host.label("atomchat.tab.settings");
            case WORLD_CHAT -> host.label("atomchat.channel.world");
            case PRIVATE_CHAT -> host.activePrivateName() != null
                    ? host.activePrivateName() : host.label("atomchat.channel.private");
            case SETTINGS_SECTION -> host.label("atomchat.tab.settings");
            case SERVER_CONFIG -> host.label("atomchat.config.title");
            case PROFILE_DETAIL -> host.label("atomchat.page.profile.title");
            case ADDON_ROOT, ADDON_DETAIL -> "";
        };
    }
}
