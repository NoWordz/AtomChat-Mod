package com.atom.chat.chat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PlayerRefTest {
    @Test void rosterFiltersNamesAfterRemovingFormattingBeforeSorting() {
        var id = UUID.randomUUID();
        assertTrue(PlayerRef.namedProfile(id, "§a §r").isEmpty());
        assertEquals("Alex", PlayerRef.namedProfile(id, "§aAlex").orElseThrow().realName());
        assertEquals(id, PlayerRef.of(id, null).uuid());
    }
    @Test
    void nilUuidNormalizesToNull() {
        PlayerRef ref = new PlayerRef(new UUID(0L, 0L), "Steve");
        assertNull(ref.uuid());
        assertEquals("n:steve", ref.key());
    }

    @Test
    void aKnownUuidDistinguishesNameReuseAndSurvivesRename() {
        UUID uuid = UUID.randomUUID();
        PlayerRef a = new PlayerRef(uuid, "Steve");
        PlayerRef b = new PlayerRef(null, "Steve");
        assertNotEquals(a.key(), b.key());
        assertNotEquals(a, b);
        assertEquals(a, new PlayerRef(uuid, "Steve2"));
        assertNotEquals(a, new PlayerRef(UUID.randomUUID(), "Steve"));
    }

    @Test
    void commandRecipientUsesCurrentAccountAndNeverBorrowsAReusedName() {
        var original = PlayerRef.of(UUID.randomUUID(), "Steve");
        var newOwner = PlayerRef.of(UUID.randomUUID(), "Steve");
        var renamed = PlayerRef.of(original.uuid(), "Steve2");
        assertEquals("Steve2", original.online(List.of(newOwner, renamed), PlayerRef::uuid, PlayerRef::realName).realName());
        assertNull(original.online(List.of(newOwner), PlayerRef::uuid, PlayerRef::realName));
        assertNull(PlayerRef.of(null, null).online(List.of(newOwner), PlayerRef::uuid, PlayerRef::realName));
    }

    @Test
    void nameKeyIsCaseInsensitive() {
        assertEquals(new PlayerRef(null, "Steve").key(), new PlayerRef(null, "steve").key());
    }
}
