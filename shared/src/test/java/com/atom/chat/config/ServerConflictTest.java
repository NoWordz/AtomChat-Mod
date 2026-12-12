package com.atom.chat.config;

import com.atom.chat.platform.Platform;
import com.atom.chat.ui.ConfirmationDialog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServerConflictTest {
    private Field provider, config;
    private Object previousProvider, previousConfig;

    @BeforeEach void installClient(@TempDir Path root) throws ReflectiveOperationException {
        provider = Platform.class.getDeclaredField("provider");
        config = AtomChatConfig.class.getDeclaredField("instance");
        provider.setAccessible(true);
        config.setAccessible(true);
        previousProvider = provider.get(null);
        previousConfig = config.get(null);
        Platform.install(new Platform.Provider() {
            public Path gameDir() { return root; }
            public Path configDir() { return root.resolve("config"); }
            public boolean isModLoaded(String id) { return false; }
        });
        // Confirmation key presses read the client sound settings even in a headless test.
        config.set(null, new AtomChatConfig());
    }

    @AfterEach void restoreClient() throws IllegalAccessException {
        config.set(null, previousConfig);
        provider.set(null, previousProvider);
    }

    private static final class Editor implements ServerConfigPage.Host {
        int sentVersion, refreshes;
        String fingerprint;
        ServerConfigValues values;
        List<AdminAsset> assets;
        boolean management = true;

        public String label(String key) { return key; }
        public void save(int version, ServerConfigValues values) { sentVersion = version; this.values = values; }
        public void saveDraft(int version, ServerConfigValues values, List<AdminAsset> files, String fingerprint) {
            save(version, values);
            this.fingerprint = fingerprint;
            assets = files;
        }
        public boolean administration() { return management; }
        public void refresh() { refreshes++; }
        public void rescan() {}
        public void back() {}
        public String clipboard() { return ""; }
        public void clipboard(String text) {}
    }

    private static ServerConfigValues values(String name) {
        var config = new AtomChatServerConfig();
        config.packName = name;
        return ServerConfigValues.of(config);
    }

    private static void finishEntrance(ConfirmationDialog dialog) throws Exception {
        var progress = ConfirmationDialog.class.getDeclaredField("progress");
        progress.setAccessible(true);
        progress.setFloat(dialog, 1f);
    }

    @Test void escapeKeepsDraftOverwriteUsesCurrentRevisionAndReloadDiscardsOnlyOnChoice() throws Exception {
        var host = new Editor();
        var page = new ServerConfigPage(host, 2, values("old"));
        var dialog = new ConfirmationDialog();
        page.bindConfirmation(dialog);
        try {
            var original = AdminAsset.imported("wave.png", new byte[]{1}).metadata();
            var deleted = AdminAsset.imported("remove.png", new byte[]{2}).metadata();
            var imported = AdminAsset.imported("local.png", new byte[]{3});
            var updated = AdminAsset.imported("wave.png", new byte[]{4}).metadata();
            var remote = AdminAsset.imported("remote.png", new byte[]{5}).metadata();
            page.resources("old", List.of(original, deleted));
            page.draft().assets(List.of(original, imported));
            page.draft().text("packName", "draft");
            assertTrue(page.draft().beginSave(1));
            page.result(false, "conflict");
            var latest = new AdminProtocol.Snapshot(3, values("external"), "latest", List.of(updated, deleted, remote));
            page.conflict(latest);
            assertTrue(dialog.hasPendingAction());
            dialog.key(256);
            assertFalse(dialog.hasPendingAction());
            assertEquals(0, host.sentVersion);
            assertEquals("draft", page.draft().values().packName());
            assertEquals(2, page.draft().version());
            page.conflict(latest);
            finishEntrance(dialog);
            dialog.key(258);
            dialog.key(257);
            assertEquals(3, host.sentVersion);
            assertEquals("latest", host.fingerprint);
            assertEquals("draft", host.values.packName());
            assertEquals(List.of(updated, remote, imported), host.assets);
            assertTrue(page.draft().saving());
            page.result(false, "conflict");
            assertEquals("draft", page.draft().values().packName());
            page.conflict(latest);
            finishEntrance(dialog);
            dialog.key(257);
            assertFalse(page.draft().dirty());
            assertEquals(latest.values(), page.draft().values());
            assertEquals(latest.assets(), page.draft().assets());
            assertEquals(3, page.draft().version());
        } finally { page.dispose(); }
    }

    @Test void legacyRefreshCannotReplaceAnUnconfirmedDraft() throws Exception {
        var host = new Editor();
        host.management = false;
        var page = new ServerConfigPage(host, 1, values("old"));
        var dialog = new ConfirmationDialog();
        page.bindConfirmation(dialog);
        try {
            page.draft().text("packName", "draft");
            assertFalse(page.acceptSnapshot(2, values("other")));
            assertTrue(page.draft().beginSave(1));
            page.result(false, "conflict");
            assertEquals(1, host.refreshes);
            assertTrue(page.acceptSnapshot(2, values("other")));
            assertEquals("draft", page.draft().text("packName"));
            finishEntrance(dialog);
            dialog.key(258);
            dialog.key(257);
            assertEquals(2, host.sentVersion);
            assertEquals("draft", host.values.packName());
        } finally { page.dispose(); }
    }
}
