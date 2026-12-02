package com.atom.chat.api.ui;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.atom.chat.api.ui.ProfileUi.*;
import static com.atom.chat.api.ui.UiContributions.Position.*;
import static org.junit.jupiter.api.Assertions.*;

class ProfileUiTest {
    @Test
    void privatePageAndPlayerDetailHaveIndependentOrderedBlocks() {
        var slots = blocks(Scope.SELF);
        var banner = new TextBlock("Music", "Listening now");
        slots.add("sample:music", banner, before(INTRO));
        slots.move("sample:identity_first", IDENTITY, before(INTRO));
        slots.replace("sample:substitute_stats", STATS, new TextBlock("Activity", "Available"));
        slots.remove("sample:hide_information", INFORMATION);
        try {
            var self = resolveBlocks(Scope.SELF, true);
            assertEquals(List.of("sample:music", IDENTITY, INTRO, STATS),
                    self.stream().map(UiContributions.Entry::id).toList());
            assertEquals(banner, self.get(0).value());
            assertEquals(new TextBlock("Activity", "Available"), self.get(3).value());
            assertEquals(List.of(INTRO, STATS, INFORMATION, IDENTITY),
                    resolveBlocks(Scope.DETAIL, true).stream().map(UiContributions.Entry::id).toList());
            assertEquals(resolveBlocks(Scope.DETAIL, false), resolveBlocks(Scope.SELF, false));
        } finally {
            slots.unregister("sample:music");
            slots.unregister("sample:identity_first");
            slots.unregister("sample:substitute_stats");
            slots.unregister("sample:hide_information");
        }
    }

    @Test
    void informationEditsKeepHostVisibilityAndCanUseBuiltInAnchors() {
        var defaults = List.of(new UiContributions.Entry<>(SERVER, new InfoRow("Server", "Example")));
        var slots = information(Scope.DETAIL);
        slots.add("sample:role", new InfoRow("Music role", "Guest"), before(SERVER));
        slots.replace("sample:replace_hidden", ROLE, new InfoRow("Minecraft role", "Admin"));
        try {
            assertEquals(List.of(
                    new UiContributions.Entry<>("sample:role", new InfoRow("Music role", "Guest")),
                    defaults.get(0)), resolveInformation(Scope.DETAIL, defaults, true));
            assertEquals(defaults, resolveInformation(Scope.SELF, defaults, true));
            assertEquals(defaults, resolveInformation(Scope.DETAIL, defaults, false));
        } finally {
            slots.unregister("sample:role");
            slots.unregister("sample:replace_hidden");
        }
    }

    @Test
    void profileActionsPassOnlyTheViewedSubjectAndKeepTheirOrder() {
        var calls = new ArrayList<Subject>();
        var slots = actions(Scope.DETAIL, ActionArea.IDENTITY);
        var button = new Button("Inspect", calls::add);
        slots.add("sample:inspect", button, before(COPY_UUID));
        slots.add("sample:fake_native", OriginalAction.KEEP, last());
        try {
            var resolved = resolveActions(Scope.DETAIL, ActionArea.IDENTITY, true);
            assertEquals(List.of("sample:inspect", COPY_UUID),
                    resolved.stream().map(UiContributions.Entry::id).toList());
            var subject = new Subject(UUID.fromString("3f23bcc6-b432-4811-a289-d5ec45ca5138"), "Guest");
            ((Button) resolved.get(0).value()).activate(subject);
            assertEquals(List.of(subject), calls);
            assertEquals(List.of(COPY_UUID), resolveActions(Scope.SELF, ActionArea.IDENTITY, true)
                    .stream().map(UiContributions.Entry::id).toList());
        } finally {
            slots.unregister("sample:inspect");
            slots.unregister("sample:fake_native");
        }
    }

    @Test
    void avatarMenuEditsReplaceItsBuiltInEntriesWithoutReusingAnotherControlsIdentity() {
        var slots = actions(Scope.SELF, ActionArea.AVATAR_MENU);
        var replacement = new Button("Help", subject -> {});
        slots.replace("sample:replace_restore", RESTORE_SKIN, replacement);
        slots.remove("sample:hide_picker", CHANGE_AVATAR);
        try {
            var entries = resolveActions(Scope.SELF, ActionArea.AVATAR_MENU, true);
            assertEquals(List.of(new UiContributions.Entry<>(RESTORE_SKIN, (Action) replacement)), entries);
            assertEquals(List.of(CHANGE_AVATAR, RESTORE_SKIN),
                    resolveActions(Scope.SELF, ActionArea.AVATAR_MENU, false)
                            .stream().map(UiContributions.Entry::id).toList());
        } finally {
            slots.unregister("sample:replace_restore");
            slots.unregister("sample:hide_picker");
        }
    }
}
