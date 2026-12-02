package com.atom.chat.api.ui;

import io.github.humbleui.skija.Path;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntSupplier;

/** Ordered channel and foldable-group contributions to the chat home page. */
public final class ConversationUi {
    public static final String PUBLIC = "atomchat:public";
    public static final String PRIVATE = "atomchat:private";
    private static final System.Logger LOGGER = System.getLogger(ConversationUi.class.getName());
    private static final UiContributions<Item> ROOT = new UiContributions<>();
    private static final Map<String, UiContributions<Member>> GROUPS = new ConcurrentHashMap<>();

    public sealed interface Item permits Member, Group {}
    public sealed interface Member extends Item permits Channel, HostRow {}

    /** The existing host row associated with the ID of this contribution. */
    public enum HostRow implements Member { INSTANCE }

    public record Channel(String titleKey, String summaryKey, Path icon, String pageId,
                          IntSupplier unread) implements Member {
        public Channel {
            Objects.requireNonNull(titleKey);
            new UiContributions.Entry<>(pageId, Boolean.TRUE);
            Objects.requireNonNull(unread);
        }

        public Channel(String titleKey, Path icon, String pageId) {
            this(titleKey, null, icon, pageId, () -> 0);
        }

        /** A page with a revoked session provides neither an entry nor a click target. */
        public boolean available() {
            return NavigationUi.page(pageId) != null;
        }

        public int unreadCount() {
            try {
                return Math.max(0, unread.getAsInt());
            } catch (RuntimeException failure) {
                LOGGER.log(System.Logger.Level.WARNING, "Could not read channel count for " + pageId, failure);
                return 0;
            }
        }
    }

    public record Group(String titleKey, Path icon, boolean initiallyExpanded) implements Item {
        public Group {
            Objects.requireNonNull(titleKey);
            Objects.requireNonNull(icon);
        }
    }

    private ConversationUi() {}

    public static UiContributions<Item> items() {
        return ROOT;
    }

    public static UiContributions<Member> members(String groupId) {
        new UiContributions.Entry<>(groupId, Boolean.TRUE);
        return GROUPS.computeIfAbsent(groupId, ignored -> new UiContributions<>());
    }

    public static String player(String profileName) {
        String normalized = profileName.toLowerCase(java.util.Locale.ROOT);
        if (normalized.matches("[a-z0-9_]+")) return "atomchat:player/" + normalized;
        return "atomchat:player/utf8/" + java.util.HexFormat.of()
                .formatHex(normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public static String serverChannel(String backend, String channel) {
        return "atomchat:server/" + backend + "/" + channel;
    }
}
