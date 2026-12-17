package net.minecraft.client.gui.screen;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.sdl.SDLKeycode;

/** Translates SDL events at the boundary with AtomChat's shared input handlers. */
public final class SdlScreenInput {
    static final int COPY = 67;
    static final int PASTE = 86;

    private SdlScreenInput() {}

    public static int pointerButton(int button) {
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> 1;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> 2;
            default -> button;
        };
    }

    static int nativeButton(int button) {
        return switch (button) {
            case 0 -> InputConstants.MOUSE_BUTTON_LEFT;
            case 1 -> InputConstants.MOUSE_BUTTON_RIGHT;
            case 2 -> InputConstants.MOUSE_BUTTON_MIDDLE;
            default -> button;
        };
    }

    public static int logicalKey(KeyEvent event) {
        int key = event.shortcutKey();
        if (key >= SDLKeycode.SDLK_0 && key <= SDLKeycode.SDLK_9) return '0' + key - SDLKeycode.SDLK_0;
        if (key >= SDLKeycode.SDLK_KP_1 && key <= SDLKeycode.SDLK_KP_9) return 321 + key - SDLKeycode.SDLK_KP_1;
        if (key == SDLKeycode.SDLK_KP_0) return 320;
        return switch (key) {
            case SDLKeycode.SDLK_ESCAPE -> 256;
            case InputConstants.KEYCODE_RETURN -> 257;
            case InputConstants.KEYCODE_TAB -> 258;
            case InputConstants.KEYCODE_BACKSPACE -> 259;
            case InputConstants.KEYCODE_DELETE -> 261;
            case InputConstants.KEYCODE_RIGHT -> 262;
            case InputConstants.KEYCODE_LEFT -> 263;
            case InputConstants.KEYCODE_DOWN -> 264;
            case InputConstants.KEYCODE_UP -> 265;
            case InputConstants.KEYCODE_HOME -> 268;
            case InputConstants.KEYCODE_END -> 269;
            case InputConstants.KEYCODE_NUMPADENTER -> 335;
            case InputConstants.KEYCODE_SPACE -> 32;
            case InputConstants.KEYCODE_A -> 65;
            case InputConstants.KEYCODE_C -> COPY;
            case InputConstants.KEYCODE_V -> PASTE;
            case InputConstants.KEYCODE_X -> 88;
            case InputConstants.KEYCODE_Y -> 89;
            case InputConstants.KEYCODE_Z -> 90;
            default -> -1;
        };
    }

    public static int sdlKeycode(int key) {
        return switch (key) {
            case InputConstants.KEY_A -> SDLKeycode.SDLK_A;
            case InputConstants.KEY_B -> SDLKeycode.SDLK_B;
            case InputConstants.KEY_C -> SDLKeycode.SDLK_C;
            case InputConstants.KEY_D -> SDLKeycode.SDLK_D;
            case InputConstants.KEY_E -> SDLKeycode.SDLK_E;
            case InputConstants.KEY_F -> SDLKeycode.SDLK_F;
            case InputConstants.KEY_G -> SDLKeycode.SDLK_G;
            case InputConstants.KEY_H -> SDLKeycode.SDLK_H;
            case InputConstants.KEY_I -> SDLKeycode.SDLK_I;
            case InputConstants.KEY_J -> SDLKeycode.SDLK_J;
            case InputConstants.KEY_K -> SDLKeycode.SDLK_K;
            case InputConstants.KEY_L -> SDLKeycode.SDLK_L;
            case InputConstants.KEY_M -> SDLKeycode.SDLK_M;
            case InputConstants.KEY_N -> SDLKeycode.SDLK_N;
            case InputConstants.KEY_O -> SDLKeycode.SDLK_O;
            case InputConstants.KEY_P -> SDLKeycode.SDLK_P;
            case InputConstants.KEY_Q -> SDLKeycode.SDLK_Q;
            case InputConstants.KEY_R -> SDLKeycode.SDLK_R;
            case InputConstants.KEY_S -> SDLKeycode.SDLK_S;
            case InputConstants.KEY_T -> SDLKeycode.SDLK_T;
            case InputConstants.KEY_U -> SDLKeycode.SDLK_U;
            case InputConstants.KEY_V -> SDLKeycode.SDLK_V;
            case InputConstants.KEY_W -> SDLKeycode.SDLK_W;
            case InputConstants.KEY_X -> SDLKeycode.SDLK_X;
            case InputConstants.KEY_Y -> SDLKeycode.SDLK_Y;
            case InputConstants.KEY_Z -> SDLKeycode.SDLK_Z;
            default -> SDLKeycode.SDLK_UNKNOWN;
        };
    }

    public static int modifiers(KeyEvent event) {
        return (event.hasShiftDown() ? 1 : 0)
                | (event.hasControlDownWithQuirk() && !event.hasAltDown() ? 2 : 0)
                | (event.hasAltDown() ? 4 : 0)
                | ((event.modifiers() & InputConstants.MOD_SUPER) != 0 ? 8 : 0);
    }

    static KeyEvent suggestionKey(int key, int physicalKey, int modifiers) {
        int logicalKey = switch (key) {
            case 256 -> SDLKeycode.SDLK_ESCAPE;
            case 258 -> InputConstants.KEYCODE_TAB;
            case 264 -> InputConstants.KEYCODE_DOWN;
            case 265 -> InputConstants.KEYCODE_UP;
            default -> SDLKeycode.SDLK_UNKNOWN;
        };
        return new KeyEvent(physicalKey, logicalKey,
                (modifiers & 1) != 0 ? InputConstants.MOD_SHIFT : 0);
    }
}
