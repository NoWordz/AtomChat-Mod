package com.atom.chat.chat;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Stable reference to a chat partner. UUID wins when known (online/captured
 * routes); the clean real profile name is always kept for command sending and
 * skin/name lookup fallback.
 */
public record PlayerRef(UUID uuid, String name) {
    private static final UUID NIL_UUID = new UUID(0L, 0L);

    public PlayerRef {
        uuid = uuid != null && uuid.equals(NIL_UUID) ? null : uuid;
        name = clean(name);
    }

    public static PlayerRef of(UUID uuid, String name) {
        return new PlayerRef(uuid, name);
    }

    /** Formatting-only roster entries have no conversation or command target. */
    public static java.util.Optional<PlayerRef> namedProfile(UUID uuid, String rawName) {
        return java.util.Optional.of(of(uuid, rawName)).filter(ref -> ref.realName() != null);
    }

    /** Resolve the actual command name from this connection's roster. */
    public <T> PlayerRef online(Iterable<T> roster, Function<T, UUID> playerUuid, Function<T, String> playerName) {
        PlayerRef found = null;
        for (T player : roster) {
            UUID observedUuid = playerUuid.apply(player);
            String observedName = playerName.apply(player);
            boolean match = uuid != null ? uuid.equals(observedUuid) : name != null && name.equalsIgnoreCase(observedName);
            if (!match || observedName == null || observedName.isBlank()) continue;
            if (found != null && (!Objects.equals(found.uuid(), observedUuid)
                    || !found.realName().equalsIgnoreCase(observedName))) return null;
            found = PlayerRef.of(observedUuid, observedName);
        }
        return found;
    }

    /** UUID is the stable conversation key, with a case-insensitive fallback for name-only references. */
    public String key() {
        if (uuid != null) return "u:" + uuid;
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        return "n:" + n;
    }

    /** The real profile name to use in commands ({@code /msg}, {@code /tp}, ...). */
    public String realName() {
        return name;
    }

    public String displayName() {
        return name != null ? name : "";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof PlayerRef other)) {
            return false;
        }
        return key().equals(other.key());
    }

    @Override
    public int hashCode() {
        return Objects.hash(key());
    }

    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String stripped = s.replaceAll("§.", "");
        return stripped.isBlank() ? null : stripped.trim();
    }
}
