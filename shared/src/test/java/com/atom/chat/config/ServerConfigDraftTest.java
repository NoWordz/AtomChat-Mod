package com.atom.chat.config;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.util.List;

class ServerConfigDraftTest {
    @Test void historyOptionsAreIndependentAndSurviveAdminRoundTrip() {
        var draft = new ServerConfigDraft(1, ServerConfigValues.of(new AtomChatServerConfig()));
        assertFalse(draft.enabled("historySave"));
        assertFalse(draft.enabled("historyDistribute"));
        assertEquals("10000", draft.text("historyLimit"));
        assertEquals("100", draft.text("historyCount"));
        draft.toggle("historyDistribute");
        assertFalse(draft.enabled("historySave"));
        assertTrue(draft.enabled("historyDistribute"));
        draft.text("historyCount", "0");
        assertEquals(ServerConfigValues.ERR_RANGE, draft.validation());
        draft.text("historyCount", "501");
        assertEquals(ServerConfigValues.ERR_RANGE, draft.validation());
        draft.text("historyCount", "500");
        assertNull(draft.validation());
        draft.text("historyCount", "37");
        draft.text("historyLimit", "500");
        assertTrue(draft.beginSave(100));
        var sent = AdminProtocol.JSON.toJson(draft.values());
        var received = AdminProtocol.JSON.fromJson(sent, ServerConfigValues.class).sanitize();
        var saved = received.applyTo(new AtomChatServerConfig());
        assertEquals(draft.values(), ServerConfigValues.of(saved));
        draft.confirm(2, ServerConfigValues.of(saved));
        assertTrue(draft.enabled("historyDistribute"));
        assertEquals("37", draft.text("historyCount"));
        assertEquals("500", draft.text("historyLimit"));
        assertFalse(draft.dirty());
    }
    private ServerConfigValues values(String name) {
        return new ServerConfigValues(true, true, 1024, 64, 64, 7, 1000, 20, 8, name, List.of("hello"));
    }
    @Test void chipsShareOneDraftAndSuccessRequiresAuthoritativeSnapshot() {
        var draft = new ServerConfigDraft(4, values("old"));
        draft.text("packName", " new ");
        assertTrue(draft.dirty());
        assertEquals(" new ", draft.values().packName());
        assertTrue(draft.beginSave(100));
        draft.result(true, "");
        assertTrue(draft.saving());
        assertTrue(draft.dirty());
        draft.confirm(5, values("new"));
        assertFalse(draft.saving());
        assertFalse(draft.dirty());
        assertEquals(5, draft.version());
        assertEquals("new", draft.text("packName"));
        draft.text("packName", "next");
        assertTrue(draft.beginSave(200));
    }
    @Test void failureAndInvalidInputKeepTheDraft() {
        var draft = new ServerConfigDraft(1, values("old"));
        draft.text("maxFileKb", "oops");
        assertNull(draft.values());
        assertFalse(draft.beginSave(100));
        draft.text("maxFileKb", "12");
        assertTrue(draft.beginSave(100));
        draft.result(false, "conflict");
        assertFalse(draft.saving());
        assertEquals("12", draft.text("maxFileKb"));
        assertEquals("conflict", draft.error());
        assertTrue(draft.dirty());
    }
    @Test void editsCannotChangeTheInFlightSubmission() {
        var draft = new ServerConfigDraft(1, values("old"));
        draft.text("packName", "new");
        draft.beginSave(100);
        draft.text("packName", "later");
        assertEquals("new", draft.text("packName"));
        draft.timeout(10_101);
        assertTrue(draft.saving()); // A bounded chunked import can take longer than ten seconds.
        draft.timeout(120_101);
        assertFalse(draft.saving());
        assertTrue(draft.dirty());
        assertEquals("timeout", draft.error());
    }
}
