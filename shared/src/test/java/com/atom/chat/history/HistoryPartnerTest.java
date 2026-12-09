package com.atom.chat.history;

import com.atom.chat.chat.NativeMessageMeta;
import com.atom.chat.chat.PlayerRef;
import com.atom.chat.history.HistoryStore.Entry;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class HistoryPartnerTest {
    private static final UUID SELF = UUID.fromString("00112233-4455-6677-8899-aabbccddeeff");
    private static final UUID REMOTE = UUID.fromString("6ff41e13-0a0c-4777-94f8-748b60e796c5");

    @Test
    void outgoingPeerNameSurvivesRoundTripAndRedaction() {
        Entry outgoing = new Entry(42, true, REMOTE.toString(), true, false, null, null,
                SELF.toString(), "Local", "Local", "fixture", null, null, null, NativeMessageMeta.UNKNOWN, "Remote_7");
        Entry read = HistoryStore.fromLine(HistoryStore.toLine(outgoing));
        assertEquals("Remote_7", HistoryStore.partner(read, HistoryStore.peerNames(List.of(read))).realName());
        assertEquals("Local", read.profileName);
        assertEquals("Remote_7", HistoryStore.fromLine(HistoryStore.toLine(HistoryStore.deleted(read))).peerName);
    }

    @Test
    void legacyOutgoingUsesTheOtherPlayersVerifiedAccountFromHistory() {
        Entry outgoing = legacy(REMOTE, true, SELF, "Local");
        Entry incoming = legacy(REMOTE, false, REMOTE, "Remote_7");
        var names = HistoryStore.peerNames(List.of(outgoing, incoming));

        assertEquals("Remote_7", HistoryStore.partner(outgoing, names).realName());
        assertEquals(HistoryStore.partner(incoming, names), HistoryStore.partner(outgoing, names));
    }

    @Test
    void missingOrConflictingLegacyPeerNameRetainsOnlyTheUuid() {
        Entry outgoing = legacy(REMOTE, true, SELF, "Local");
        var unknown = HistoryStore.partner(outgoing, HistoryStore.peerNames(List.of(outgoing)));
        assertEquals(REMOTE, unknown.uuid());
        assertNull(unknown.realName());
        assertNotEquals(unknown.key(), PlayerRef.of(SELF, null).key());

        var conflicting = HistoryStore.peerNames(List.of(outgoing,
                legacy(REMOTE, false, REMOTE, "First"),
                legacy(REMOTE, false, REMOTE, "Second")));
        assertNull(HistoryStore.partner(outgoing, conflicting).realName());
    }

    @Test
    void oldNameOwnershipRemainsAmbiguousAfterTheOriginalOwnerRenames() {
        UUID nextOwner = UUID.fromString("974c91d4-437c-4843-879d-76fb201f5b8f");
        Entry oldNameOnly = new Entry(42, true, "Alice", true, false, null, null,
                SELF.toString(), "Local", "Local", "fixture", null);
        var history = List.of(oldNameOnly, legacy(REMOTE, false, REMOTE, "Alice"),
                legacy(REMOTE, false, REMOTE, "Alicia"), legacy(nextOwner, false, nextOwner, "Alice"));
        PlayerRef unresolved = HistoryStore.partner(oldNameOnly, HistoryStore.peerNames(history));
        assertNull(unresolved.uuid());
        assertEquals("Alice", unresolved.realName());

        // Retention or another save can leave only the new owner's rows.
        Entry reloaded = HistoryStore.fromLine(HistoryStore.toLine(oldNameOnly));
        var onlyCurrentOwner = HistoryStore.peerNames(List.of(reloaded, legacy(nextOwner, false, nextOwner, "Alice")));
        assertNull(HistoryStore.partner(reloaded, onlyCurrentOwner).uuid());
        assertEquals("Alice", HistoryStore.partner(reloaded, onlyCurrentOwner).realName());
    }

    private static Entry legacy(UUID partner, boolean own, UUID sender, String account) {
        return new Entry(42, true, partner.toString(), own, false, null, null,
                sender.toString(), account, account, "fixture", null, null, null, NativeMessageMeta.UNKNOWN);
    }
}
