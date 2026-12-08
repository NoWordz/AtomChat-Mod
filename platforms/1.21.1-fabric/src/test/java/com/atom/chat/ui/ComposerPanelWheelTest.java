package com.atom.chat.ui;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.GraphicsQuality;
import com.atom.chat.emote.EmoteStore;
import com.atom.chat.platform.Platform;
import com.atom.lib.design.atomchat.UiTokens;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.DoubleConsumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ComposerPanelWheelTest {
    @TempDir
    static Path root;

    private static final UiLayout LAYOUT = UiLayout.of(10, 10, 400, 780);

    @BeforeAll
    static void installPlatform() {
        Platform.install(new Platform.Provider() {
            public Path configDir() { return root.resolve("config"); }
            public Path gameDir() { return root.resolve("game"); }
            public boolean isModLoaded(String id) { return false; }
        });
    }

    @Test
    void emojiWheelUsesTheCurrentTabsRowHeight() throws Exception {
        var panel = new EmojiPanel(new EmojiPanel.Host() {
            public void insert(String text) {}
            public void sendSticker(Path file) {}
            public void pickEmoteFile() {}
        });
        Path stickers = Files.createDirectories(root.resolve("stickers"));
        for (int i = 0; i < EmoteStore.SERVER_MAX; i++) {
            Files.createFile(stickers.resolve(i + ".png"));
        }
        field(panel, "emoteStore", EmoteStore.class).setServerDir(stickers);

        ScrollController scroll = field(panel, "scroll", ScrollController.class);
        var tab = EmojiPanel.class.getDeclaredField("tab");
        tab.setAccessible(true);
        float[] rows = {UiTokens.EMOJI_CELL, UiTokens.EMOJI_KAOMOJI_ROW_H, UiTokens.EMOTE_CELL};
        for (int i = 0; i < rows.length; i++) {
            tab.setInt(panel, i);
            scroll.reset();
            assertRowWheel(scroll, amount -> panel.scroll(LAYOUT, amount), rows[i], "emoji tab " + i);
        }
    }

    @Test
    void phraseWheelPreservesTheNumberOfNotches() throws Exception {
        var config = AtomChatConfig.get();
        var initialPhrases = List.copyOf(config.quickPhrases);
        try {
            config.quickPhrases.clear();
            for (int i = 0; i < QuickPhrasePanel.visibleRows() + 5; i++) {
                config.quickPhrases.add("phrase " + i);
            }
            var panel = new QuickPhrasePanel(text -> {}, () -> 0xFF3B82F6);
            panel.open();
            assertRowWheel(field(panel, "scroll", ScrollController.class),
                    amount -> panel.scroll(LAYOUT, amount), UiTokens.COMPOSER_POPUP_ROW_HEIGHT, "phrases");
        } finally {
            config.quickPhrases.clear();
            config.quickPhrases.addAll(initialPhrases);
        }
    }

    private static void assertRowWheel(ScrollController scroll, DoubleConsumer wheel, float row, String label) {
        var config = AtomChatConfig.get();
        var quality = config.graphicsQuality;
        config.graphicsQuality = GraphicsQuality.ULTRA;
        try {
            long start = System.currentTimeMillis();
            UiStagger.atFrame(start, () -> wheel.accept(-1));
            assertEquals(0F, scroll.getScrollY(), label + " starts without jumping");
            scroll.updateAnimation(start + 90);
            assertTrue(scroll.getScrollY() > 0F && scroll.getScrollY() < row, label + " glides");
            scroll.updateAnimation(start + 1_000);
            assertEquals(row, scroll.getScrollY(), 0.001F, label + " moves one row down");

            UiStagger.atFrame(start + 1_000, () -> wheel.accept(-2));
            scroll.updateAnimation(start + 2_000);
            assertEquals(3F * row, scroll.getScrollY(), 0.001F, label + " moves two more rows down");

            UiStagger.atFrame(start + 2_000, () -> wheel.accept(1));
            scroll.updateAnimation(start + 3_000);
            assertEquals(2F * row, scroll.getScrollY(), 0.001F, label + " moves one row up");

            UiStagger.atFrame(start + 3_000, () -> wheel.accept(0.5));
            scroll.updateAnimation(start + 4_000);
            assertEquals(1.5F * row, scroll.getScrollY(), 0.001F, label + " accepts fractional input");
        } finally {
            config.graphicsQuality = quality;
        }
    }

    private static <T> T field(Object owner, String name, Class<T> type) throws ReflectiveOperationException {
        var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return type.cast(field.get(owner));
    }
}
