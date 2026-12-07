package com.atom.chat.settings;

import com.atom.chat.config.AtomChatConfig;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SettingsTabDefaultsTest {
    @Test void markdownIsOffByDefaultAndResetsOnlyWithTheAdvancedTab() {
        var config = new AtomChatConfig();
        assertFalse(config.markdownMode);
        assertTrue(SettingsTabDefaults.fieldNames(SettingsSection.CHAT, "effects").contains("markdownMode"));
        config.markdownMode = true;
        config.experimentalEffectsEnabled = false;
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.CHAT, "notify", () -> true));
        assertTrue(config.markdownMode);
        assertFalse(SettingsTabDefaults.reset(config, SettingsSection.CHAT, "effects", () -> false));
        assertTrue(config.markdownMode);
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.CHAT, "effects", () -> true));
        assertFalse(config.markdownMode);
    }
    @Test void materialRestoresItsWholeTabAndLeavesOtherTabsAndPersonalDataAlone() {
        var config = new AtomChatConfig();
        config.blurStrength = .5F; config.blurEnabled = false;
        config.panelOutline = false; config.panelOutlineWidth = 0;
        config.animationEnabled = false;
        config.accentColor = 0xFF18A682; config.panelWidth = 630; config.contentScale = 1.3F;
        config.enabled = false; config.blockedPlayers = List.of("Keep");
        var saves = new AtomicInteger();
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.APPEARANCE, "material", () -> { saves.incrementAndGet(); return true; }));
        assertEquals(AtomChatConfig.DEFAULT.blurStrength, config.blurStrength);
        assertEquals(AtomChatConfig.DEFAULT.blurEnabled, config.blurEnabled);
        assertEquals(AtomChatConfig.DEFAULT.panelOutlineWidth, config.panelOutlineWidth);
        assertEquals(AtomChatConfig.DEFAULT.panelOutline, config.panelOutline);
        assertEquals(0xFF18A682, config.accentColor);
        assertEquals(630, config.panelWidth); assertEquals(1.3F, config.contentScale);
        assertFalse(config.enabled); assertEquals(List.of("Keep"), config.blockedPlayers);
        assertEquals(1, saves.get());
    }
    @Test void failedSaveRollsBackTheTabAndUnknownTabCannotResetAnything() {
        var config = new AtomChatConfig(); config.blurStrength = .5F; config.blurEnabled = false;
        assertFalse(SettingsTabDefaults.reset(config, SettingsSection.APPEARANCE, "material", () -> false));
        assertEquals(.5F, config.blurStrength); assertFalse(config.blurEnabled);
        assertFalse(SettingsTabDefaults.reset(config, SettingsSection.APPEARANCE, "missing", () -> fail("unknown tab must not save")));
    }
    @Test void restoringColorsKeepsTheAppliedThemeAndItsMaterialSettings() {
        var config = new AtomChatConfig();
        config.themeName = "raven";
        config.panelBgColor = 0xff334455;
        config.panelOpacity = .85F;
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.APPEARANCE, "colors", () -> true));
        assertEquals(AtomChatConfig.DEFAULT.panelBgColor, config.panelBgColor);
        assertEquals("raven", config.themeName);
        assertEquals(.85F, config.panelOpacity);
    }
    @Test void notificationEditorSettingsResetButChatHistoryAndPersonalRecordsRemain() {
        var config = new AtomChatConfig();
        config.notificationHudScale = 1.8F; config.notificationHudOffsetX = 70;
        config.chatHistoryEnabled = true; config.historyRetentionDays = 90;
        config.playerSignature = "Keep my signature";
        config.hudIconEnabled = false;
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.CHAT, "notify", () -> true));
        assertEquals(1.8F, config.notificationHudScale);
        assertFalse(config.hudIconEnabled);
        assertTrue(SettingsTabDefaults.reset(config, SettingsSection.APPEARANCE, "adjust", () -> true));
        assertTrue(config.hudIconEnabled);
        assertEquals(AtomChatConfig.DEFAULT.notificationHudScale, config.notificationHudScale);
        assertEquals(AtomChatConfig.DEFAULT.notificationHudOffsetX, config.notificationHudOffsetX);
        assertTrue(config.chatHistoryEnabled); assertEquals(90, config.historyRetentionDays);
        assertEquals("Keep my signature", config.playerSignature);
    }
}
