package com.atom.chat.util;

import com.atom.chat.settings.SettingsCatalog;
import com.sun.jna.Native;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static com.atom.chat.util.DesktopPicker.*;
import static org.junit.jupiter.api.Assertions.*;

class DesktopPickerTest {
    @TempDir Path root;

    @Test void swayFocusRequiresTheFullscreenOwnerAndOneVisiblePortalWindow() {
        var tree = com.google.gson.JsonParser.parseString("""
                {"type":"workspace","nodes":[
                    {"type":"con","pid":12,"id":3,"fullscreen_mode":1,"focused":true}],
                 "floating_nodes":[{"type":"floating_con","id":4,"pid":14,"visible":true,
                    "name":"Choose","app_id":"xdg-desktop-portal-gtk","shell":"xdg_shell"}]}
                """).getAsJsonObject();
        assertEquals(new SwayPickerFocus.Snapshot(3, 4, 14), SwayPickerFocus.inspect(tree, "Choose", 12));
        assertEquals(0, SwayPickerFocus.inspect(tree, "Other", 12).picker());
        assertEquals(0, SwayPickerFocus.inspect(tree, "Choose", 15).parent());
        var dialogs = tree.getAsJsonArray("floating_nodes");
        var picker = dialogs.get(0).getAsJsonObject();
        String own = SwayPickerFocus.requestTitle("Choose", java.util.UUID.randomUUID());
        String other = SwayPickerFocus.requestTitle("Choose", java.util.UUID.randomUUID());
        assertEquals(0, SwayPickerFocus.inspect(tree, own, 12).picker());
        picker.addProperty("name", other);
        assertEquals(0, SwayPickerFocus.inspect(tree, own, 12).picker());
        picker.addProperty("name", own);
        assertEquals(4, SwayPickerFocus.inspect(tree, own, 12).picker());
        picker.addProperty("name", "Choose");
        picker.addProperty("visible", false);
        assertEquals(-1, SwayPickerFocus.inspect(tree, "Choose", 12).picker());
        picker.addProperty("visible", true);
        dialogs.add(picker.deepCopy());
        assertEquals(-1, SwayPickerFocus.inspect(tree, "Choose", 12).picker());
        var owner = tree.getAsJsonArray("nodes").get(0).getAsJsonObject();
        owner.addProperty("fullscreen_mode", 0);
        assertEquals(0, SwayPickerFocus.inspect(tree, "Choose", 12).parent());
        owner.addProperty("fullscreen_mode", 1);
        owner.addProperty("focused", false);
        assertEquals(0, SwayPickerFocus.inspect(tree, "Choose", 12).parent());
    }

    private Request open() {
        return new Request(root.toFile(), "打开", null, "图片", ImageFiles::isImageName);
    }

    @Test
    void cancellationEndsOpenAndSaveEvenAfterNativeFailure() {
        for (var request : List.of(open(), new Request(root.toFile(), "保存", "中文.png", null, null))) {
            var calls = new ArrayList<String>();
            var cancel = new Backend("native", r -> { calls.add(r.title()); return null; });
            var missing = new Backend("missing", r -> { throw new UnsatisfiedLinkError("native"); });
            var forbidden = new Backend("unexpected", r -> fail("cancel reopened picker"));
            assertNull(select(request, "invalid", List.of(cancel, forbidden)));
            assertNull(select(request, "invalid", List.of(missing, cancel, forbidden)));
            assertEquals(List.of(request.title(), request.title()), calls);
            assertTrue(diagnostic().contains("missing UnsatisfiedLinkError"));
        }
    }

    @Test
    void portalOtherEndsOpenAndSaveWithoutRetryAndKeepsPriorDiagnostics() {
        for (var request : List.of(open(), new Request(root.toFile(), "保存", "中文.png", null, null))) {
            var calls = new ArrayList<String>();
            var unavailable = new Backend("SDL", r -> { throw new UnsatisfiedLinkError("unavailable"); });
            var portal = new Backend("XDG portal", r -> {
                calls.add(r.title());
                return new PortalDialog.Response(2).resolve(() -> fail("no selection to decode"));
            });
            var fallback = new Backend("Swing", r -> fail("completed portal request reopened picker"));
            assertNull(select(request, "invalid", List.of(unavailable, portal, fallback)));
            assertEquals(List.of(request.title()), calls);
            assertTrue(diagnostic().contains("SDL UnsatisfiedLinkError"));
            assertTrue(diagnostic().contains("response 2"));
            assertTrue(diagnostic().contains("other"));
        }
    }

    @Test
    void portalCancellationAndSuccessAreDistinctFromOther() throws Exception {
        Path file = Files.createFile(root.resolve("图.png"));
        var cancel = new Backend("portal", r -> new PortalDialog.Response(1).resolve(() -> fail("no URI")));
        var success = new Backend("portal", r -> new PortalDialog.Response(0).resolve(() -> file));
        var fallback = new Backend("Swing", r -> fail("unexpected retry"));
        assertNull(select(open(), "invalid", List.of(cancel, fallback)));
        assertEquals("portal", diagnostic());
        assertEquals(file, select(open(), "invalid", List.of(success, fallback)));
        assertEquals("portal", diagnostic());
    }

