package com.atom.chat.chat;

import com.atom.chat.text.RichText;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.component.ResolvableProfile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SenderAvatarPresentationTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void senderUsesAtomChatsAvatarAndKeepsLiteralTextAndWireColor() {
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Alice"), true));
        var sender = Component.empty()
                .append(sprite)
                .append(Component.literal("[OBJ] Alice").withColor(0x55FF55));
        var component = Component.empty().append(sender).append(Component.literal(": body"));
        var richSender = RichText.of(sender);
        var body = RichText.literal("body");
        UUID author = UUID.randomUUID();
        assertTrue(richSender.runs().stream().anyMatch(run -> run.style().getFont() instanceof FontDescription.PlayerSprite));

        var live = new ChatMessage(component, false, false, null, null, author, richSender.getString(), "Alice", "body",
                richSender, body);
        var restored = new ChatMessage(component, false, false, null, null, author, richSender.getString(), "Alice", "body",
                42L);
        for (var message : java.util.List.of(live, restored)) {
            assertEquals("[OBJ] Alice", message.getSenderName());
            assertEquals(0x55FF55, message.getSenderRich().runs().getFirst().style().getColor().getValue());
            assertEquals("body", message.getContentRich().getString());
            assertEquals(author, message.getSenderUuid());
            assertSame(component, message.getComponent());
        }
    }

    @Test void advancementTextOmitsNativeAvatarWithoutRemovingItsNameOrLiteralText() {
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Alice"), true));
        var action = new ClickEvent.SuggestCommand("/tell Alice ");
        var name = Component.literal("Player ").withColor(0xFFFFFF)
                .append(sprite).append(Component.literal("Alice").withStyle(s -> s.withColor(0x55FF55).withClickEvent(action)));
        var component = Component.empty().append(name).append(Component.literal(" earned [OBJ]"));
        var live = new ChatMessage(component, false, true, null, null, null, null, null, null,
                RichText.empty(), RichText.of(component));
        var restored = new ChatMessage(component, false, true, null, null, null, null, null, "Player Alice earned [OBJ]", 42L);
        for (var message : java.util.List.of(live, restored)) {
            assertEquals("Player Alice earned [OBJ]", message.getContentRich().getString());
            assertEquals("Player Alice earned [OBJ]", message.getContentText());
            assertEquals(0x55FF55, message.getContentRich().runs().get(1).style().getColor().getValue());
            assertEquals(action, message.getContentRich().runs().get(1).style().getClickEvent());
            assertSame(component, message.getComponent());
        }
    }

    @Test void restoredPlayerBodyRetainsStylesAroundAnInlineAvatar() {
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Alice"), true));
        var body = Component.literal("Hello ").append(sprite)
                .append(Component.literal("Alice").withColor(0x55FF55));
        var component = Component.translatable("chat.type.text", Component.literal("Bob"), body);
        var message = new ChatMessage(component, false, false, null, null, null, "Bob", "Bob", body.getString(), 42L);
        assertEquals("Hello Alice", message.getContentRich().getString());
        assertEquals(0x55FF55, message.getContentRich().runs().getLast().style().getColor().getValue());
    }

    @Test void quoteSlicesKeepTheNameAndReplyStylesAfterRemovingAvatars() {
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Alice"), true));
        var name = Component.empty().append(sprite).append(Component.literal("Alice").withColor(0x55FF55));
        var reply = Component.literal(" Hi ").append(name.copy());
        var component = Component.literal("「引用 @").append(name).append(": hello」").append(reply);
        var row = new ChatMessage(component, false, false, name.getString(), "hello", null, "Bob", "Bob", reply.getString(),
                RichText.literal("Bob"), ChatPipeline.quoteBodyRich(RichText.of(component), reply.getString()));
        for (var message : java.util.List.of(row, row.withDuplicateCount(2))) {
            assertEquals("Alice", message.getQuoteName());
            assertEquals(0x55FF55, message.getQuoteNameRich().runs().getFirst().style().getColor().getValue());
            assertEquals(" Hi Alice", message.getContentRich().getString());
            assertEquals(0x55FF55, message.getContentRich().runs().getLast().style().getColor().getValue());
        }
    }

    @Test void aMergedAvatarOnlyMessageDoesNotTurnItsDescriptionIntoQuoteText() {
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Alice"), true));
        var row = new ChatMessage(sprite, false, true, null, null, null, null, null, null,
                RichText.empty(), RichText.of(sprite));
        assertEquals("", row.withDuplicateCount(2).getContentText());
    }
}
