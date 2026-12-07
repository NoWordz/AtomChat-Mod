package com.atom.chat.text;

import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownTextTest {
    @Test
    void projectsBlocksListsQuotesFencesAndTables() {
        String input = "# Guide\n- **strong**\n2. *slanted*\n> quotation\n"
                + "```java\n  *literal* [ignored](https://example.org)\n```\n"
                + "| Name | Value |\n| :--- | ---: |\n| One | Two |";
        var pieces = MarkdownText.parse(input);
        assertNotNull(pieces);
        String painted = shown(input, pieces);
        assertTrue(painted.contains("Guide\n• strong\n2. slanted\n│ quotation"));
        assertTrue(painted.contains("  *literal* [ignored](https://example.org)"));
        assertTrue(painted.contains("│ Name │ Value │\n├──────┼───────┤\n│ One  │ Two   │"));
        assertTrue(hasStyle(input, pieces, "Guide", MarkdownText.BOLD));
        assertTrue(hasStyle(input, pieces, "strong", MarkdownText.BOLD));
        assertTrue(hasStyle(input, pieces, "slanted", MarkdownText.ITALIC));
        assertTrue(hasStyle(input, pieces, "  *literal* [ignored](https://example.org)", MarkdownText.CODE));
        assertTrue(hasStyle(input, pieces, "Name", MarkdownText.MONO));
        assertTrue(pieces.stream().noneMatch(piece -> piece.link() != null));
    }

    @Test
    void supportsNestedFormattingAndEscapes() {
        String input = "**bold *and italic*** / ***both*** / a_b_c / \\*escaped\\* / `x*y`";
        var pieces = MarkdownText.parse(input);
        assertEquals("bold and italic / both / a_b_c / *escaped* / x*y", shown(input, pieces));
        assertTrue(hasStyle(input, pieces, "and italic", MarkdownText.BOLD | MarkdownText.ITALIC));
        assertTrue(hasStyle(input, pieces, "both", MarkdownText.BOLD | MarkdownText.ITALIC));
        assertTrue(hasStyle(input, pieces, "x*y", MarkdownText.CODE));
    }

    @Test
    void makesOnlyValidatedHttpLinksAndKeepsUnsafeDestinationsLiteral() {
        String input = "[**safe**](https://example.org/a(b)) [file](file:///secret) "
                + "[command](javascript:open) [deceptive](https://example.org@other.org) [broken](https://)";
        var pieces = MarkdownText.parse(input);
        assertEquals("safe [file](file:///secret) [command](javascript:open) "
                + "[deceptive](https://example.org@other.org) [broken](https://)", shown(input, pieces));
        assertEquals(List.of(URI.create("https://example.org/a(b)")),
                pieces.stream().map(MarkdownText.Piece::link).filter(java.util.Objects::nonNull).toList());
        assertTrue(hasStyle(input, pieces, "safe", MarkdownText.BOLD));
    }

    @Test
    void returnsTheUnchangedSentinelForPlainAndMalformedText() {
        assertNull(MarkdownText.parse("nothing_suspicious; 2+3 and *unclosed"));
        assertNull(MarkdownText.parse("file:///x"));
        assertNull(MarkdownText.parse("first | second\nnot a divider"));
        assertNull(MarkdownText.parse("[file](file:///secret)"));
    }

    private static boolean hasStyle(String input, List<MarkdownText.Piece> pieces, String text, int style) {
        return pieces.stream().anyMatch(piece -> piece.text(input).equals(text) && (piece.style() & style) == style);
    }

    private static String shown(String input, List<MarkdownText.Piece> pieces) {
        var out = new StringBuilder();
        for (var piece : pieces) out.append(piece.text(input));
        return out.toString();
    }
}
