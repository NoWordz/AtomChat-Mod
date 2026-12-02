package com.atom.chat.api.ui;

import com.atom.chat.chat.PlayerRef;
import com.atom.chat.page.ProfilePage;
import com.atom.chat.platform.Platform;
import com.atom.chat.ui.UiLayout;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Surface;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.atom.chat.api.ui.ProfileUi.*;
import static com.atom.chat.api.ui.UiContributions.Position.*;
import static org.junit.jupiter.api.Assertions.*;

class ProfileUiPageTest {
    @TempDir Path directory;
    private final UiLayout layout = UiLayout.ofRoot(0, 0, 420, 1000);
    private final UUID guest = UUID.fromString("365e3fe4-4918-4b88-9d03-0d30c7305278");
    private final List<String> nativeCalls = new ArrayList<>();
    private final List<Subject> addonCalls = new ArrayList<>();
    private ProfilePage page;

    @BeforeEach
    void openProfile() {
        Platform.install(new Platform.Provider() {
            public Path configDir() { return directory.resolve("config"); }
            public Path gameDir() { return directory.resolve("game"); }
            public boolean isModLoaded(String modId) { return false; }
        });
        page = new ProfilePage(new ProfilePage.Handler() {
            public void openAvatarPicker() { nativeCalls.add("avatar"); }
            public void clearAvatar() { nativeCalls.add("clearAvatar"); }
            public void openBannerPicker() { nativeCalls.add("banner"); }
            public void clearBanner() { nativeCalls.add("clearBanner"); }
            public boolean copyText(String value) { nativeCalls.add(value); return true; }
            public void beginSignatureEdit() { nativeCalls.add("signature"); }
            public void endSignatureEdit(boolean commit) { nativeCalls.add("signature:" + commit); }
        }, null);
        page.setSubject(PlayerRef.of(guest, "Guest"));
    }

    @Test
    void movedIdentityActionsDrawAndActivateAtTheirNewPosition() {
        var blocks = blocks(Scope.DETAIL);
        var buttons = actions(Scope.DETAIL, ActionArea.IDENTITY);
        blocks.remove("test:no_intro", INTRO);
        blocks.remove("test:no_stats", STATS);
        blocks.move("test:identity_first", IDENTITY, first());
        buttons.add("test:inspect", new Button("Inspect", addonCalls::add), before(COPY_UUID));
        try {
            assertTrue(page.measureContent(layout) > UiTokens.PROFILE_IDCARD_MIN_H);
            try (var surface = Surface.makeRasterN32Premul(420, 1000)) {
                int saved = surface.getCanvas().getSaveCount();
                page.render(surface.getCanvas(), layout, -1, -1, 0);
                assertEquals(saved, surface.getCanvas().getSaveCount());
            }

            float x = layout.list.x() + layout.list.w() / 2;
            float y = layout.list.y() + UiTokens.PROFILE_BANNER_MARGIN_TOP + UiTokens.PROFILE_IDCARD_MIN_H
                    + UiTokens.SETTINGS_ROW_GAP + UiTokens.PROFILE_ROW_H / 2;
            assertNotNull(page.clickTarget(x, y, layout, 0, 0).id());
            page.clickTarget(x, y, layout, 0, 0).activate().run();
            assertEquals(List.of(new Subject(guest, "Guest")), addonCalls);
            assertTrue(nativeCalls.isEmpty());

            y += UiTokens.PROFILE_ROW_H + UiTokens.SETTINGS_ROW_GAP;
            page.clickTarget(x, y, layout, 0, 0).activate().run();
            assertEquals(List.of(guest.toString()), nativeCalls);

            y -= UiTokens.PROFILE_ROW_H + UiTokens.SETTINGS_ROW_GAP;
            var pressed = page.clickTarget(x, y, layout, 0, 0);
            blocks.replace("test:replace_identity", IDENTITY, new TextBlock("Music", "Listening now"));
            pressed.activate().run();
            assertNull(page.clickTarget(x, y, layout, 0, 0).id());
            assertEquals(1, addonCalls.size(), "a replaced block must invalidate its old click");
        } finally {
            buttons.unregister("test:inspect");
            blocks.unregister("test:no_intro");
            blocks.unregister("test:no_stats");
            blocks.unregister("test:identity_first");
            blocks.unregister("test:replace_identity");
        }
    }

    @Test
    void detailInfoRowsAffectRealScrollExtentIndependentlyOfThePersonalPage() {
        float before = page.measureContent(layout);
        var rows = information(Scope.DETAIL);
        rows.add("test:remote_role", new InfoRow("Music role", "Guest"), before(SERVER));
        try {
            assertEquals(before + UiTokens.PROFILE_ROW_H, page.measureContent(layout), .001F);
            page.setSubject(null);
            float personal = page.measureContent(layout);
            rows.unregister("test:remote_role");
            assertEquals(personal, page.measureContent(layout), .001F);
        } finally {
            rows.unregister("test:remote_role");
        }
    }
}
