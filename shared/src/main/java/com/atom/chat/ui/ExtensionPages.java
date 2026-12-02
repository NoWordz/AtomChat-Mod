package com.atom.chat.ui;

import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.nav.NavPage;
import com.atom.chat.render.ScrollEdgeFade;
import io.github.humbleui.skija.Canvas;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Owns each add-on page instance for the lifespan of one AtomChat screen. */
public final class ExtensionPages implements AutoCloseable {
    private static final System.Logger LOGGER = System.getLogger(ExtensionPages.class.getName());
    private record OpenView(long revision, NavigationUi.View view) {}
    private final Map<NavPage, OpenView> views = new HashMap<>();
    private final Map<NavPage, Long> failed = new HashMap<>();
    private final NavigationUi.Context context;

    public ExtensionPages(NavigationUi.Context context) {
        this.context = context;
    }

    /** Release stale views even when the user has navigated to another page. */
    public void releaseUnavailable() {
        failed.entrySet().removeIf(entry -> entry.getValue() != NavigationUi.pageRevision(entry.getKey().param())
                || NavigationUi.page(entry.getKey().param()) == null);
        var entries = views.entrySet().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            var page = entry.getKey();
            var open = entry.getValue();
            if (open.revision() != NavigationUi.pageRevision(page.param()) || NavigationUi.page(page.param()) == null) {
                entries.remove();
                failed.remove(page);
                closeView(open);
            }
        }
    }

    private NavigationUi.View view(NavPage page) {
        var definition = NavigationUi.page(page.param());
        long revision = NavigationUi.pageRevision(page.param());
        var current = views.get(page);
        if (current != null && (definition == null || current.revision() != revision)) {
            closeView(views.remove(page));
            failed.remove(page);
        }
        if (definition == null || failed.getOrDefault(page, Long.MIN_VALUE) == revision) return null;
        var open = views.computeIfAbsent(page, route -> {
            try {
                return new OpenView(revision, Objects.requireNonNull(definition.factory().get()));
            } catch (RuntimeException | LinkageError exception) {
                fail(route, "Could not create page ", exception, revision);
                return null;
            }
        });
        return open == null ? null : open.view();
    }

    private static NavigationUi.Viewport viewport(UiLayout.Rect rect, float mx, float my, float scroll) {
        return new NavigationUi.Viewport(rect.x(), rect.y(), rect.w(), rect.h(), mx, my, scroll);
    }

    public float measure(NavPage page, UiLayout.Rect rect) {
        var view = view(page);
        if (view == null) return 0;
        try {
            float measured = view.contentHeight(viewport(rect, -1, -1, 0), context);
            return Float.isFinite(measured) ? Math.max(measured, 0F) : 0;
        } catch (RuntimeException | LinkageError exception) {
            fail(page, "Could not measure page ", exception);
            return 0;
        }
    }

    public void draw(Canvas canvas, NavPage page, UiLayout.Rect rect, float mx, float my, float scroll, float maxScroll) {
        var view = view(page);
        if (view == null) return;
        try (var scrollClip = ScrollEdgeFade.clip(canvas, rect.x(), rect.y(), rect.w(), rect.h(), scroll, maxScroll)) {
            view.render(canvas, viewport(rect, mx, my, scroll), context);
        } catch (RuntimeException | LinkageError exception) {
            fail(page, "Could not draw page ", exception);
        }
    }

    public boolean clicked(NavPage page, UiLayout.Rect rect, float mx, float my, float scroll, int button) {
        if (!rect.contains(mx, my)) return false;
        var view = view(page);
        if (view == null) return false;
        try {
            return view.clicked(viewport(rect, mx, my, scroll), context, button);
        } catch (RuntimeException | LinkageError exception) {
            fail(page, "Page click failed: ", exception);
            return false;
        }
    }

    private void fail(NavPage page, String message, Throwable exception) {
        var open = views.get(page);
        long revision = open == null ? NavigationUi.pageRevision(page.param()) : open.revision();
        fail(page, message, exception, revision);
    }

    private void fail(NavPage page, String message, Throwable exception, long revision) {
        Long previous = failed.put(page, revision);
        if (previous == null || previous != revision) {
            LOGGER.log(System.Logger.Level.WARNING, message + page.param(), exception);
        }
    }

    private static void closeView(OpenView open) {
        if (open == null) return;
        try {
            open.view().close();
        } catch (RuntimeException | LinkageError exception) {
            LOGGER.log(System.Logger.Level.WARNING, "Could not close an add-on page", exception);
        }
    }

    @Override public void close() {
        views.values().forEach(ExtensionPages::closeView);
        views.clear();
        failed.clear();
    }
}
