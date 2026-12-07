package atomchatreplay;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatStore;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.nav.AppPage;
import com.atom.chat.render.MessagePaint;
import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.settings.SettingsSection;
import com.atom.chat.settings.SettingsSectionPage;
import com.atom.chat.ui.UiLayout;
import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.network.chat.Component;

/** Verifies a live setting press and captures the production chat and HUD routes. */
final class MarkdownSmoke {
    private static final Path OUTPUT = Path.of("markdown-smoke");
    private static final String SAVED = "# Saved history\n> Restore **the source**";
    private static final String LIVE = "## Live Markdown\n- **bold** and *italic*\n- `inline code` and [link](https://example.invalid)";
    private static final AtomicInteger CAPTURES = new AtomicInteger();
    private static volatile IOException screenshotFailure;
    private static ChatMessage saved;
    private static ChatMessage live;
    private static AtomChatScreen panel;
    private static int stage;
    private static long next;

    private MarkdownSmoke() {}

    static void advance(Minecraft client, long now) throws ReflectiveOperationException, IOException {
        if (screenshotFailure != null) throw screenshotFailure;
        if (now < next) return;
        next = now + 650_000_000L;
        switch (stage) {
            case 0 -> {
                if (client.gui.screen() != null) return;
                Files.createDirectories(OUTPUT);
                require(!AtomChatConfig.get().markdownMode, "Markdown must default to off");
                ChatStore.reset();
                live = new ChatMessage(Component.literal(LIVE), true);
                saved = new ChatMessage(Component.literal(SAVED), false);
                ChatStore.get().add(live);
                ChatStore.get().prependLoaded(List.of(saved));
                openPanel();
            }
            case 1 -> {
                if (!(client.gui.screen() instanceof AtomChatScreen screen)) return;
                panel = screen;
                panel.openWorldChat();
            }
            case 2 -> {
                require(MessagePaint.body(saved).getString().equals(SAVED), "history must retain literal markers by default");
                require(MessagePaint.body(live).getString().equals(LIVE), "live chat must retain literal markers by default");
                capture(client, "01-chat-literal.png");
            }
            case 3 -> {
                panel.switchRoot(AppPage.SETTINGS);
                panel.openSettingsSection(SettingsSection.CHAT);
                var page = settings();
                var chips = page.chips(SettingsSection.CHAT);
                int index = 0;
                while (index < chips.size() && !chips.get(index).id().equals("effects")) index++;
                require(index < chips.size(), "advanced tab must be reachable");
                page.selectChip(SettingsSection.CHAT, index);
            }
            case 4 -> {
                clickMarkdown(client);
                require(AtomChatConfig.get().markdownMode, "the real settings press must enable Markdown");
                capture(client, "02-advanced-setting.png");
            }
            case 5 -> {
                panel.switchRoot(AppPage.CHAT_LIST);
                panel.openWorldChat();
            }
            case 6 -> {
                require(MessagePaint.body(saved).getString().equals("Saved history\n│ Restore the source"),
                        "prependLoaded history must use Markdown projection");
                require(MessagePaint.body(live).getString().contains("bold and italic"),
                        "the same cached live row must use Markdown after toggling");
                require(saved.getContentRich().getString().equals(SAVED) && live.getContentRich().getString().equals(LIVE),
                        "presentation must preserve both original messages");
                capture(client, "03-chat-markdown.png");
            }
            case 7 -> {
                client.gui.setScreen(null);
                ChatStore.reset();
                client.gui.hud.getChat().addClientSystemMessage(Component.literal(LIVE));
            }
            case 8 -> capture(client, "04-hud-markdown.png");
            case 9 -> {
                AtomChatConfig.get().markdownMode = false;
                // Keep the same live entries so this repaint exercises layout invalidation.
            }
            case 10 -> capture(client, "05-hud-literal.png");
            default -> {
                if (CAPTURES.get() < 5) return;
                System.out.println("ATOMCHAT_R3_MARKDOWN_SMOKE_COMPLETE");
                System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
                client.stop();
            }
        }
        stage++;
    }

    private static void openPanel() {
        KeyMapping.click(InputConstants.getKey(new KeyEvent(InputConstants.KEY_Y, 0, 0)));
    }

    private static SettingsSectionPage settings() throws ReflectiveOperationException {
        var field = AtomChatScreen.class.getDeclaredField("settingsSectionPage");
        field.setAccessible(true);
        return (SettingsSectionPage) field.get(panel);
    }

    private static void clickMarkdown(Minecraft client) throws ReflectiveOperationException {
        var page = settings();
        var rows = page.rows(SettingsSection.CHAT);
        int index = 0;
        while (index < rows.size() && (rows.get(index).item() == null
                || !rows.get(index).item().id().equals("markdown_mode"))) index++;
        require(index < rows.size(), "the advanced page must contain the Markdown setting");
        var layoutMethod = AtomChatScreen.class.getDeclaredMethod("layout");
        layoutMethod.setAccessible(true);
        var layout = (UiLayout) layoutMethod.invoke(panel);
        var rowRect = SettingsSectionPage.class.getDeclaredMethod("rowRect",
                SettingsSection.class, List.class, int.class, float.class, UiLayout.class);
        rowRect.setAccessible(true);
        var bounds = (UiLayout.Rect) rowRect.invoke(page, SettingsSection.CHAT, rows, index, 0F, layout);
        var window = client.getWindow();
        float x = bounds.x() + bounds.w() / 2;
        float y = bounds.y() + bounds.h() / 2;
        require(layout.list.contains(x, y), "the Markdown switch must be visible");
        var click = new MouseButtonEvent(x / ScreenMetrics.toVirtualX(window, 1D),
                y / ScreenMetrics.toVirtualY(window, 1D), new MouseButtonInfo(0, 0));
        panel.mouseClicked(click, false);
        panel.mouseReleased(click);
    }

    private static void capture(Minecraft client, String name) {
        Screenshot.takeScreenshot(client.gameRenderer.mainRenderTarget(), pixels -> {
            try (pixels) {
                pixels.writeToFile(OUTPUT.resolve(name));
                CAPTURES.incrementAndGet();
            } catch (IOException failure) {
                screenshotFailure = failure;
            }
        });
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message + " at stage " + stage);
    }
}
