package com.atom.chat.render;

/** The old render path is available to the paired game replay. */
public final class RenderBatching {
    private static volatile boolean enabled = !Boolean.getBoolean("atomchat.replay.legacyRendering");

    private RenderBatching() {}

    public static boolean enabled() {
        return enabled;
    }
}
