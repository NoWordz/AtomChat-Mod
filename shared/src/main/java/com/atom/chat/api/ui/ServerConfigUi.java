package com.atom.chat.api.ui;

import io.github.humbleui.skija.Path;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Presentation contributions to the server configuration screen and its subpages. */
public final class ServerConfigUi {
    public enum Scope { HOSTING, PACK, TEMPLATES, PHRASES, PHRASE, TEMPLATE, EMOTES, IMAGE, TEMPLATE_GUIDE, MESSAGES }
    public sealed interface Group permits HostGroup, Section {}
    public sealed interface Row permits HostRow, Line {}
    public enum HostGroup implements Group { KEEP }
    public enum HostRow implements Row { KEEP }

    public record Section(String titleKey, Path icon) implements Group {
        public Section { Objects.requireNonNull(titleKey); Objects.requireNonNull(icon); }
    }

    /** An information row or an action owned by the add-on. It has no server write access. */
    public record Line(String titleKey, String descriptionKey, Runnable onClick) implements Row {
        public Line { Objects.requireNonNull(titleKey); }

        public Line(String titleKey, String descriptionKey) {
            this(titleKey, descriptionKey, null);
        }

        public void activate() {
            if (onClick == null) return;
            try {
                onClick.run();
            } catch (RuntimeException failure) {
                LOGGER.log(System.Logger.Level.WARNING, "Server settings add-on action failed", failure);
            }
        }
    }

    private static final System.Logger LOGGER = System.getLogger(ServerConfigUi.class.getName());
    private record Slots(UiContributions<Group> groups, Map<String, UiContributions<Row>> rows) {}
    private static final Map<Scope, Slots> SCOPES = new EnumMap<>(Scope.class);
    static {
        for (Scope scope : Scope.values()) SCOPES.put(scope, new Slots(new UiContributions<>(), new ConcurrentHashMap<>()));
    }

    private ServerConfigUi() {}

    public static UiContributions<Group> groups(Scope scope) {
        return SCOPES.get(Objects.requireNonNull(scope)).groups();
    }

    public static UiContributions<Row> rows(Scope scope, String groupId) {
        new UiContributions.Entry<>(groupId, HostRow.KEEP);
        return SCOPES.get(Objects.requireNonNull(scope)).rows()
                .computeIfAbsent(groupId, ignored -> new UiContributions<>());
    }

    public static boolean hasEdits(Scope scope) {
        var slots = SCOPES.get(Objects.requireNonNull(scope));
        return slots.groups().hasEdits() || slots.rows().values().stream().anyMatch(UiContributions::hasEdits);
    }

    public static String builtInGroup(String name) { return "atomchat:server/group/" + normalize(name); }
    public static String builtInRow(String name) { return "atomchat:server/row/" + normalize(name); }

    private static String normalize(String name) {
        return name.toLowerCase(java.util.Locale.ROOT).replace(':', '/');
    }
}
