package com.atom.chat.chat;

import com.atom.chat.history.ChatHistory;
import com.atom.chat.history.HistoryStore;
import com.atom.chat.text.MarkdownPresentation;
import com.atom.chat.text.RichText;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MarkdownIngressTest {
    @Test
    void nativeCommandPreventsALinkFromTakingOverAnyPartOfTheLabel() {
        var command = new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/msg Player ");
        var wire = Text.literal("[plain ").append(Text.literal("reply").setStyle(Style.EMPTY.withClickEvent(command)))
                .append(" label](https://destination.example)");
        String raw = wire.getString();
        var content = ChatPipeline.preserveRichBody(wire, raw);
        var message = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), content);

        var projected = MarkdownPresentation.project(message.getContentRich());
        assertEquals(raw, projected.getString());
        assertSame(content, projected);
        assertEquals(command, projected.runs().stream().filter(run -> run.text().equals("reply"))
                .findFirst().orElseThrow().style().getClickEvent());
        assertNull(projected.runs().get(0).style().getClickEvent());
    }

    @Test
    void aServerAuthoredUrlIsPreservedEvenIfItLooksLikeTheLabelAutoLink() {
        var authored = new ClickEvent(ClickEvent.Action.OPEN_URL, "https://server.example");
        var wire = Text.literal("[").append(Text.literal("https://example.org docs")
                .setStyle(Style.EMPTY.withClickEvent(authored))).append("](https://destination.example)");
        String raw = wire.getString();
        var content = ChatPipeline.preserveRichBody(wire, raw);
        var message = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), content);

        var projected = MarkdownPresentation.project(message.getContentRich());
        assertSame(content, projected);
        assertEquals(raw, projected.getString());
        assertEquals(authored, projected.runs().stream().filter(run -> run.text().equals("https://example.org docs"))
                .findFirst().orElseThrow().style().getClickEvent());
    }

    @Test
    void actualHistoryCodecKeepsNativeLinksAndRebuildsOnlyClientAutoLinks() throws Exception {
        net.minecraft.SharedConstants.createGameVersion();
        net.minecraft.Bootstrap.initialize();
        var nativeUrl = new ClickEvent(ClickEvent.Action.OPEN_URL, "https://server.example");
        var wire = Text.literal("[https://example.org docs](https://destination.example) and ")
                .append(Text.literal("native").setStyle(Style.EMPTY.withClickEvent(nativeUrl)));
        String raw = wire.getString();
        var content = ChatPipeline.preserveRichBody(wire, raw);
        var message = new ChatMessage(wire, false, false, null, null, null, "Player", "Player",
                raw, RichText.literal("Player"), content).retainPresentation(true);

        var lookup = RegistryWrapper.WrapperLookup.of(java.util.stream.Stream.empty());
        var encode = ChatHistory.class.getDeclaredMethod("toEntry", ChatMessage.class,
                RegistryWrapper.WrapperLookup.class, PlayerRef.class);
        var decode = ChatHistory.class.getDeclaredMethod("fromEntry", HistoryStore.Entry.class,
                RegistryWrapper.WrapperLookup.class);
        encode.setAccessible(true);
        decode.setAccessible(true);
        var entry = (HistoryStore.Entry) encode.invoke(null, message, lookup, null);
        assertNotNull(entry.bodyComponentJson);
        var persisted = RichText.of(ChatHistory.decodeNative(entry.bodyComponentJson));
        assertEquals(raw, persisted.getString());
        assertEquals(java.util.List.of(nativeUrl), persisted.runs().stream().map(run -> run.style().getClickEvent())
                .filter(java.util.Objects::nonNull).toList());

        var restored = (ChatMessage) decode.invoke(null, entry, lookup);
        var reloaded = restored.getContentRich();
        assertEquals(raw, reloaded.getString());
        assertEquals(content.runs(), reloaded.runs());
        var projected = MarkdownPresentation.project(reloaded);
        assertEquals("https://example.org docs and native", projected.getString());
        assertEquals("https://destination.example", projected.runs().get(0).style().getClickEvent().getValue());
        assertEquals(nativeUrl, projected.runs().get(projected.runs().size() - 1).style().getClickEvent());
    }

    @Test
    void aNativeCopyActionInTheLinkSyntaxIsNotDropped() {
        var copy = new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, "https://destination.example");
        var wire = Text.literal("[label]").append(Text.literal("(https://destination.example)")
                .setStyle(Style.EMPTY.withClickEvent(copy)));
        var content = ChatPipeline.preserveRichBody(wire, wire.getString());

        var result = MarkdownPresentation.project(content);
        assertSame(content, result);
        assertEquals(copy, result.runs().get(1).style().getClickEvent());
    }
}
