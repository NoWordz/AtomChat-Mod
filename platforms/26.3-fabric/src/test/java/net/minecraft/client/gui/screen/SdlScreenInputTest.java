package net.minecraft.client.gui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeycode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SdlScreenInputTest {
    @Test
    void usesTheActiveLayoutForPaste() {
        var event = new KeyEvent(InputConstants.KEY_B, InputConstants.KEYCODE_V, InputConstants.MOD_CONTROL);
        assertEquals(SdlScreenInput.PASTE, SdlScreenInput.logicalKey(event));
        assertEquals(InputConstants.KEY_B, event.key());
        assertEquals(2, SdlScreenInput.modifiers(event));
    }

    @Test
    void preservesAltGrForTextEntry() {
        var event = new KeyEvent(InputConstants.KEY_V, InputConstants.KEYCODE_V,
                InputConstants.MOD_CONTROL | InputConstants.MOD_ALT);
        assertEquals(4, SdlScreenInput.modifiers(event));
    }

    @Test
    void usesTheVanillaNavigationKeyForSuggestions() {
        var arrow = new KeyEvent(InputConstants.KEY_DOWN, InputConstants.KEYCODE_DOWN, InputConstants.MOD_SHIFT);
        var forwarded = SdlScreenInput.suggestionKey(SdlScreenInput.logicalKey(arrow), arrow.key(),
                SdlScreenInput.modifiers(arrow));
        assertEquals(arrow, forwarded);
    }

    @Test
    void preservesPrimarySecondaryAndMiddleButtonIdentity() {
        assertEquals(0, SdlScreenInput.pointerButton(InputConstants.MOUSE_BUTTON_LEFT));
        assertEquals(1, SdlScreenInput.pointerButton(InputConstants.MOUSE_BUTTON_RIGHT));
        assertEquals(2, SdlScreenInput.pointerButton(InputConstants.MOUSE_BUTTON_MIDDLE));
        for (int button = 1; button <= 8; button++) {
            assertEquals(button, SdlScreenInput.nativeButton(SdlScreenInput.pointerButton(button)));
        }
    }

    @Test
    void mapsVanillaShortcutKeysToSdlKeycodes() {
        assertEquals(SDLKeycode.SDLK_A, SdlScreenInput.sdlKeycode(InputConstants.KEY_A));
        assertEquals(SDLKeycode.SDLK_Y, SdlScreenInput.sdlKeycode(InputConstants.KEY_Y));
        assertEquals(SDLKeycode.SDLK_UNKNOWN, SdlScreenInput.sdlKeycode(InputConstants.KEY_F1));
    }
}
