package com.atom.chat.history;

import com.atom.chat.config.ServerConfigValues.History;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ServerHistoryTest {
    @Test void switchingStorageNeverPersistsVolatileRowsOrLosesOnlineHistory() throws Exception {
        var memory = new History(false,true,10,5);
        var saved = new History(true,true,10,5);
        try (var log = new ServerHistory(world)) {
            log.record(memory,UUID.randomUUID(),line("volatile"));
            log.record(saved,UUID.randomUUID(),line("saved"));
            assertEquals(2,log.recent(saved).size());
            log.record(memory,UUID.randomUUID(),line("volatile2"));
            assertEquals(3,log.recent(memory).size());
            assertEquals(List.of("volatile","saved","volatile2"),log.recent(saved).stream().map(r->r.entry().contentText).toList());
        }
        try (var log = new ServerHistory(world)) {
            assertEquals(List.of("saved"),log.recent(saved).stream().map(r->r.entry().contentText).toList());
        }
    }
    @TempDir Path world;
    @Test void emptyServerFallbackOnlyAcceptsJoinAnnouncements() {
        assertTrue(ServerHistory.joinEvent("multiplayer.player.joined"));
        assertTrue(ServerHistory.joinEvent("multiplayer.player.joined.renamed"));
        assertFalse(ServerHistory.joinEvent("multiplayer.player.left"));
        assertFalse(ServerHistory.joinEvent("commands.message.display.incoming"));
    }
    private HistoryStore.Entry line(String message) {
        return new HistoryStore.Entry(1234,false,null,false,true,null,null,null,null,null,message,
                "{\"text\":\"" + message + "\",\"bold\":true}");
    }
    @Test void cardSurvivesDiskAndRemoteDecoding() throws Exception {
        var settings = new History(true,true,10,2);
        var card = com.atom.chat.api.card.ShareCard.general("public title").build();
        try (var log = new ServerHistory(world)) {
            log.record(settings,UUID.randomUUID(),line("text").withCard(card));
        }
        try (var log = new ServerHistory(world)) {
            var row = ServerHistory.Row.decode(log.recent(settings).get(0).encode());
            assertEquals("public title",row.entry().card().title());
        }
    }
    @Test void volatileReplayNeverTouchesDisk() throws Exception {
        var settings = new History(false,true,10,2);
        try (var log = new ServerHistory(world)) {
            log.record(settings,UUID.randomUUID(),line("a"));
            var id = UUID.randomUUID();
            log.record(settings,id,line("b"));
            log.record(settings,id,line("b"));
            assertEquals(2,log.recent(settings).size());
            log.record(settings,UUID.randomUUID(),line("c"));
            assertEquals("b",log.recent(settings).get(0).entry().contentText);
        }
        try (var log = new ServerHistory(world); var files = Files.list(world)) {
            assertTrue(log.recent(settings).isEmpty());
            assertEquals(0,files.count());
        }
    }
    @Test void persistentTailAndPrivateBoundary() throws Exception {
        var save = new History(true,false,2,1);
        try (var log = new ServerHistory(world)) {
            for (var body : List.of("a","b","c")) log.record(save,UUID.randomUUID(),line(body));
            assertTrue(log.recent(save).isEmpty());
            var secret = new HistoryStore.Entry(1,true,"peer",false,false,null,null,null,null,null,"secret",null);
            assertThrows(IllegalArgumentException.class, () -> log.record(save,UUID.randomUUID(),secret));
        }
        var rows = Files.readAllLines(world.resolve("atomchat/history.jsonl"));
        assertEquals(2,rows.size());
        assertEquals("b",HistoryStore.fromLine(rows.get(0)).contentText);
        try (var log = new ServerHistory(world)) {
            var recent = log.recent(new History(true,true,2,1));
            assertEquals(1,recent.size());
            assertEquals(line("c").componentJson,recent.get(0).entry().componentJson);
        }
    }
}
