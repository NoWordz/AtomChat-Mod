package com.atom.chat.fun;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.settings.*;
import com.atom.chat.ui.TablerIcons;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExperimentalEffectsTest {
    private AtomChatConfig cfg;
    @BeforeEach void setup(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root) throws Exception {
        com.atom.chat.platform.Platform.install(new com.atom.chat.platform.Platform.Provider() {
            public java.nio.file.Path configDir(){return root.resolve("config");}
            public java.nio.file.Path gameDir(){return root;}
            public boolean isModLoaded(String id){return false;}
        });
        cfg=new AtomChatConfig();
        var field=AtomChatConfig.class.getDeclaredField("instance");field.setAccessible(true);field.set(null,cfg);
    }
    @Test void advancedExperimentalSwitchesDefaultOffAndPersistIndependently() throws Exception {
        assertFalse(cfg.experimentalEffectsEnabled);
        assertFalse(cfg.markdownMode);
        var page=new SettingsSectionPage();
        var chips=page.chips(SettingsSection.CHAT);
        int effects=java.util.stream.IntStream.range(0,chips.size()).filter(i -> chips.get(i).id().equals("effects")).findFirst().orElseThrow();
        page.selectChip(SettingsSection.CHAT,effects);
        var rows=page.rows(SettingsSection.CHAT);int fun=-1,experimental=-1;
        for(int i=0;i<rows.size();i++) {
            if("atomchat.settings.group.chat.fun".equals(rows.get(i).labelKey()))fun=i;
            if("atomchat.settings.group.chat.experimental".equals(rows.get(i).labelKey()))experimental=i;
        }
        assertTrue(fun>=0);assertEquals(fun+2,experimental);
        assertEquals("experimental_effects",rows.get(experimental+1).item().id());
        assertEquals("markdown_mode",rows.get(experimental+2).item().id());
        assertEquals("system_font",rows.get(experimental+3).item().id());
        assertEquals(rows.size()-1,experimental+3);
        assertSame(TablerIcons.FLASK,SettingsGroupIcons.forLabel("atomchat.settings.group.chat.experimental"));
        var gson=new com.google.gson.Gson();
        var legacyConfig = gson.fromJson("{}", AtomChatConfig.class);
        assertFalse(legacyConfig.experimentalEffectsEnabled, "old config files default off");
        assertFalse(legacyConfig.markdownMode, "old config files default off");
        var saved=com.atom.chat.platform.Platform.configDir().resolve("atomchat/atomchat-client.json");
        rows.get(experimental+1).item().set(true);
        var afterEffects = gson.fromJson(java.nio.file.Files.readString(saved), AtomChatConfig.class);
        assertTrue(afterEffects.experimentalEffectsEnabled);
        assertFalse(afterEffects.markdownMode);
        rows.get(experimental+2).item().set(true);
        var afterMarkdown = gson.fromJson(java.nio.file.Files.readString(saved), AtomChatConfig.class);
        assertTrue(afterMarkdown.experimentalEffectsEnabled);
        assertTrue(afterMarkdown.markdownMode);
        assertFalse(legacyConfig.systemFont);
        assertFalse(afterMarkdown.systemFont);
        var regular = com.atom.chat.font.FontManager.font(17);
        var bold = com.atom.chat.font.FontManager.boldFont(17);
        try {
            rows.get(experimental+3).item().set(true);
            assertTrue(gson.fromJson(java.nio.file.Files.readString(saved), AtomChatConfig.class).systemFont);
            var selected = com.atom.chat.font.FontManager.font(17);
            assertNotEquals(0, selected.getUTF32Glyph('中'));
            if (com.atom.chat.font.FontManager.systemSelected()) {
                assertNotSame(regular, selected);
                assertNotSame(bold, com.atom.chat.font.FontManager.boldFont(17));
            } else assertSame(regular, selected);
        } finally {
            rows.get(experimental+3).item().set(false);
        }
        assertSame(regular, com.atom.chat.font.FontManager.font(17));
        assertSame(bold, com.atom.chat.font.FontManager.boldFont(17));
    }
}