    @Test
    void portalStartupAndProtocolFailuresStillUseFallback() throws Exception {
        Path file = Files.createFile(root.resolve("fallback.png"));
        var backup = new Backend("system", r -> file);
        for (Backend failed : List.of(
                new Backend("portal", r -> { throw new IllegalStateException("cannot open portal"); }),
                new Backend("portal", r -> new PortalDialog.Response(3).resolve(() -> fail("invalid code"))),
                new Backend("portal", r -> new PortalDialog.Response(0).resolve(() -> {
                    throw new IllegalStateException("missing URIs");
                })))) {
            assertEquals(file, select(open(), "invalid", List.of(failed, backup)));
            assertTrue(diagnostic().contains("system after [portal IllegalStateException]"));
        }
    }

    @Test
    void invalidSelectionRetriesSameBackendAndKeepsTheOriginalFilter() throws Exception {
        Path valid = Files.createFile(root.resolve("照片.PNG"));
        Path other = Files.createFile(root.resolve("照片.bmp"));
        var titles = new ArrayList<String>();
        var request = new Request(root.toFile(), "open", null, "PNG", n -> n.toLowerCase().endsWith(".png"));
        assertEquals(List.of("png"), request.extensions());
        assertEquals(valid, select(request, "invalid", List.of(new Backend("primary", r -> {
            titles.add(r.title());
            return switch (titles.size()) {
                case 1 -> other;
                case 2 -> root.resolve("missing.png");
                case 3 -> valid;
                default -> fail("unexpected retry");
            };
        }), new Backend("unexpected", r -> fail("invalid selection degraded")))));
        assertEquals(List.of("open", "invalid", "invalid"), titles);
    }

    @Test
    void saveAcceptsNewPathAndSwingRunsOnlyAfterBothErrors() {
        var calls = new ArrayList<String>();
        var request = new Request(root.toFile(), "保存", ImageFileNames.sanitize("另存:图片.png"), null, null);
        Path selected = select(request, "invalid", List.of(
                new Backend("native", r -> { calls.add("primary"); throw new IllegalStateException(); }),
                new Backend("system", r -> { calls.add("secondary"); throw new java.awt.AWTError("test"); }),
                new Backend("Swing", r -> { calls.add("last"); return root.resolve(r.suggestedName()); })));
        assertEquals(List.of("primary", "secondary", "last"), calls);
        assertEquals(root.resolve("另存_图片.png"), selected);
        assertTrue(diagnostic().contains("Swing after"));
    }

    @Test
    void abandonedRenderTaskCannotLaunchALateDialog() {
        var queued = new AtomicReference<Runnable>();
        var launched = new AtomicBoolean();
        var window = new Window(queued::set, () -> 10);
        Thread.currentThread().interrupt();
        try {
            assertThrows(IllegalStateException.class, () -> window.onRender(() -> launched.getAndSet(true)));
            assertTrue(Thread.currentThread().isInterrupted());
            queued.get().run();
            assertFalse(launched.get());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void ownerIsResolvedOnEveryCallAndAbsentHandlesAreRejected() {
        var handle = new java.util.concurrent.atomic.AtomicLong(42);
        var window = new Window(Runnable::run, handle::get);
        assertEquals(42L, window.onRender(window::current));
        handle.set(123);
        assertEquals(123L, window.onRender(window::current));
        handle.set(0);
        assertThrows(IllegalStateException.class, window::current);
        assertEquals("x11:7b", WaylandOwner.x11(123).id());
        assertThrows(IllegalStateException.class, () -> WaylandOwner.x11(0));
        assertThrows(IllegalStateException.class, () -> WaylandOwner.export(0, 0));
        assertThrows(IllegalStateException.class, () -> WindowsFileDialog.choose(0, open()));
        assertThrows(IllegalStateException.class, () -> WindowsFileDialog.common(0, open()));
        assertEquals(Native.POINTER_SIZE == 8 ? 152 : 88, new WindowsFileDialog.OpenFileName().size());
    }

    @Test
    void historicalCreditStillPrecedesNfdeWithoutLoadingFlatLaf() {
        var rows = SettingsCatalog.thirdPartyRows();
        var credit = rows.get(rows.size() - 2);
        assertTrue(credit.titleKey().endsWith(".flatlaf"));
        assertEquals("https://github.com/JFormDesigner/FlatLaf", credit.uri());
        assertTrue(rows.get(rows.size() - 1).titleKey().endsWith(".nfde"));
        assertNull(DesktopPicker.class.getClassLoader().getResource("com/atom/chat/shaded/flatlaf/FlatLightLaf.class"));
    }
}
