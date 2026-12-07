package com.atom.chat.text;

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
