package net.minecraft.client.gui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.IMEPreeditOverlay;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import org.lwjgl.sdl.SDLKeyboard;

/** Presents vanilla's preedit overlay at the Skija composer's caret. */
public final class ComposerIme {
    private GuiEventListener owner;
    private IMEPreeditOverlay overlay;

    void updateFocus(Minecraft client, EditBox field, boolean visible) {
        boolean editing = visible && field != null && field.canConsumeInput();
        updateFocus(client, editing ? field : null);
        if (!editing && field != null) client.onTextInputFocusChange(field, false);
    }

    public void updateFocus(Minecraft client, GuiEventListener next) {
        if (owner != null && owner != next) {
            client.onTextInputFocusChange(owner, false);
            overlay = null;
        }
        owner = next;
        if (owner != null) client.onTextInputFocusChange(owner, true);
    }

    public boolean update(PreeditEvent event, Font font) {
        if (owner == null) return false;
        overlay = event != null && !event.fullText().isEmpty() ? new IMEPreeditOverlay(event, font, 10) : null;
        return true;
    }

    boolean composing() {
        return overlay != null;
    }

    public boolean handlesCompositionKey(Minecraft client, KeyEvent event) {
        if (!composing()) return false;
        return switch (event.key()) {
            case InputConstants.KEY_ESCAPE -> {
                long window = client.getWindow().handle();
                SDLKeyboard.SDL_ClearComposition(window);
                client.keyboardHandler.textEditing(window, null);
                yield true;
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER, InputConstants.KEY_TAB,
                    InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_LEFT,
                    InputConstants.KEY_RIGHT, InputConstants.KEY_BACKSPACE, InputConstants.KEY_DELETE -> true;
            default -> false;
        };
    }

    void extract(Minecraft client, GuiGraphicsExtractor gui, EditBox input, Font font) {
        if (input == null || owner != input) return;
        int x = input.getX() + font.width(input.getValue().substring(0, input.getCursorPosition()));
        extract(client, gui, x, input.getY(), x + 1, input.getY() + 10);
    }

    public void extract(Minecraft client, GuiGraphicsExtractor gui, int x, int y, int right, int bottom) {
        if (overlay == null) {
            client.textInputManager().setTextInputArea(x, y, right, bottom);
        } else {
            overlay.updateInputPosition(x, y);
            gui.setPreeditOverlay(overlay);
        }
    }
}
