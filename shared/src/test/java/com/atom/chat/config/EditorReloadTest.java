package com.atom.chat.config;

import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.notification.NotificationHudEditor;
import com.atom.chat.notification.NotificationHudLayout;
import com.atom.chat.platform.Platform;
import com.atom.chat.settings.SettingsCatalog;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.ui.PanelEditor;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.humbleui.skija.Surface;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class EditorReloadTest {
    @TempDir Path dir;
    private Path file;
    private Field provider, instance, loadedFrom;
    private Object oldProvider, oldConfig, oldPath;

    @BeforeEach void setUp() throws Exception {
        provider = Platform.class.getDeclaredField("provider");
        instance = AtomChatConfig.class.getDeclaredField("instance");
        loadedFrom = AtomChatConfig.class.getDeclaredField("loadedFrom");
        for (var field : new Field[]{provider, instance, loadedFrom}) field.setAccessible(true);
        oldProvider = provider.get(null);
        oldConfig = instance.get(null);
        oldPath = loadedFrom.get(null);
        instance.set(null, null);
        Platform.install(new Platform.Provider() {
            public Path configDir() { return dir.resolve("config"); }
            public Path gameDir() { return dir; }
            public boolean isModLoaded(String id) { return false; }
        });
        file = dir.resolve("config/atomchat/atomchat-client.json");
        var cfg = AtomChatConfig.get();
        cfg.panelWidthAutomatic = cfg.panelHeightAutomatic = false;
        cfg.panelWidth = 400;
        cfg.panelHeight = 480;
        cfg.panelPositionCustom = true;
        cfg.panelPositionX = .25F;
        cfg.panelPositionY = .5F;
        cfg.chatHudPosition = NotificationHudLayout.Anchor.BOTTOM_LEFT;
        assertTrue(AtomChatConfig.saveChecked(cfg));
        ClientConfigSync.start();
    }

    @AfterEach void tearDown() throws Exception {
        ClientConfigSync.stop();
        provider.set(null, oldProvider);
        instance.set(null, oldConfig);
        loadedFrom.set(null, oldPath);
    }

    private JsonObject disk() throws Exception {
        return JsonParser.parseString(Files.readString(file)).getAsJsonObject();
    }

    private void external(Consumer<JsonObject> edit) throws Exception {
        JsonObject json = disk();
        edit.accept(json);
        Files.writeString(file, json.toString());
        ClientConfigSync.refresh(Runnable::run);
    }

    private PanelEditor resize() {
        float w = UiTokens.s(400), h = UiTokens.s(480);
        float x = (1280 - w) * .25F, y = (800 - h) * .5F;
        var editor = new PanelEditor(AtomChatConfig.get(), k -> k, x, y, w, h, 1280, 800);
        assertEquals(PanelEditor.Result.CONSUMED, editor.click(x + w, 400, 0, 1280, 800));
        assertTrue(editor.drag(x + w + UiTokens.s(40), 400, 1280, 800));
        assertTrue(editor.release(1280, 800));
        return editor;
    }

    private boolean toggleHudIcon() {
        var item = SettingsCatalog.items(SettingsSection.APPEARANCE).stream()
                .filter(i -> i.id().equals("hud_icon")).findFirst().orElseThrow();
        boolean next = !item.value();
        item.set(next);
        assertEquals(next, item.value());
        return next;
    }

    private AtomChatConfig restart() throws Exception {
        ClientConfigSync.stop();
        instance.set(null, null);
        return AtomChatConfig.get();
    }

    @Test void otherImmediateSettingCannotCommitPanelPreviewOnCancelAndRestart() throws Exception {
        var editor = resize();
        boolean enabled = toggleHudIcon();
        var during = disk();
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        assertTrue(editor.requestClose(false));
        editor.cancel();
        var cancelled = disk();
        var reloaded = restart();
        assertAll(
                () -> assertEquals(enabled, during.get("hudIconEnabled").getAsBoolean()),
                () -> assertEquals(400F, during.get("panelWidth").getAsFloat(), "unconfirmed width on disk"),
                () -> assertEquals(.25F, during.get("panelPositionX").getAsFloat(), "unconfirmed anchor on disk"),
                () -> assertEquals(during, cancelled),
                () -> assertEquals(400F, reloaded.panelWidth, "restart must not resurrect the cancelled width"),
                () -> assertEquals(.25F, reloaded.panelPositionX),
                () -> assertEquals(enabled, reloaded.hudIconEnabled));
    }

    @Test void immediateSettingThenPanelSaveCommitsBothChanges() throws Exception {
        var editor = resize();
        boolean enabled = toggleHudIcon();
        assertEquals(400F, disk().get("panelWidth").getAsFloat());
        assertTrue(editor.requestClose(true));
        editor.cancel();
        var reloaded = restart();
        assertEquals(440F, reloaded.panelWidth, .001F);
        assertEquals(enabled, reloaded.hudIconEnabled);
    }

    @Test void otherImmediateSettingBeforeExternalNotificationPreservesBothDraftAndDisk() throws Exception {
        var editor = resize();
        var json = disk();
        json.addProperty("panelWidth", 512F);
        json.addProperty("feedbackVolume", .45F);
        Files.writeString(file, json.toString());
        boolean enabled = toggleHudIcon();
        assertFalse(ClientHotReload.conflict());
        assertEquals(enabled, disk().get("hudIconEnabled").getAsBoolean());
        assertEquals(512F, disk().get("panelWidth").getAsFloat());
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        editor.cancel();
        assertEquals(512F, AtomChatConfig.get().panelWidth);
        assertEquals(.45F, AtomChatConfig.get().feedbackVolume);
        assertEquals(512F, restart().panelWidth);
    }

    @Test void rejectedCrossSaveDoesNotLosePreviewOrLeaveTheNextSaveUnprotected() throws Exception {
        var editor = resize();
        String valid = Files.readString(file);
        Files.writeString(file, "{");
        assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        assertEquals("{", Files.readString(file));
        Files.writeString(file, valid);
        boolean enabled = toggleHudIcon();
        assertEquals(enabled, disk().get("hudIconEnabled").getAsBoolean());
        assertEquals(400F, disk().get("panelWidth").getAsFloat());
        editor.cancel();
        assertEquals(400F, restart().panelWidth);
    }

    @Test void otherImmediateSettingWhileExternalWidthChangesDoesNotPromptUntilPanelSave() throws Exception {
        var editor = resize();
        external(j -> j.addProperty("panelWidth", 510));
        boolean enabled = toggleHudIcon();
        assertFalse(ClientHotReload.conflict());
        assertEquals(enabled, disk().get("hudIconEnabled").getAsBoolean());
        assertEquals(510F, disk().get("panelWidth").getAsFloat());
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        assertFalse(editor.requestClose(true));
        assertTrue(ClientHotReload.conflict());
        assertTrue(ClientHotReload.overwrite());
        editor.cancel();
        var reloaded = restart();
        assertEquals(440F, reloaded.panelWidth, .001F);
        assertEquals(enabled, reloaded.hudIconEnabled);
    }

    @Test void discardedOpacityDraftCannotReturnWhenTheOuterEditorSaves() throws Exception {
        var editor = resize();
        external(j -> j.addProperty("panelOpacity", .43F));
        AtomChatConfig.get().panelOpacity = .81F;
        assertFalse(AtomChatConfig.saveChecked(AtomChatConfig.get()));
        assertTrue(ClientHotReload.conflict());
        ClientHotReload.discardDraft();
        assertEquals(.43F, AtomChatConfig.get().panelOpacity);
        assertTrue(editor.requestClose(true));
        var reloaded = restart();
        assertEquals(.43F, reloaded.panelOpacity);
        assertEquals(440F, reloaded.panelWidth, .001F);
    }

    @Test void panelCancelNeverWritesOrResurrectsTheOpeningGeometry() throws Exception {
        ClientHotReload.editing(true);
        var editor = resize();
        external(j -> {
            j.addProperty("panelWidth", 510);
            j.addProperty("panelHeight", 505);
            j.addProperty("feedbackVolume", .37F);
        });
        String original = Files.readString(file);
        editor.cancel();
        assertEquals(original, Files.readString(file), "cancel cannot rewrite external bytes");
        assertEquals(510F, AtomChatConfig.get().panelWidth);
        assertEquals(505F, AtomChatConfig.get().panelHeight);
        assertEquals(.37F, AtomChatConfig.get().feedbackVolume);
        assertFalse(ClientHotReload.conflict());
    }

    @Test void panelCommitOnlyAppliesTheResizedAxisAndItsPosition() throws Exception {
        ClientHotReload.editing(true);
        var editor = resize();
        external(j -> {
            j.addProperty("panelHeight", 530);
            j.addProperty("panelPositionY", .85F);
            j.addProperty("feedbackVolume", .37F);
        });
        assertTrue(editor.requestClose(true));
        editor.cancel();
        assertFalse(ClientHotReload.conflict());
        JsonObject saved = disk();
        assertEquals(440F, saved.get("panelWidth").getAsFloat(), .001F);
        assertEquals(530F, saved.get("panelHeight").getAsFloat());
        assertEquals(.85F, saved.get("panelPositionY").getAsFloat());
        assertEquals(.37F, saved.get("feedbackVolume").getAsFloat());
    }

    @Test void widthGripDoesNotPinAutomaticHeightOrCaptureExternalVerticalChanges() throws Exception {
        var cfg = AtomChatConfig.get();
        cfg.panelHeightAutomatic = true;
        cfg.panelWidthAutomatic = true;
        cfg.panelHeight = 700;
        assertTrue(AtomChatConfig.saveChecked(cfg));
        float w = UiTokens.s(400), h = UiTokens.s(480);
        float x = (1280 - w) * .25F, y = (800 - h) * .5F;
        var editor = new PanelEditor(cfg, k -> k, x, y, w, h, 1280, 800);
        editor.click(x + w, 400, 0, 1280, 800);
        assertTrue(editor.drag(x + w + UiTokens.s(20), 400, 1280, 800));
        external(j -> {
            j.addProperty("panelHeight", 735F);
            j.addProperty("panelPositionY", .75F);
        });
        assertTrue(editor.drag(x + w + UiTokens.s(40), 400, 1280, 800));
        assertTrue(editor.release(1280, 800));
        assertTrue(editor.requestClose(true));
        var saved = disk();
        assertEquals(440F, saved.get("panelWidth").getAsFloat(), .001F);
        assertFalse(saved.get("panelWidthAutomatic").getAsBoolean());
        assertEquals(735F, saved.get("panelHeight").getAsFloat());
        assertTrue(saved.get("panelHeightAutomatic").getAsBoolean());
        assertEquals(.75F, saved.get("panelPositionY").getAsFloat());
        assertFalse(ClientHotReload.conflict());
    }

    @Test void panelAfterAConflictOnlyCommitsNewEditsAgainstCurrentValues() throws Exception {
        var editor = resize();
        external(j -> j.addProperty("panelWidth", 510));
        assertFalse(editor.requestClose(true));
        assertTrue(ClientHotReload.conflict());
        ClientHotReload.discardDraft();
        var cfg = AtomChatConfig.get();
        float w = UiTokens.s(510), h = UiTokens.s(480);
        float x = (1280 - w) * .25F, y = (800 - h) * .5F;
        editor.followPanel(x, y, w, h, 1280, 800);
        editor.click(x + w, 400, 0, 1280, 800);
        assertTrue(editor.drag(x + w + UiTokens.s(20), 400, 1280, 800));
        editor.release(1280, 800);
        assertEquals(530F, cfg.panelWidth, .001F);
        assertTrue(editor.requestClose(true));
        assertEquals(530F, disk().get("panelWidth").getAsFloat(), .001F);
    }

    @Test void panelConflictIsRaisedAtSaveOnlyAndCancelAfterOverwriteIsInert() throws Exception {
        var editor = resize();
        external(j -> {
            j.addProperty("panelWidth", 510);
            j.addProperty("feedbackVolume", .21F);
        });
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        assertFalse(ClientHotReload.conflict());
        assertFalse(editor.requestClose(true));
        assertTrue(ClientHotReload.conflict());
        assertEquals(510F, disk().get("panelWidth").getAsFloat());
        assertTrue(ClientHotReload.overwrite());
        editor.cancel();
        assertEquals(440F, AtomChatConfig.get().panelWidth, .001F);
        assertEquals(.21F, AtomChatConfig.get().feedbackVolume);
    }

    @Test void chatHudNudgeKeepsExternalBannerChangesAndConfirmsConflictingChatField() throws Exception {
        var editor = new NotificationHudEditor(k -> k);
        editor.selectChat();
        editor.configureChat(new ChatHudPlacement.Metrics(1280, 800, 1, 1, 320, false), 2, "T");
        editor.click(-1, -1, 2560, 1600, 0);
        editor.nudge(6, 0);
        external(j -> {
            j.addProperty("chatHudOffsetX", 55F);
            j.addProperty("chatHudOffsetY", 11F);
            j.addProperty("notificationHudOffsetX", 17F);
        });
        assertFalse(ClientHotReload.conflict());
        editor.save();
        editor.close();
        assertTrue(ClientHotReload.conflict());
        assertEquals(55F, disk().get("chatHudOffsetX").getAsFloat());
        assertTrue(ClientHotReload.overwrite());
        var saved = disk();
        assertEquals(3F, saved.get("chatHudOffsetX").getAsFloat());
        assertEquals(11F, saved.get("chatHudOffsetY").getAsFloat());
        assertEquals(17F, saved.get("notificationHudOffsetX").getAsFloat());
    }

    @Test void hudCancelLeavesTheLatestExternalLayoutUntouched() throws Exception {
        var editor = new NotificationHudEditor(k -> k);
        editor.click(-1, -1, 1280, 800, 0);
        editor.nudge(6, 0);
        external(j -> j.addProperty("notificationHudOffsetX", 17F));
        var original = Files.readString(file);
        editor.requestClose();
        editor.close();
        assertEquals(original, Files.readString(file));
        assertEquals(17F, AtomChatConfig.get().notificationHudOffsetX);
        assertFalse(ClientHotReload.conflict());
    }

    @Test void hudNudgeDoesNotCommitTheOtherAxisScaleOrChatLayout() throws Exception {
        ClientHotReload.editing(true);
        var editor = new NotificationHudEditor(k -> k);
        editor.configureChat(new ChatHudPlacement.Metrics(1280, 800, 1, 1, 320, false), 1, "T");
        editor.click(-1, -1, 1280, 800, 0);
        editor.nudge(5, 0);
        external(j -> {
            j.addProperty("notificationHudScale", 1.4F);
            j.addProperty("notificationHudOffsetY", 22F);
            j.addProperty("chatHudOffsetX", 44F);
        });
        editor.save();
        editor.close();
        assertFalse(ClientHotReload.conflict(), "a horizontal nudge must not overwrite either other layout");
        JsonObject saved = disk();
        assertEquals(5 / UiTokens.SCALE, saved.get("notificationHudOffsetX").getAsFloat(), .001F);
        assertEquals(22F, saved.get("notificationHudOffsetY").getAsFloat());
        assertEquals(1.4F, saved.get("notificationHudScale").getAsFloat());
        assertEquals(44F, saved.get("chatHudOffsetX").getAsFloat());
    }

    private SettingsSectionPage dragOpacity() {
        var page = new SettingsSectionPage();
        var section = SettingsSection.APPEARANCE;
        page.selectChip(section, 1);
        var layout = UiLayout.ofDetail(0, 0, 580, 1200);
        try (var surface = Surface.makeRasterN32Premul(580, 1200)) {
            page.render(surface.getCanvas(), layout, section, -1, -1, 0, AtomChatConfig.get().accentColor);
        }
        for (int y = 0; y < 1200; y += 3) {
            var hit = page.sliderHit(280, y, layout, section, 0);
            if (hit != null && "opacity".equals(hit.row().slider().id())) {
                page.beginSliderDrag(hit.index(), hit.row().slider(), hit.rowRect(), hit.track().x());
                page.dragSlider(layout, section, 0, hit.track().x() + hit.track().w() * .5F);
                assertTrue(page.isDraggingSlider());
                return page;
            }
        }
        throw new AssertionError("opacity slider not found");
    }

    @Test void sliderCancelDoesNotCommitTheInFlightValue() throws Exception {
        String original = Files.readString(file);
        float old = AtomChatConfig.get().panelOpacity;
        var page = dragOpacity();
        assertNotEquals(old, AtomChatConfig.get().panelOpacity);
        page.cancelPointer();
        assertFalse(page.isDraggingSlider());
        assertEquals(old, AtomChatConfig.get().panelOpacity);
        assertEquals(original, Files.readString(file));
    }

    @Test void sliderCancelAfterSameFieldReloadReturnsToTheExternalValue() throws Exception {
        var page = dragOpacity();
        external(j -> j.addProperty("panelOpacity", .81F));
        String original = Files.readString(file);
        page.cancelPointer();
        assertEquals(.81F, AtomChatConfig.get().panelOpacity);
        assertEquals(original, Files.readString(file));
        assertFalse(ClientHotReload.conflict());
    }

    @Test void sliderReleasePromptsOnlyOnConflictingField() throws Exception {
        var page = dragOpacity();
        external(j -> {
            j.addProperty("panelOpacity", .81F);
            j.addProperty("panelHeight", 515);
        });
        assertFalse(ClientHotReload.conflict());
        assertEquals(.65F, AtomChatConfig.get().panelOpacity, .001F);
        page.endSliderDrag();
        assertTrue(ClientHotReload.conflict());
        assertEquals(.81F, disk().get("panelOpacity").getAsFloat());
        assertTrue(ClientHotReload.overwrite());
        assertEquals(.65F, disk().get("panelOpacity").getAsFloat(), .001F);
        assertEquals(515F, disk().get("panelHeight").getAsFloat());
    }
}
