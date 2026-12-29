package com.atom.chat.chat;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagePresentationTest {
    @Test
    void flattenedNativeEnvelopeRequiresExactVisibleWireAndBody() {
        assertEquals(7, MessagePresentation.flattenedNativeBodyStart("<Peer> 23", "<Peer> 23", "Peer", "23", "Peer"));
        assertEquals(7, MessagePresentation.flattenedNativeBodyStart("<Peer> <Peer> hi", "<Peer> <Peer> hi", "Peer", "<Peer> hi", "Peer"));
        assertEquals(-1, MessagePresentation.flattenedNativeBodyStart("<Peer> secret", "<Peer> ###", "Peer", "secret", "Peer"));
        assertEquals(-1, MessagePresentation.flattenedNativeBodyStart("<Peer> hi", "<Peer> hi", "Peer", "<Peer> hi", "Peer"));
        assertEquals(-1, MessagePresentation.flattenedNativeBodyStart("<Peer> hi", "<Peer> hi", "Peer", "hi", "Other"));
    }

    @Test
    void trChatServerTagCannotWinTheLongestNameSearch() {
        for (String tag : List.of("「 lobby_01 」", "《 lobby_01 》", "[ lobby_01 ]")) {
            String label = tag + "[ 万年鸽王服主 ] xll_x66";
            String raw = label + " ➤ 1";
            var line = MessagePresentation.parseDecoratedPlayerLine(raw, List.of("lobby_01", "xll_x66"))
                    .orElseThrow();
            assertEquals("xll_x66", line.playerName(), tag);
            assertEquals(raw.indexOf("xll_x66"), line.nameStart());
            assertEquals(label.length(), line.nameEnd());
            assertEquals(label, line.displayLabel());
            assertEquals("1", line.content());
            assertTrue(MessagePresentation.parseDecoratedPlayerLine(raw, List.of("lobby_01")).isEmpty());
        }
    }

    @Test
    void trChatPlayerSharingTheServerNameUsesTheAccountAfterTheTag() {
        for (String tag : List.of("「 lobby_01 」", "《lobby_01》", "[lobby_01]")) {
            String prefix = "  " + tag + "[ 万年鸽王服主 ] ";
            String label = prefix + "lobby_01";
            String body = ": ➤ [正文] lobby_01: 1";
            String raw = label + " ➤ " + body;
            var line = MessagePresentation.parseDecoratedPlayerLine(raw, List.of("lobby_01")).orElseThrow();
            assertEquals(prefix.length(), line.nameStart(), tag);
            assertEquals(label.length(), line.nameEnd());
            assertEquals(label.length(), line.labelEnd());
            assertEquals(label, line.displayLabel());
            assertEquals(body, line.content());
            assertEquals(body, raw.substring(line.contentStart()));
        }
    }

    @Test
    void trChatTagCollisionDoesNotBypassAnnouncementOrProseChecks() {
        var known = List.of("lobby_01", "xll_x66", "system");
        for (String raw : List.of("「 lobby_01 」邀请了 xll_x66: 点击接受", "「 lobby_01 」[系统] xll_x66: 消息",
                "《 system 》[VIP] xll_x66 ➤ 1", "「 lobby_01 」Bob ➤ xll_x66: hi",
                "「 lobby_01 」You invited lobby_01: click", "「 lobby_01 」: lobby_01 ➤ 1")) {
            assertTrue(MessagePresentation.parseDecoratedPlayerLine(raw, known).isEmpty(), raw);
        }
    }

    @Test
    void trChatColoredAccountAfterAnIdenticalServerKeepsRawOffsets() {
        String prefix = "「 lobby_01 」 [VIP] ";
        String sender = "lob§6by_01";
        String raw = prefix + sender + "§r: : -1";
        var line = MessagePresentation.parseDecoratedPlayerLine(raw, List.of("lobby_01", "「 lobby_01 」 "))
                .orElseThrow();
        assertEquals("lobby_01", line.playerName());
        assertEquals(prefix.length(), line.nameStart());
        assertEquals(sender, raw.substring(line.nameStart(), line.nameEnd()));
        assertEquals(": -1", raw.substring(line.contentStart()));
    }

    @Test
    void trChatWholeStyledLabelCanStillBeTheKnownDisplayName() {
        String label = "「 lobby_01 」[ 万年鸽王服主 ] xll_x66";
        var line = MessagePresentation.parseDecoratedPlayerLine(label + " ➤ -1", List.of(label)).orElseThrow();
        assertEquals(0, line.nameStart());
        assertEquals(label.length(), line.nameEnd());
        assertEquals("-1", line.content());
    }

    @Test
    void trChatSingleWordDecorationsStillUseTheOriginalFallback() {
        for (String label : List.of("「 STAFF] xll_x66", "「 STAFF 」 xll_x66", "「 world 」 xll_x66")) {
            var line = MessagePresentation.parseDecoratedPlayerLine(label + ": 1", List.of("xll_x66")).orElseThrow();
            assertEquals(label, line.displayLabel());
            assertEquals("1", line.content());
        }
    }

    @Test
    void trChatGlobalKeepsTheWholeLabelAndBody() {
        for (String server : List.of("「 登陆大厅 」", "《登陆大厅》", "「 哈哈 」", "「 h_h 」",
                "「 haha 」", "「 %123% 」", "「 %servername% 」", "[登陆大厅]")) {
            String label = server + "[ 万年鸽王服主 ] xll_x66";
            for (String separator : List.of(" : ", "： ", " ➤ ")) {
                String body = ": 1 ➤ [正文]: 123";
                String raw = label + separator + body;
                var line = MessagePresentation.parseDecoratedPlayerLine(raw, List.of("xll_x66"))
                        .orElseThrow(() -> new AssertionError(raw));
                assertEquals(label, line.displayLabel());
                assertEquals(label.length(), line.labelEnd());
                assertEquals(body, line.content(), raw);
                assertEquals(body, raw.substring(line.contentStart()));
                assertEquals(line.contentStart(), MessagePresentation.skipSeparators(raw, label.length()));
            }
        }
    }

    @Test
    void trChatArrowDoesNotConsumeBodyPunctuationOrExposeASecondSender() {
        for (String body : List.of("1", "[新秀] 1", "➤ 1", "「引用 @Alex: hi」回复", "-1")) {
            var line = MessagePresentation.parseDecoratedPlayerLine("xll_x66 ➤ " + body, List.of("xll_x66")).orElseThrow();
            assertEquals(body, line.content());
        }
        for (String raw : List.of("「公告」 xll_x66: hi", "《 系统 》[VIP] xll_x66 ➤ hi",
                "「登陆大厅》 xll_x66: hi", "《登陆大厅》邀请了 xll_x66: hi", "Bob ➤ xll_x66: hi",
                "「登陆大厅」[VIP] xll_x660 ➤ hi")) {
            assertTrue(MessagePresentation.parseDecoratedPlayerLine(raw, List.of("xll_x66")).isEmpty(), raw);
        }
    }
    @Test
    void parsesAngleBracketChat() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<Steve> hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().playerName());
        assertEquals("Steve", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    @Test
    void prefixedAngleBracketDisplayLabelKeepsPrefix() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("[VIP]<Steve> hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("[VIP]Steve", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    @Test
    void parsesColonChat() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("Steve: hello world", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().playerName());
        assertEquals("hello world", line.get().content());
    }

    @Test
    void parsesBracketDecoratedColonChat() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("[VIP]Steve: hello", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("[VIP]Steve", line.get().displayLabel());
        assertEquals("hello", line.get().content());
    }

    @Test
    void includesBracketSuffixDecorationInDisplayLabel() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("[VIP]Steve[AFK] >> hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("[VIP]Steve[AFK]", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    @Test
    void includesParenthesizedSuffixDecorationInDisplayLabel() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("Steve(VIP) : hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve(VIP)", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    @Test
    void longestNameWinsOverSubstring() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("Steve2: hi", List.of("Steve", "Steve2"));
        assertTrue(line.isPresent());
        assertEquals("Steve2", line.get().playerName());
    }

    @Test
    void broadcastSentenceHasWhitespaceGap() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("Steve joined the game", List.of("Steve"));
        assertTrue(line.isPresent());
        assertTrue(MessagePresentation.isWhitespaceOnlyGap(
                "Steve joined the game", line.get().nameEnd(), line.get().contentStart()));
    }

    @Test
    void broadcastLabelPrefixIsRejected() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("[系统]Steve: hi", List.of("Steve"));
        assertTrue(line.isEmpty());
    }

    @Test
    void unknownNameIsNotParsed() {
        assertTrue(MessagePresentation.parseDecoratedPlayerLine("Alice: hi", List.of("Steve")).isEmpty());
    }

    @Test
    void hyphenatedLongerNameDoesNotMatchShortCandidate() {
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "Steve-Master: hi", List.of("Steve")).isEmpty());
    }

    @Test
    void suffixInsideAngleBracketsDoesNotMatchShortCandidate() {
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "<Notch> hi", List.of("tch")).isEmpty());
    }

    @Test
    void bracketOnlyKaomojiIsContentNotLabel() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<Steve> (￣▽￣)", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().displayLabel());
        assertEquals("(￣▽￣)", line.get().content());
    }

    @Test
    void bracketOnlyKaomojiColonFormat() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("Steve: (≧▽≦)", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().displayLabel());
        assertEquals("(≧▽≦)", line.get().content());
    }

    @Test
    void fullwidthBracketOnlyKaomojiIsContent() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<Steve> 【滑稽】", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().displayLabel());
        assertEquals("【滑稽】", line.get().content());
    }

    // ---- G3: names split by § color pairs inside the text ----

    @Test
    void colorCodeSplitNameStillMatches() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("S§6t§beve: hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().playerName());
        assertEquals("hi", line.get().content());
    }

    @Test
    void colorCodeSplitNameOffsetsStayRaw() {
        String text = "[VIP] S§6t§beve§r: hi there";
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine(text, List.of("Steve"));
        assertTrue(line.isPresent());
        // Offsets must be raw-line coordinates so RichText slicing keeps working.
        assertEquals('S', text.charAt(line.get().nameStart()));
        assertEquals('e', text.charAt(line.get().nameEnd() - 1));
        assertEquals("hi there", text.substring(line.get().contentStart()));
        assertEquals("[VIP] S§6t§beve§r", line.get().displayLabel());
    }

    @Test
    void colorCodeSplitNameLongerCandidateWinsOverSuffix() {
        // "Ste§6ve2" must not be claimed by candidate "Steve" (next-char check).
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "Ste§6ve2: hi", List.of("Steve")).isEmpty());
    }

    @Test
    void colorCodeSplitNameInsideAngleBrackets() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<S§6t§beve> hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("Steve", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    // ---- e33chat cleanNameArea parity: whole decorated name inside <> ----

    @Test
    void teamDecoratedNameInsideAngleBracketsDropsWrappingPair() {
        // FTB Teams-style titles wrap the decorated name: "<[称号]E33EPUS> 453"
        // must read "[称号]E33EPUS", not "<[称号]E33EPUS" (0.2.5 hunt).
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<[称号]E33EPUS> 453", List.of("E33EPUS"));
        assertTrue(line.isPresent());
        assertEquals("[称号]E33EPUS", line.get().displayLabel());
        assertEquals("453", line.get().content());
    }

    @Test
    void latinDecoratedNameInsideAngleBracketsDropsWrappingPair() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("<[VIP]Steve> hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("[VIP]Steve", line.get().displayLabel());
        assertEquals("hi", line.get().content());
    }

    @Test
    void fakeSeparatorPrefixInsideAnglesIsStillRejected() {
        // Broadcast-spoof guard wins: "<sys>E33EPUS: hi" (a separator before the
        // name) is not claimed as E33EPUS's line even though the angle shape fits.
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "<sys>E33EPUS: hi", List.of("E33EPUS")).isEmpty());
    }

    // ---- prose guard: plugin sentences about a player are not chat lines ----

    @Test
    void trChatChannelChatStillParses() {
        // TrChat Global/Normal flatten to "[Server/World] Name: message".
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("[生存]Steve: 大家好", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("[生存]Steve", line.get().displayLabel());
        assertEquals("大家好", line.get().content());
    }

    @Test
    void proseBeforeNameIsRejected() {
        // A plugin invitation sentence: the prose used to ride into the sender
        // label and only the tail reached the bubble (TrChat server report).
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "[公会] 你邀请了 Steve: 点击接受", List.of("Steve")).isEmpty());
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "欢迎来到服务器, Steve: 点此传送", List.of("Steve")).isEmpty());
    }

    @Test
    void englishProseBeforeNameIsRejected() {
        assertTrue(MessagePresentation.parseDecoratedPlayerLine(
                "You invited Steve: click to accept", List.of("Steve")).isEmpty());
    }

    @Test
    void singleStyledTagBeforeNameStaysDecoration() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("§6§lVIP §eSteve: hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("hi", line.get().content());
    }

    @Test
    void fullwidthParenDecorationStaysDecoration() {
        Optional<MessagePresentation.PlayerLine> line =
                MessagePresentation.parseDecoratedPlayerLine("（VIP）Steve: hi", List.of("Steve"));
        assertTrue(line.isPresent());
        assertEquals("hi", line.get().content());
    }

    @Test
    void quoteMarkerStillParsesAfterAnInlineLegacyColorCode() {
        var line = MessagePresentation.parseDecoratedPlayerLine(
                "Steve: §a「引用 @Alex: quoted」reply", List.of("Steve")).orElseThrow();
        assertEquals(new QuoteParser.Quote("Alex", "quoted", "reply"), QuoteParser.parse(line.content()));
    }
}
