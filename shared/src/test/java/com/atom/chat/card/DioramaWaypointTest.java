package com.atom.chat.card;

import com.atom.chat.api.card.BuiltInCardParsers;
import com.atom.chat.api.card.CardWireCodec;
import com.atom.chat.api.card.ShareCard;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DioramaWaypointTest {
    private static final String WAYPOINT =
            "<Player> xaero-waypoint:Home:H:12:65:34:1:false:0:Internal-overworld-waypoints [Add]";
    private static final String LINK = "/diorama waypoint add 12 65 34 1 \"minecraft:overworld\" \"H\" Home";

    private static ShareCard withClick(String command) {
        return BuiltInCardParsers.parseXaeroWaypoint(WAYPOINT, command).withNativeClickCommands(List.of(command));
    }

    @Test void preservesTheOriginalLocalActionButNeverConfersItOnOtherCards() {
        var live = withClick(LINK);
        assertEquals(LINK, DioramaWaypoint.verifiedLink(live));
        assertNull(DioramaWaypoint.verifiedLink(CardWireCodec.decodeCard(CardWireCodec.encodeCard(live))));
        assertNull(DioramaWaypoint.verifiedLink(BuiltInCardParsers.parseXaeroWaypoint(WAYPOINT, LINK)));
        assertNull(DioramaWaypoint.verifiedLink(BuiltInCardParsers.parseXaeroWaypoint(WAYPOINT, "")));
    }

    @Test void rejectsMismatchedAndUnrelatedCommandsEvenWhenTheOriginalComponentHadAClick() {
        for (String bad : List.of(LINK.replace(" 12 ", " 13 "), LINK.replace("overworld", "the_nether"),
                LINK.replace("Home", "Elsewhere"), LINK.replace(" 65 ", " 99999999999 "),
                LINK + "\n/say extra", "/say unrelated", "/xaero_waypoint_add:Home")) {
            assertNull(DioramaWaypoint.verifiedLink(withClick(bad)), bad);
        }
    }
}
