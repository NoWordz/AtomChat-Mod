package com.atom.chat.card;

import com.atom.chat.api.card.BuiltInCardParsers;
import com.atom.chat.api.card.ShareCard;
import com.atom.chat.api.card.UniversalCardMatcher;

import java.util.regex.Pattern;

/** An adapted Xaero-format message can carry Diorama's own client-side editor link. */
final class DioramaWaypoint {
    private static final Pattern ADD = Pattern.compile(
            "/diorama waypoint add (-?[0-9]{1,9}) (-?[0-9]{1,5}) (-?[0-9]{1,9}) (?:[0-9]|1[0-5]) "
                    + "\"([a-z0-9_.-]+:[a-z0-9_./-]+)\" \"[^\"\\\\]{0,20}\" (.+)");

    private DioramaWaypoint() {}

    static String verifiedLink(ShareCard card) {
        var location = card.location();
        if (location == null) return null;
        String command = location.nativeAddCommand();
        // Only the original RUN_COMMAND is eligible. Text and serialized cards cannot grant this.
        if (!card.isNativeClickCommand(command) || UniversalCardMatcher.isDangerousCommand(command)) return null;
        var match = ADD.matcher(command);
        if (!match.matches() || Integer.parseInt(match.group(1)) != location.x()
                || Integer.parseInt(match.group(2)) != location.y() || Integer.parseInt(match.group(3)) != location.z()
                || !match.group(4).equals(location.dimension())
                || !BuiltInCardParsers.sanitizeLabel(match.group(5), 32).equals(location.name())) return null;
        return command;
    }
}
