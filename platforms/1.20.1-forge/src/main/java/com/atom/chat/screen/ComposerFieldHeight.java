package com.atom.chat.screen;

import net.minecraft.client.gui.components.EditBox;

/** Sizes the vanilla IME input field on the 1.20.1 chat screen. */
final class ComposerFieldHeight {
    private ComposerFieldHeight() {}

    static void set(EditBox input, int height) {
        input.setHeight(height);
    }
}
