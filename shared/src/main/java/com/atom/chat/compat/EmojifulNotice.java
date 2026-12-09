package com.atom.chat.compat;

import com.atom.chat.platform.Platform;

import java.util.function.Consumer;

/** Emits the local installation notice once per client launch. */
public final class EmojifulNotice {
    private static boolean shown;

    private EmojifulNotice() {}

    public static void showOnce(Consumer<String> show) {
        if (shown || !Platform.isModLoaded("emojiful")) return;
        show.accept("atomchat.compat.emojiful");
        shown = true;
    }
}
