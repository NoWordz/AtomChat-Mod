package com.atom.chat.api.ui;

import com.atom.chat.nav.AppPage;
import com.atom.chat.nav.NavPage;
import com.atom.chat.ui.TablerIcons;
import com.atom.lib.design.atomchat.AppIcons;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Path;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Preview API for AtomChat navigation and pages owned by client add-ons. */
public final class NavigationUi {
    public static final String CHAT = "atomchat:chat_list";
    public static final String PROFILE = "atomchat:profile";
    public static final String SETTINGS = "atomchat:settings";

    private static final UiContributions<Tab> TABS = new UiContributions<>();
    private static final Map<String, Page> PAGES = new ConcurrentHashMap<>();
    private static final Map<String, Long> PAGE_REVISIONS = new ConcurrentHashMap<>();
    private static final List<Shortcut> SHORTCUTS = new CopyOnWriteArrayList<>();
    private static final Map<String, Boolean> SHORTCUT_DOWN = new ConcurrentHashMap<>();

    /** A client-side add-on shortcut. Register during client initialization; the key is a GLFW key code. */
    public record Shortcut(String id, String pageId, int keyCode, BooleanSupplier available) {
        public Shortcut { Objects.requireNonNull(id); Objects.requireNonNull(pageId); Objects.requireNonNull(available); }
        public Shortcut(String id, String pageId, int keyCode) { this(id, pageId, keyCode, () -> true); }
    }

    public static void registerShortcut(Shortcut shortcut) {
        new UiContributions.Entry<>(shortcut.id(), shortcut);
        if (SHORTCUTS.stream().anyMatch(item -> item.id().equals(shortcut.id())))
            throw new IllegalArgumentException("Duplicate shortcut ID: " + shortcut.id());
        SHORTCUTS.add(shortcut);
        SHORTCUT_DOWN.put(shortcut.id(), false);
    }

    /** Track held keys even in text fields, but dispatch only during gameplay. */
    public static String pollShortcut(java.util.function.IntPredicate keyDown, boolean gameplay) {
        String pageId = null;
        for (Shortcut shortcut : SHORTCUTS) {
            boolean down = keyDown.test(shortcut.keyCode());
            boolean held = Boolean.TRUE.equals(SHORTCUT_DOWN.put(shortcut.id(), down));
            if (!gameplay || held || !down || pageId != null) continue;
            try {
                if (shortcut.available().getAsBoolean() && page(shortcut.pageId()) != null)
                    pageId = shortcut.pageId();
            } catch (RuntimeException | LinkageError failure) {
                System.getLogger(NavigationUi.class.getName()).log(System.Logger.Level.WARNING,
                        "Could not dispatch shortcut " + shortcut.id(), failure);
            }
        }
        return pageId;
    }

    /** Retire existing views when the add-on replaces or ends a page's session. */
    public static void invalidatePage(String id) {
        if (id != null && PAGES.containsKey(id)) {
            PAGE_REVISIONS.merge(id, 1L, Long::sum);
            UiContributions.changed();
        }
    }

    public static long pageRevision(String id) {
        return id == null ? 0L : PAGE_REVISIONS.getOrDefault(id, 0L);
    }

    // Page registration and shortcut polling run before native graphics are ready.
    private static final class DefaultTabs {
        static final List<UiContributions.Entry<Tab>> ENTRIES = List.of(
                new UiContributions.Entry<>(CHAT, new Tab(CHAT, AppIcons.ICON_TAB_CHAT_PATH)),
                new UiContributions.Entry<>(PROFILE, new Tab(PROFILE, AppIcons.ICON_TAB_PROFILE_PATH)),
                new UiContributions.Entry<>(SETTINGS, new Tab(SETTINGS, TablerIcons.SETTINGS)));
    }

    public record Tab(String pageId, Path icon) {
        public Tab {
            Objects.requireNonNull(pageId);
            Objects.requireNonNull(icon);
        }
    }

    public record Page(String titleKey, Supplier<? extends View> factory, BooleanSupplier available) {
        public Page {
            Objects.requireNonNull(titleKey);
            Objects.requireNonNull(factory);
            Objects.requireNonNull(available);
        }

        public Page(String titleKey, Supplier<? extends View> factory) {
            this(titleKey, factory, () -> true);
        }
    }

    /** Bounds and pointer are in the same virtual units used by AtomChat. */
    public record Viewport(float x, float y, float width, float height,
                           float mouseX, float mouseY, float scrollY) {}

    public interface Context {
        String translate(String key);
        int foregroundColor();
        void drawLabel(Canvas canvas, String text, float x, float baselineY);
        void open(String pageId);
        void back();
    }

    public interface View extends AutoCloseable {
        default float contentHeight(Viewport viewport, Context context) { return viewport.height(); }

        void render(Canvas canvas, Viewport viewport, Context context);

        default boolean clicked(Viewport viewport, Context context, int button) { return false; }

        @Override default void close() {}
    }

    private NavigationUi() {}

    public static UiContributions<Tab> tabs() {
        return TABS;
    }

    public static void registerPage(String id, Page page) {
        new UiContributions.Entry<>(id, page);
        if (builtIn(id) != null || PAGES.putIfAbsent(id, page) != null) {
            throw new IllegalArgumentException("Duplicate page ID: " + id);
        }
    }

    public static Page page(String id) {
        Page page = id == null ? null : PAGES.get(id);
        if (page == null) return null;
        try {
            return page.available().getAsBoolean() ? page : null;
        } catch (RuntimeException | LinkageError failure) {
            System.getLogger(NavigationUi.class.getName())
                    .log(System.Logger.Level.WARNING, "Could not determine page availability for " + id, failure);
            return null;
        }
    }

    public static List<UiContributions.Entry<Tab>> resolvedTabs() {
        if (!TABS.hasEdits() || com.atom.chat.onboarding.TutorialSandbox.active()) return DefaultTabs.ENTRIES;
        return TABS.resolve(DefaultTabs.ENTRIES).stream().filter(entry -> root(entry.value().pageId()) != null).toList();
    }

    public static NavPage root(String id) {
        AppPage builtIn = builtIn(id);
        if (builtIn != null) return NavPage.of(builtIn);
        return page(id) == null ? null : NavPage.addonRoot(id);
    }

    public static String route(NavPage page) {
        return page.page().isAddon() ? page.param() : "atomchat:" + page.page().id();
    }

    private static AppPage builtIn(String id) {
        if (id == null) return null;
        return switch (id) {
            case CHAT -> AppPage.CHAT_LIST;
            case PROFILE -> AppPage.PROFILE;
            case SETTINGS -> AppPage.SETTINGS;
            default -> null;
        };
    }
}
