package com.atom.chat.chat;

import com.atom.chat.chat.ConfirmedSkinProfiles.Profile;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/**
 * Guard 0 and identity helpers: deterministic routing by vanilla translation
 * key, plus player-name resolution shared by the capture pipeline.
 *
 * <p>Trimmed port of e33chat's ChatClassifier (MIT, same author).
 */
public final class ChatClassifier {
    public enum Route {
        PLAYER,
        SYSTEM,
        PRIVATE,
        UNKNOWN
    }

    private ChatClassifier() {
    }

    public static String[] nameCandidates(PlayerInfo info) {
        Set<String> out = new LinkedHashSet<>();
        String profile = info.getProfile().name();
        addNameVariants(out, profile);
        Component tab = info.getTabListDisplayName();
        if (tab != null) {
            addNameVariants(out, tab.getString().trim());
        }
        return out.toArray(new String[0]);
    }

    public static void addNameVariants(Set<String> out, String name) {
        if (name == null || name.isEmpty()) {
            return;
        }
        out.add(name);
        String stripped = name.replaceAll("§.", "");
        if (!stripped.isEmpty()) {
            out.add(stripped);
        }
    }

    /**
     * Classifies a vanilla chat message by its translation key.
     *
     * <p>PLAYER covers signed/team player chat; PRIVATE is reserved for future
     * private-message UI; SYSTEM covers vanilla broadcasts that must not be
     * claimed as player chat; anything else is UNKNOWN and may be inspected by
     * the tolerant text fallback.
     */
    public static Route classifyByKey(Component message) {
        return classifyByKey(message, true);
    }

    private static Route classifyByKey(Component message, boolean root) {
        if (message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc) {
            String key = tc.getKey();
            if (isPlayerKey(key)) {
                return Route.PLAYER;
            }
            if (isPrivateKey(key)) {
                return Route.PRIVATE;
            }
            if (isSystemKey(key)) {
                return Route.SYSTEM;
            }
            // An unrecognised key carries no semantic verdict. Continue to
            // component evidence and configured formats before text fallback.
        }
        // FTB wraps its notifications in a literal team/sender prefix. Inspect
        // siblings only after known player/private keys have claimed the line:
        // a player quoting a translated notice is still player chat.
        for (Component sibling : message.getSiblings()) {
            if (classifyByKey(sibling, false) == Route.SYSTEM) return Route.SYSTEM;
        }
        return Route.UNKNOWN;
    }

    /**
     * @return true for vanilla system/broadcast lines that must never be claimed
     *         as player chat (advancements/deaths/joins/admin/emote/commands).
     */
    public static boolean isVanillaBroadcast(Component message) {
        return classifyByKey(message) == Route.SYSTEM;
    }

    /**
     * Xaero-compatible mods share waypoint data as chat with machine prefixes
     * ({@code xaero-waypoint:}, {@code xaero_waypoint:},
     * {@code xaero_waypoint_add:}). These are not human player chat: e33chat
     * routes them to the system channel so they are never claimed as a player
     * bubble and never swallowed as an own echo.
     */
    public static boolean isXaeroWaypointData(String line) {
        if (line == null) {
            return false;
        }
        String text = line;
        if (text.startsWith("<")) {
            int end = text.indexOf("> ");
            if (end >= 0) {
                text = text.substring(end + 2);
            }
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.startsWith("xaero-waypoint:")
                || lower.startsWith("xaero_waypoint:")
                || lower.startsWith("xaero_waypoint_add:");
    }

    private static boolean isPlayerKey(String key) {
        return key.equals("chat.type.text")
                || key.equals("chat.type.team.text")
                || key.equals("chat.type.team.sent");
    }

    private static boolean isPrivateKey(String key) {
        return key.equals("commands.message.display.incoming")
                || key.equals("commands.message.display.outgoing");
    }

    private static boolean isSystemKey(String key) {
        return key.startsWith("ftbteams.message.")
                || key.startsWith("chat.type.advancement.")
                || key.startsWith("death.")
                || key.startsWith("multiplayer.player.")
                || key.startsWith("commands.")
                || key.equals("chat.type.admin")
                || key.equals("chat.type.announcement")
                || key.equals("chat.type.emote");
    }

    /**
     * Resolves a display name to an online PlayerListEntry. Exact match over all
     * name variants first, then longest contained profile/name for decorated
     * names like "[Title]Steve".
     */
    public static PlayerInfo resolveOnlinePlayer(String displayName) {
        var client = Minecraft.getInstance();
        var player = client != null ? client.player : null;
        if (player == null || player.connection == null || displayName == null || displayName.isEmpty()) {
            return null;
        }
        var online = player.connection.getOnlinePlayers();
        PlayerInfo exact = null;
        for (var info : online) if (info.getProfile().name().equalsIgnoreCase(displayName)) {
            if (exact != null && !exact.getProfile().id().equals(info.getProfile().id())) return null;
            exact = info;
        }
        if (exact != null) return exact;
        for (var info : online) for (String cand : nameCandidates(info)) if (cand.equals(displayName)) {
            if (exact != null && !exact.getProfile().id().equals(info.getProfile().id())) return null;
            exact = info;
        }
        if (exact != null) return exact;
        PlayerInfo best = null;
        int bestLen = 0;
        boolean ambiguous = false;
        for (var info : online) {
            for (String cand : nameCandidates(info)) {
                int at = displayName.indexOf(cand);
                boolean bounded = at >= 0 && (at == 0 || !Character.isLetterOrDigit(displayName.charAt(at - 1)) && displayName.charAt(at - 1) != '_')
                        && (at + cand.length() == displayName.length() || !Character.isLetterOrDigit(displayName.charAt(at + cand.length())) && displayName.charAt(at + cand.length()) != '_');
                if (cand.length() >= 3 && cand.length() > bestLen && bounded) {
                    best = info;
                    bestLen = cand.length();
                    ambiguous = false;
                } else if (bounded && cand.length() == bestLen && best != null
                        && !best.getProfile().id().equals(info.getProfile().id())) {
                    ambiguous = true;
                }
            }
        }
        return ambiguous ? null : best;
    }

    public static UUID resolveAccountUuid(String account) {
        if (account == null) return null;
        var client = Minecraft.getInstance(); var network = client == null ? null : client.getConnection();
        UUID found = null;
        if (network != null) for (var info : network.getOnlinePlayers()) if (info.getProfile().name().equalsIgnoreCase(account)) {
            if (found != null && !found.equals(info.getProfile().id())) return null;
            found = info.getProfile().id();
        }
        return found != null ? found : SeenPlayers.findAccountUuid(account);
    }

    public static String profileName(UUID uuid) {
        if (uuid == null) return null;
        String observed = observedProfileName(uuid);
        return observed != null ? observed : SeenPlayers.profileName(uuid);
    }

    static String observedProfileName(UUID uuid) {
        if (uuid == null) return null;
        var client = Minecraft.getInstance();
        var network = client == null ? null : client.getConnection();
        var info = network == null ? null : network.getPlayerInfo(uuid);
        if (info != null) return info.getProfile().name();
        var observed = ConfirmedSkinProfiles.find(uuid);
        if (observed != null && observed.account() != null && !observed.account().isBlank()) {
            return observed.account();
        }
        return null;
    }

    public static UUID resolveUuid(String displayName) {
        PlayerInfo info = resolveOnlinePlayer(displayName);
        if (info != null) {
            return info.getProfile().id();
        }
        // Offline player: recover the UUID from the once-seen memory so their
        // bubbles keep the real identity (and skin via the name cache).
        return SeenPlayers.findUuid(displayName);
    }
}
