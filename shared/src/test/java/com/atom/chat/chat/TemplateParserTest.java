package com.atom.chat.chat;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class TemplateParserTest {
    @Test void trChatSampleOnlySubstitutesMarkedTextAndNeverInfersIdentity() {
        String server = "「 登陆大厅 」";
        String display = server + "[ 万年鸽王服主 ] xll_x66";
        String raw = display + " ➤ 1";
        var kind = MessageTemplate.Kind.PUBLIC;
        var body = new TemplateParser.Span(raw.length() - 1, raw.length());
        assertEquals("sample_missing", TemplateParser.fromSample(kind, raw, Map.of()).error());
        var partial = TemplateParser.fromSample(kind, raw, Map.of(
                "display", new TemplateParser.Span(0, server.length()), "message", body));
        assertEquals("{display}[ 万年鸽王服主 ] xll_x66 ➤ {message}", partial.format());
        String other = "「 h_h 」[ 新秀 ] xll_x77 ➤ 12:34";
        assertEquals(TemplateParser.State.NO_MATCH, TemplateParser.preview(rule(partial.format()), other).state());
        var whole = TemplateParser.fromSample(kind, raw, Map.of(
                "display", new TemplateParser.Span(0, display.length()), "message", body));
        assertEquals("{display} ➤ {message}", whole.format());
        assertEquals(Map.of("display", "「 h_h 」[ 新秀 ] xll_x77", "message", "12:34"),
                TemplateParser.preview(rule(whole.format()), other).match().fields());
    }

    private MessageTemplate rule(String format){return new MessageTemplate("test","Test",MessageTemplate.Kind.PUBLIC,format,true);}
    @Test void nicknameDoesNotRequireAnAccountPlaceholder(){
        var preview=TemplateParser.preview(rule("[{channel}] {display}: {message}"),"[Hub] 云狐:  hi 😀 ");
        assertEquals(TemplateParser.State.MATCH,preview.state());
        assertEquals("云狐",preview.match().fields().get("display"));
        assertEquals(" hi 😀 ",preview.match().fields().get("message"));
        assertFalse(preview.match().fields().containsKey("sender"));
    }
    @Test void extractsColdUnknownAccountAndOffsetsWithoutInventingUuid(){
        var p=TemplateParser.preview(rule("[{channel}] {sender}: {message}"),"[全服] Stranger: 晚上好😀");
        assertEquals(TemplateParser.State.MATCH,p.state());assertEquals("Stranger",p.match().fields().get("sender"));
        assertNull(p.match().fields().get("uuid"));assertEquals("晚上好😀",p.match().fields().get("message"));
        var span=p.match().spans().get("message");assertEquals("晚上好😀","[全服] Stranger: 晚上好😀".substring(span.start(),span.end()));
    }
    @Test void ambiguousSplitsAndMultipleRulesNeverPickTheFirst(){
        assertEquals(TemplateParser.State.AMBIGUOUS,TemplateParser.preview(rule("{sender}{message}"),"Alicehello").state());
        var incoming=new MessageTemplate("in","in",MessageTemplate.Kind.INCOMING,"{sender}: {message}",true);
        assertEquals(TemplateParser.State.AMBIGUOUS,TemplateParser.match(List.of(rule("{sender}: {message}"),incoming),"Alice: hello").state());
    }
    @Test void validatesDirectionsUnknownFieldsAndDisabledRules(){
        assertNotNull(rule("{typo}: {message}").validate());assertNotNull(rule("{sender}: {sender} {message}").validate());
        var out=new MessageTemplate("out","out",MessageTemplate.Kind.OUTGOING,"我 -> {target}: {message}",true);
        assertNull(out.validate());assertEquals("Bob",TemplateParser.preview(out,"我 -> Bob: hi").match().fields().get("target"));
        assertEquals(TemplateParser.State.NO_MATCH,TemplateParser.match(List.of(new MessageTemplate("x","x",MessageTemplate.Kind.PUBLIC,"{sender}: {message}",false)),"Alice: hi").state());
    }
    @Test void trChatPrivateTemplatesCaptureDecoratedRecipientsInBothDirections() {
        for (var kind : List.of(MessageTemplate.Kind.INCOMING, MessageTemplate.Kind.OUTGOING)) {
            String arrow = kind == MessageTemplate.Kind.INCOMING ? "➥" : "➦";
            String format = "[{display} " + arrow + " {target}] {message}";
            String sample = "[Red Fox " + arrow + " Blue　Fox] a: b";
            var template = new MessageTemplate("private", "Private", kind, format, true);

            var preview = TemplateParser.preview(template, sample);

            assertEquals(TemplateParser.State.MATCH, preview.state(), kind.toString());
            assertEquals("Red Fox", preview.match().fields().get("display"));
            assertEquals("Blue　Fox", preview.match().fields().get("target"));
            assertEquals("a: b", preview.match().fields().get("message"));
        }
    }

    @Test void suffixBodiesPreserveTheirExactRegion(){var p=TemplateParser.preview(rule("{message} < {sender}"),"hi < Alice");assertEquals(TemplateParser.State.MATCH,p.state());assertEquals(new TemplateParser.Span(0,2),p.match().spans().get("message"));}

    @Test void clientAndServerReportTheSameSplitAndConflictsForCanonicalRules(){
        String format="{message} < {sender}";
        String sample="Alice < Alice";
        assertEquals(TemplateParser.preview(rule(format),sample),TemplateParser.previewClient(format,MessageTemplate.Kind.PUBLIC,sample,List.of()));
        assertEquals("split_conflict",TemplateParser.previewClient("{sender}{message}",MessageTemplate.Kind.PUBLIC,sample,List.of()).error());
        assertEquals("duplicate_field",TemplateParser.preview(rule("{sender}: {message} {message}"),sample).error());
        assertEquals("duplicate_field",TemplateParser.previewClient("{name}: {content} {content}",MessageTemplate.Kind.PUBLIC,sample,List.of()).error());
    }

    @Test void thirdPartyWhispersAndTrChatSpyAreDistinctFromPublicBodiesContainingArrows(){
        assertTrue(WhisperTextParser.isThirdPartyEnvelope("§8[§3Spy§8] Alice -> Bob: hello","Alice"));
        assertTrue(WhisperTextParser.isThirdPartyEnvelope("[监听] Alice -> Bob: hello","Self"));
        assertTrue(WhisperTextParser.isThirdPartyEnvelope("[Alice -> Bob] hello","Self"));
        assertFalse(WhisperTextParser.isThirdPartyEnvelope("[Alice -> Bob] hello","Bob"));
        assertFalse(WhisperTextParser.isThirdPartyEnvelope("[Hub] Alice: [Alice -> Bob] hello","Self"));
    }

    @Test void explicitPrivateEnvelopeIsStrongerThanAnUnwrappedArrowLine() {
        assertTrue(WhisperTextParser.isExplicitPrivateEnvelope("[Red Fox ➥ Blue　Fox] hello"));
        assertTrue(WhisperTextParser.isExplicitPrivateEnvelope("[Alice ➦ Bob] hello"));
        assertTrue(WhisperTextParser.isExplicitPrivateEnvelope("[监听] Alice -> Bob: hello"));
        assertFalse(WhisperTextParser.isExplicitPrivateEnvelope("Alice → Bob: public chat"));
        assertFalse(WhisperTextParser.isExplicitPrivateEnvelope("Alice: [Bob ➥ Carol] in the body"));
        assertFalse(WhisperTextParser.isExplicitPrivateEnvelope("[Alice]: [Bob ➥ Carol] in the body"));
        assertTrue(WhisperTextParser.isExplicitPrivateEnvelope("[Red Fox ➥ [VIP] Blue Fox] hello"));
        assertFalse(WhisperTextParser.isExplicitPrivateEnvelope("[[East → West] Alice]: hello"));
    }

    @Test void publicSampleUsesMarkedOffsetsAndKeepsLiteralPunctuation() {
        String sample = "⌈Blue  Fox⌋ ➡️ Blue  Fox: hello😀";
        int body = sample.lastIndexOf("Blue  Fox");
        var draft = TemplateParser.fromSample(MessageTemplate.Kind.PUBLIC, sample, Map.of(
                "display", new TemplateParser.Span(1, 10),
                "message", new TemplateParser.Span(body, sample.length())));
        assertEquals("", draft.error());
        assertEquals("⌈{display}⌋ ➡️ {message}", draft.format());
        assertEquals("Blue  Fox: hello😀", TemplateParser.preview(rule(draft.format()), sample).match().fields().get("message"));
    }

    @Test void bothPrivateDirectionsRequireMarkedRecipientAndPreserveSpaces() {
        for (var kind : List.of(MessageTemplate.Kind.INCOMING, MessageTemplate.Kind.OUTGOING)) {
            String arrow = kind == MessageTemplate.Kind.INCOMING ? "➥" : "➦";
            String sample = "[Blue Fox " + arrow + " Red　Fox] Hi: 再见";
            var fields = Map.of("display", new TemplateParser.Span(1, 9),
                    "target", new TemplateParser.Span(12, 19),
                    "message", new TemplateParser.Span(21, sample.length()));
            var draft = TemplateParser.fromSample(kind, sample, fields);
            assertEquals("", draft.error(), kind.toString());
            assertEquals("[{display} " + arrow + " {target}] {message}", draft.format());
            assertEquals("sample_missing", TemplateParser.fromSample(kind, sample,
                    Map.of("display", fields.get("display"), "message", fields.get("message"))).error());
        }
    }

    @Test void legacyColorsAreIgnoredWithoutShiftingFieldSelections() {
        String sample = "§aAli§bce: §fhello";
        for (int first : List.of(0, 2)) {
            var draft = TemplateParser.fromSample(MessageTemplate.Kind.PUBLIC, sample, Map.of(
                    "display", new TemplateParser.Span(first, sample.indexOf(':')),
                    "message", new TemplateParser.Span(sample.indexOf("hello"), sample.length())));
            assertEquals("", draft.error());
            assertEquals("{display}: {message}", draft.format());
        }
    }

    @Test void sampleCannotGenerateOverlappingOrAmbiguousRules() {
        assertEquals("sample_selection", TemplateParser.fromSample(MessageTemplate.Kind.PUBLIC, "Alice: hi",
                Map.of("display", new TemplateParser.Span(0, 6), "message", new TemplateParser.Span(5, 9))).error());
        String repeated = "Alice: quoted: hello";
        assertEquals("split_conflict", TemplateParser.fromSample(MessageTemplate.Kind.PUBLIC, repeated,
                Map.of("display", new TemplateParser.Span(0, 5),
                       "message", new TemplateParser.Span(7, repeated.length()))).error());
    }
}
