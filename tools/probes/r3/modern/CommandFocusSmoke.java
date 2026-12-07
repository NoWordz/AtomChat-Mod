package atomchatreplay;

import com.atom.chat.screen.ScreenMetrics;
import com.atom.chat.ui.UiLayout;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

final class CommandFocusSmoke {
    private static final MouseButtonInfo LEFT = new MouseButtonInfo(0, 0);
    private static AtomChatScreen panel;
    private static int stage;
    private static long next;
    private static long slashAt;

    private CommandFocusSmoke() {}

    static void advance(Minecraft client, long now) throws ReflectiveOperationException {
        if (now < next) return;
        next = now + 300_000_000L;
        switch (stage) {
            case 0 -> {
                if (client.gui.screen() != null) return;
                KeyMapping.click(InputConstants.getKey(new KeyEvent(InputConstants.KEY_Y, 0, 0)));
            }
            case 1 -> {
                if (!(client.gui.screen() instanceof AtomChatScreen screen)) return;
                panel = screen;
                panel.openWorldChat();
            }
            case 2 -> {
                panel.charTyped(new CharacterEvent('/'));
                require(input().getValue().equals("/"), "typing slash must reach the composer");
                slashAt = now;
            }
            case 3 -> {
                var suggestor = field(panel, "suggestorWiring");
                if (call(suggestor, "window") == null || field(suggestor, "geometry") == null) {
                    require(now - slashAt < 5_000_000_000L, "the real slash suggestions did not open");
                    return;
                }
                UiLayout layout = (UiLayout) call(panel, "layout");
                float x = layout.rect().x() + 2;
                float y = layout.rect().y() + layout.rect().h() / 2;
                var window = client.getWindow();
                var event = new MouseButtonEvent(x / ScreenMetrics.toVirtualX(window, 1D),
                        y / ScreenMetrics.toVirtualY(window, 1D), LEFT);
                require(!(boolean) suggestor.getClass().getMethod("hovered", double.class, double.class)
                        .invoke(suggestor, event.x(), event.y()), "the click must be outside the popup");
                panel.mouseClicked(event, false);
                panel.mouseReleased(event);
                require(client.gui.screen() == panel, "the blank click is inside the panel");
                require(call(suggestor, "window") == null, "the blank left click must dismiss suggestions");
            }
            case 4 -> {
                panel.charTyped(new CharacterEvent('x'));
                require(input().getValue().equals("/x"), "typing after dismissing the popup must still work");
                panel.keyPressed(backspace());
                require(input().getValue().equals("/"), "backspace after dismissing the popup must still work");
                System.out.println("ATOMCHAT_R3_COMMAND_FOCUS_SMOKE_COMPLETE");
                System.out.println("ATOMCHAT_R3_REPLAY_COMPLETE");
                client.stop();
            }
            default -> { return; }
        }
        stage++;
    }

    private static EditBox input() throws ReflectiveOperationException {
        return (EditBox) field(panel, "input");
    }

    private static KeyEvent backspace() throws ReflectiveOperationException {
        int keycode;
        try {
            keycode = InputConstants.class.getField("KEYCODE_BACKSPACE").getInt(null);
        } catch (NoSuchFieldException legacyGlfw) {
            keycode = 0;
        }
        return new KeyEvent(InputConstants.KEY_BACKSPACE, keycode, 0);
    }

    private static Object field(Object target, String name) throws ReflectiveOperationException {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException missing) {
                // The vanilla chat input belongs to the parent screen.
            }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        var method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(target);
    }

    private static void require(boolean condition, String description) {
        if (!condition) throw new IllegalStateException(description);
    }
}
