package com.atom.chat.text;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.chat.ChatPipeline;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownPresentationTest {
    @Test
    void sharesCachedProjectionWhileKeepingTheNativeBody() {
        var original = RichText.literal("# **标题**\n[site](https://example.org)\n`https://example.org`").linkifyUrls();
        var result = MarkdownPresentation.project(original);
        assertSame(result, MarkdownPresentation.project(original));
        assertEquals("标题\nsite\nhttps://example.org", result.getString());
        assertTrue(result.runs().stream().anyMatch(run -> run.text().equals("标题") && run.style().isBold()));
        assertTrue(result.runs().stream().anyMatch(run -> run.text().equals("site") && run.style().getClickEvent() != null));
        assertTrue(result.runs().stream().anyMatch(run -> run.text().equals("https://example.org") && run.style().getClickEvent() == null));
        assertEquals("# **标题**\n[site](https://example.org)\n`https://example.org`", original.getString());
    }

    @Test
    void completeLinkUsesItsDestinationAfterLiveIngressAndHistoryReload() {
        String raw = "[https://example.org docs](https://destination.example)";
        var wire = RichText.literal(raw).toText();
        var enriched = ChatPipeline.preserveRichBody(wire, raw);
        var expected = MarkdownPresentation.project(RichText.literal("[destination](https://destination.example)"))
                .runs().get(0).style().getClickEvent();
        assertNotNull(expected);
        var autoUrl = enriched.runs().stream().filter(run -> run.text().equals("https://example.org"))
                .findFirst().orElseThrow().style().getClickEvent();
        assertNotNull(autoUrl);
        assertNotEquals(expected, autoUrl);

        var live = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), enriched);
        var restored = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), RichText.of(enriched.withoutAutoLinks().toText()).linkifyUrls(), 1234L);
        for (var message : new ChatMessage[]{live, restored}) {
            var projected = MarkdownPresentation.project(message.getContentRich());
            assertEquals("https://example.org docs", projected.getString());
            for (var run : projected.runs()) assertEquals(expected, run.style().getClickEvent(), run.text());
            assertEquals(raw, message.getComponent().getString());
            assertEquals(raw, message.getContentRich().getString());
        }
    }

    @Test
    void provenanceSurvivesSliceSpliceAndStyleChangesButCannotBeGuessedFromOldHistory() {
        var original = RichText.literal("[https://example.org docs](https://destination.example)").linkifyUrls();
        var sliced = original.slice(1, 20).mapStyles(style -> style.withBold(true));
        assertTrue(sliced.runs().stream().anyMatch(RichText.RichRun::autoLink));
        var joined = RichText.concat(sliced, RichText.literal("+")).splice(0, 0, RichText.literal("prefix "));
        assertTrue(joined.runs().stream().anyMatch(RichText.RichRun::autoLink));
        assertTrue(joined.withoutAutoLinks().runs().stream().noneMatch(RichText.RichRun::autoLink));

        var legacy = RichText.of(original.toText()).linkifyUrls();
        assertFalse(legacy.runs().stream().anyMatch(RichText.RichRun::autoLink));
        assertSame(legacy, MarkdownPresentation.project(legacy));
    }

    @Test
    void compactUrlLabelSurvivesRawIngress() {
        String raw = "[https://example.org](https://destination.example)";
        var wire = RichText.literal(raw).toText();
        var body = ChatPipeline.preserveRichBody(wire, raw);
        var message = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), body);
        var projected = MarkdownPresentation.project(message.getContentRich());
        var expected = MarkdownPresentation.project(RichText.literal("[target](https://destination.example)"))
                .runs().get(0).style().getClickEvent();
        assertEquals("https://example.org", projected.getString());
        assertEquals(expected, projected.runs().get(0).style().getClickEvent());
        assertEquals(raw, message.getComponent().getString());
        assertEquals(raw, message.getContentRich().getString());
    }

    @Test
    void aMalformedCandidateRemainsLiteralAndDoesNotPreventLaterValidLinks() {
        String raw = "bad https://example.org] now https://destination.example";
        var body = ChatPipeline.preserveRichBody(RichText.literal(raw).toText(), raw);
        assertEquals(raw, body.getString());
        var valid = body.runs().get(body.runs().size() - 1);
        assertEquals("https://destination.example", valid.text());
        assertNotNull(valid.style().getClickEvent());
    }

    @Test
    void anExplicitLinkIncludesAnInlineCodeSpanInItsLabel() {
        var result = MarkdownPresentation.project(RichText.literal("[read `docs`](https://destination.example)"));
        var expected = MarkdownPresentation.project(RichText.literal("[docs](https://destination.example)"))
                .runs().get(0).style().getClickEvent();
        assertEquals("read docs", result.getString());
        for (var run : result.runs()) assertEquals(expected, run.style().getClickEvent(), run.text());
    }

    @Test
    void protectsNativeInsertionOnTheWholeMarkdownOccurrence() {
        var input = RichText.concat(RichText.literal("[left "),
                RichText.literal("right").mapStyles(style -> style.withInsertion("paste")));
        input = RichText.concat(input, RichText.literal("](https://destination.example)"));
        assertSame(input, MarkdownPresentation.project(input));
    }

    @Test
    void wrapAndHitOffsetsFollowTheVisibleLinkLabel() {
        var result = MarkdownPresentation.project(RichText.literal("pre [docs](https://example.org) post"));
        var line = RichTextLayout.wrap(result, String::length, 80F).get(0);
        var link = line.parts().stream().filter(part -> part.source().style().getClickEvent() != null)
                .findFirst().orElseThrow();
        assertEquals(4, link.textStart());
        assertEquals(8, link.textEnd());
        assertEquals(5, RichTextLayout.charAt(line, String::length, 5.5F));
        assertEquals("pre docs post", line.getPlainText());
    }

    @Test
    void retainsMediaCodesAndPlainMessages() {
        var image = RichText.literal("[[CICode,url=https://example.org/a.png,name=a.png,w=16,h=16]] **caption**");
        assertSame(image, MarkdownPresentation.project(image));
        var plain = RichText.literal("plain_message");
        assertSame(plain, MarkdownPresentation.project(plain));
    }
}
