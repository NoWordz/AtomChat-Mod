package com.atom.chat.profile;

/** Session timing is needed at join, before any native-backed page can be loaded. */
public final class ProfileSession {
    private static volatile long startedAt;
    private ProfileSession() {}
    public static void noteJoin() { startedAt = System.currentTimeMillis(); }
    public static long startedAt() { return startedAt; }
}
