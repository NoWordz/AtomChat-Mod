package com.atom.chat.api.ui;

import com.atom.chat.chat.PlayerRef;
import io.github.humbleui.skija.Path;

import java.util.EnumMap;
import java.util.Objects;
import java.util.function.Consumer;

/** Actions for message, avatar and conversation-player menus. */
public final class ContextMenuUi {
    public enum Scope { BUBBLE, AVATAR, PLAYER_CARD }
    public sealed interface Action permits HostAction, Button {}
    public enum HostAction implements Action { KEEP }
    public record Subject(Scope scope, PlayerRef player) {}

    public record Button(String labelKey, Path icon, Consumer<Subject> onClick) implements Action {
        public Button {
            Objects.requireNonNull(labelKey);
            Objects.requireNonNull(icon);
            Objects.requireNonNull(onClick);
        }

        public void activate(Subject subject) {
            try {
                onClick.accept(subject);
            } catch (RuntimeException failure) {
                LOGGER.log(System.Logger.Level.WARNING, "Context menu action failed", failure);
            }
        }
    }

    private static final System.Logger LOGGER = System.getLogger(ContextMenuUi.class.getName());
    private static final EnumMap<Scope, UiContributions<Action>> SLOTS = new EnumMap<>(Scope.class);
    static {
        for (Scope scope : Scope.values()) SLOTS.put(scope, new UiContributions<>());
    }

    private ContextMenuUi() {}

    public static UiContributions<Action> actions(Scope scope) {
        return SLOTS.get(Objects.requireNonNull(scope));
    }

    public static String builtIn(String name) {
        return "atomchat:context/" + name;
    }
}
