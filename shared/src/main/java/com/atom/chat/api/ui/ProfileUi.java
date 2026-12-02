package com.atom.chat.api.ui;

import java.util.EnumMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

/** Client-side slots for AtomChat's personal page and player profile details. */
public final class ProfileUi {
    public enum Scope { SELF, DETAIL }
    public enum ActionArea { IDENTITY, AVATAR_MENU }

    public static final String INTRO = "atomchat:profile/intro";
    public static final String STATS = "atomchat:profile/stats";
    public static final String INFORMATION = "atomchat:profile/information";
    public static final String IDENTITY = "atomchat:profile/identity";
    public static final String ROLE = "atomchat:profile/role";
    public static final String SERVER = "atomchat:profile/server";
    public static final String COPY_UUID = "atomchat:profile/copy_uuid";
    public static final String CHANGE_AVATAR = "atomchat:profile/change_avatar";
    public static final String RESTORE_SKIN = "atomchat:profile/restore_skin";

    public sealed interface Block permits OriginalBlock, TextBlock {}
    public enum OriginalBlock implements Block { KEEP }

    /** The caller supplies display text, which may already be translated. */
    public record TextBlock(String title, String description) implements Block {
        public TextBlock {
            Objects.requireNonNull(title);
            Objects.requireNonNull(description);
        }
    }

    public record InfoRow(String label, String value) {
        public InfoRow {
            Objects.requireNonNull(label);
            Objects.requireNonNull(value);
        }
    }

    public sealed interface Action permits OriginalAction, Button {}
    public enum OriginalAction implements Action { KEEP }

    /** Identity of the profile that was clicked. The UUID may be unavailable. */
    public record Subject(UUID playerId, String name) {
        public Subject { Objects.requireNonNull(name); }
    }

    /** Runs on the client thread with the viewed subject. */
    public record Button(String label, Consumer<Subject> onClick) implements Action {
        public Button {
            Objects.requireNonNull(label);
            Objects.requireNonNull(onClick);
        }

        public void activate(Subject subject) {
            try {
                onClick.accept(subject);
            } catch (RuntimeException error) {
                LOGGER.log(System.Logger.Level.WARNING, "Profile add-on action failed", error);
            }
        }
    }

    private static final System.Logger LOGGER = System.getLogger(ProfileUi.class.getName());
    private static final List<UiContributions.Entry<Block>> BUILT_IN_BLOCKS = List.of(
            new UiContributions.Entry<>(INTRO, OriginalBlock.KEEP),
            new UiContributions.Entry<>(STATS, OriginalBlock.KEEP),
            new UiContributions.Entry<>(INFORMATION, OriginalBlock.KEEP),
            new UiContributions.Entry<>(IDENTITY, OriginalBlock.KEEP));
    private static final List<UiContributions.Entry<Action>> IDENTITY_ACTIONS = List.of(
            new UiContributions.Entry<>(COPY_UUID, OriginalAction.KEEP));
    private static final List<UiContributions.Entry<Action>> AVATAR_ACTIONS = List.of(
            new UiContributions.Entry<>(CHANGE_AVATAR, OriginalAction.KEEP),
            new UiContributions.Entry<>(RESTORE_SKIN, OriginalAction.KEEP));

    private record Slots(UiContributions<Block> blocks, UiContributions<InfoRow> information,
                         UiContributions<Action> identity, UiContributions<Action> avatarMenu) {
        Slots() {
            this(new UiContributions<>(), new UiContributions<>(), new UiContributions<>(), new UiContributions<>());
        }
    }

    private static final EnumMap<Scope, Slots> SLOTS = new EnumMap<>(Scope.class);
    static {
        for (Scope scope : Scope.values()) SLOTS.put(scope, new Slots());
    }

    private ProfileUi() {}

    public static UiContributions<Block> blocks(Scope scope) {
        return slots(scope).blocks();
    }

    public static UiContributions<InfoRow> information(Scope scope) {
        return slots(scope).information();
    }

    /** Avatar menu contributions are displayed only when the host permits avatar editing. */
    public static UiContributions<Action> actions(Scope scope, ActionArea area) {
        Slots slots = slots(scope);
        return switch (area) {
            case IDENTITY -> slots.identity();
            case AVATAR_MENU -> slots.avatarMenu();
        };
    }

    public static List<UiContributions.Entry<Block>> resolveBlocks(Scope scope, boolean extensionsEnabled) {
        var edits = blocks(scope);
        if (!extensionsEnabled || !edits.hasEdits()) return BUILT_IN_BLOCKS;
        return edits.resolve(BUILT_IN_BLOCKS).stream()
                .filter(entry -> entry.value() != OriginalBlock.KEEP || BUILT_IN_BLOCKS.contains(entry))
                .toList();
    }

    public static List<UiContributions.Entry<InfoRow>> resolveInformation(
            Scope scope, List<UiContributions.Entry<InfoRow>> defaults, boolean extensionsEnabled) {
        return extensionsEnabled ? information(scope).resolve(defaults) : List.copyOf(defaults);
    }

    public static List<UiContributions.Entry<Action>> resolveActions(
            Scope scope, ActionArea area, boolean extensionsEnabled) {
        List<UiContributions.Entry<Action>> defaults = switch (area) {
            case IDENTITY -> IDENTITY_ACTIONS;
            case AVATAR_MENU -> AVATAR_ACTIONS;
        };
        var edits = actions(scope, area);
        if (!extensionsEnabled || !edits.hasEdits()) return defaults;
        return edits.resolve(defaults).stream()
                .filter(entry -> entry.value() != OriginalAction.KEEP || defaults.contains(entry))
                .toList();
    }

    private static Slots slots(Scope scope) {
        return SLOTS.get(Objects.requireNonNull(scope));
    }
}
