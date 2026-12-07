package com.atom.chat.chat;

import com.atom.chat.text.MarkdownPresentation;
import com.atom.chat.text.RichText;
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
