package com.atom.chat.ui;

import com.atom.chat.api.ui.NavigationUi;
import com.atom.chat.api.ui.OverlayUi;
import com.atom.chat.api.ui.UiContributions;
import com.atom.chat.nav.NavPage;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Surface;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExtensionPageLifecycleTest {
    private static final UiLayout.Rect VIEW = new UiLayout.Rect(0, 0, 120, 100);

    @Test
    void sessionInvalidationDisposesABuriedViewBeforeAnotherSessionMakesItAvailable() {
        String id = "atomchat_test:page_session";
        var available = new AtomicBoolean(true);
        var creations = new AtomicInteger();
        var disposals = new AtomicInteger();
        NavigationUi.registerPage(id, new NavigationUi.Page("page", () -> {
            creations.incrementAndGet();
            return new NavigationUi.View() {
                public void render(Canvas canvas, NavigationUi.Viewport viewport, NavigationUi.Context context) {}
                public void close() { disposals.incrementAndGet(); }
            };
        }, available::get));

        try (var pages = new ExtensionPages(null)) {
            var nav = NavPage.addonDetail(id);
            assertEquals(100F, pages.measure(nav, VIEW));
            available.set(false);
            NavigationUi.invalidatePage(id);
            available.set(true);
            pages.releaseUnavailable();
            assertEquals(1, disposals.get());
            assertEquals(100F, pages.measure(nav, VIEW));
            assertEquals(2, creations.get());
            available.set(false);
            assertEquals(0F, pages.measure(nav, VIEW));
            assertFalse(pages.clicked(nav, VIEW, 10, 10, 0, 0));
        }
        assertEquals(2, disposals.get());
    }

    @Test
    void pageFactoryCanRecoverWhenTheSessionChanges() {
        String id = "atomchat_test:recover_failed_page";
        var attempts = new AtomicInteger();
        NavigationUi.registerPage(id, new NavigationUi.Page("page", () -> {
            if (attempts.incrementAndGet() == 1) throw new IllegalStateException("waiting for dependency");
            return (canvas, viewport, context) -> {};
        }));
        try (var pages = new ExtensionPages(null)) {
            var nav = NavPage.addonDetail(id);
            assertEquals(0F, pages.measure(nav, VIEW));
            assertEquals(0F, pages.measure(nav, VIEW));
            assertEquals(1, attempts.get());
            NavigationUi.invalidatePage(id);
            assertEquals(100F, pages.measure(nav, VIEW));
            assertEquals(2, attempts.get());
        }
    }

    @Test
    void brokenHudAddonDoesNotDisableTheBuiltInLayer() {
        String addon = "atomchat_test:missing_dependency";
        var surface = OverlayUi.Surface.CHAT;
        var changes = OverlayUi.layers(surface);
        var hostPaints = new AtomicInteger();
        changes.add(addon, (OverlayUi.Drawing) (canvas, bounds) -> { throw new NoClassDefFoundError("optional library"); },
                UiContributions.Position.first());
        try (var pixels = Surface.makeRasterN32Premul(120, 100)) {
            assertTrue(OverlayUi.hostVisible(surface));
            OverlayUi.paint(surface, pixels.getCanvas(), VIEW, hostPaints::incrementAndGet);
            assertEquals(1, hostPaints.get());
        } finally {
            changes.unregister(addon);
        }
    }
}
