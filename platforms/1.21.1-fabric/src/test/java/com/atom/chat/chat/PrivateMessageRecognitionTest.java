package com.atom.chat.chat;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class PrivateMessageRecognitionTest {
    @Test void outgoingTextEnvelopeWithConfirmedSenderButUnknownPeerStaysInOriginalFeed() {
        UUID self=UUID.randomUUID();
        Text label=Text.literal("Self");
        SenderMeta identity=new SenderMeta(self,"Self","Self","Alice : secret",false,label,null).withEvidence(IdentityEvidence.ENTITY);
        var parsed=PrivateMessageRecognition.parse(Text.literal("Self -> Alice : secret"),self,"Self",List.of("Self","Alice"),identity);
        assertNotNull(parsed);
        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertNull(parsed.whisperPartnerUuid());
        assertEquals("Self -> Alice : secret", parsed.originalContent());
    }
    @Test void incomingAliasKeepsKnownSenderWithoutInferringTheRecipient() {
        UUID peer=UUID.randomUUID();Text label=Text.literal("BlueFox");
        var identity=new SenderMeta(peer,"BlueFox","Remote_7","You : hello",false,label,null).withEvidence(IdentityEvidence.ENTITY);
        var parsed=PrivateMessageRecognition.parse(Text.literal("BlueFox -> Self : hello"),UUID.randomUUID(),"Self",List.of("Self"),identity);
        assertNotNull(parsed);
        assertEquals(peer, parsed.senderUuid());
        assertEquals("Remote_7", parsed.profileName());
        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertNull(parsed.whisperPartnerUuid());
        assertEquals("hello",parsed.contentText());
    }

    @Test
    void decoratedWhispersRetainVisibleActionsAndInheritedStyleWithoutChangingIdentity() {
        var self = UUID.randomUUID();
        var button = Text.literal(" [Map]").setStyle(net.minecraft.text.Style.EMPTY.withInsertion("/test"));
        for (var direction : List.of("incoming", "outgoing")) {
            var line = Text.translatable("commands.message.display." + direction,
                    Text.literal("Peer"), Text.literal("visible"))
                    .setStyle(net.minecraft.text.Style.EMPTY.withBold(true)).append(button);
            var meta = PrivateChatParser.tryParse(line, "Self", self);
            assertNotNull(meta);
            assertTrue(meta.whisper());
            assertNull(meta.whisperPartnerUuid());
            assertEquals("visible [Map]", meta.contentText());
            var runs = com.atom.chat.text.RichText.of(meta.contentComponent()).runs();
            assertTrue(runs.stream().allMatch(run -> run.style().isBold()));
            assertNull(runs.get(0).style().getInsertion());
            assertEquals("/test", runs.get(runs.size() - 1).style().getInsertion());
            assertEquals(" [Map]", button.getString());
            assertFalse(button.getStyle().isBold());
        }
    }

    @Test
    void finalPlayerComponentKeepsActionsAndNativeIdentityAcrossClientRewrites() {
        var player = UUID.randomUUID();
        var label = Text.literal("Peer");
        var body = Text.literal("visible");
        var expected = Text.translatable("chat.type.text", label, body);
        var alteredBody = body.copy().setStyle(net.minecraft.text.Style.EMPTY.withInsertion("action"));
        var delivered = Text.translatable("chat.type.text", label, alteredBody);
        var meta = ChatPipeline.deliveredPlayerLine(expected, delivered, label, body, player, "Account", null);
        assertEquals("visible", meta.contentText());
        assertEquals("action", meta.contentComponent().getStyle().getInsertion());
        assertEquals(player, meta.senderUuid());
        assertEquals("Account", meta.profileName());
        assertFalse(meta.whisper());

        var masked = Text.literal("###");
        var filtered = ChatPipeline.deliveredPlayerLine(expected, masked, label, body, player, "Account", null);
        assertEquals("###", filtered.contentText());
        assertSame(masked, filtered.contentComponent());

        var incoming = Text.translatable("commands.message.display.incoming", label, body);
        var translated = Text.translatable("commands.message.display.incoming", label, "translated");
        var whisper = ChatPipeline.deliveredPlayerLine(incoming, translated, label, body, player, "Account", null);
        assertEquals("translated", whisper.contentText());
        assertEquals(player, whisper.whisperPartnerUuid());
        assertEquals(SenderMeta.WhisperDirection.INCOMING, whisper.whisperDirection());
        var reversed = Text.translatable("commands.message.display.outgoing", label, "translated");
        assertTrue(ChatPipeline.deliveredPlayerLine(incoming, reversed, label, body, player, "Account", null).system());
        assertTrue(ChatPipeline.deliveredPlayerLine(reversed, reversed, label, body, player, "Account", null).system());
    }

    @Test
    void rewrittenRawNameCannotRevealTheSuppressedLineAndOuterWhisperDecorationsKeepTheirRoute() {
        var player = UUID.randomUUID();
        var label = Text.literal("Peer");
        var hidden = Text.literal("secret body");
        var raw = Text.literal("Peer: secret body");
        var masked = Text.literal("###");
        var publicLine = ChatPipeline.deliveredPlayerLine(raw, masked, raw, hidden, player, "Account", null);
        assertEquals("Account", publicLine.senderName());
        assertEquals("Account", publicLine.senderComponent().getString());
        assertEquals("###", publicLine.contentText());

        var wire = Text.translatable("commands.message.display.incoming", label, hidden);
        var received = Text.empty()
                .append(Text.translatable("commands.message.display.incoming", label, masked))
                .append(Text.literal(" [More]").setStyle(net.minecraft.text.Style.EMPTY.withInsertion("action")));
        var decorated = ChatPipeline.deliveredPlayerLine(wire, received, label, hidden, player, "Account", null);
        assertTrue(decorated.whisper());
        assertEquals(player, decorated.whisperPartnerUuid());
        assertEquals("### [More]", decorated.contentText());
        assertEquals("action", com.atom.chat.text.RichText.of(decorated.contentComponent()).runs().get(1).style().getInsertion());
        var replaced = ChatPipeline.deliveredPlayerLine(wire, masked, label, hidden, player, "Account", null);
        assertTrue(replaced.whisper());
        assertEquals("###", replaced.contentText());
        assertEquals(player, replaced.whisperPartnerUuid());
        assertFalse(replaced.contentComponent().getString().contains("secret"));
    }

    @Test void outerWhisperSuffixCannotInheritTheInnerClick() {
        var name = Text.literal("Peer");
        var body = Text.literal("visible");
        var wire = Text.translatable("commands.message.display.incoming", name, body);
        var style = net.minecraft.text.Style.EMPTY.withInsertion("inner only");
        var delivered = Text.empty().append(wire.copy().setStyle(style)).append(" passive");
        var meta = ChatPipeline.deliveredPlayerLine(wire, delivered, name, body, UUID.randomUUID(), "Peer", null);
        var runs = com.atom.chat.text.RichText.of(meta.contentComponent()).runs();
        assertEquals("visible passive", meta.contentText());
        assertEquals("inner only", runs.get(0).style().getInsertion());
        assertNull(runs.get(runs.size()-1).style().getInsertion());
    }
}
