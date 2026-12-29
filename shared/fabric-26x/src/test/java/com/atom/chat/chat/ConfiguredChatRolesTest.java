package com.atom.chat.chat;

import com.atom.chat.config.AtomChatConfig;
import com.mojang.serialization.Lifecycle;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ChatTypeDecoration;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.component.ResolvableProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConfiguredChatRolesTest {
    @Test
    void flattenedNativeEnvelopePreservesVisibleBodyAndLiteralAngleBrackets() {
        var name = Component.literal("Peer");
        var body = Component.literal("<Peer> hi");
        var expected = Component.literal("<Peer> <Peer> hi");
        var delivered = Component.literal("<Peer> ").append(Component.literal("<Peer> hi")
                .setStyle(net.minecraft.network.chat.Style.EMPTY.withInsertion("visible")));
        var meta = ChatPipeline.deliveredPlayerLine(expected, delivered, name, body,
                java.util.UUID.randomUUID(), "Peer", null);
        assertEquals("Peer", meta.senderName());
        assertEquals("<Peer> hi", meta.contentText());
        assertEquals("visible", com.atom.chat.text.RichText.of(meta.contentComponent()).runs().get(0).style().getInsertion());
    }

    @Test void trChatGlobalSenderAndArrowCanShareOneActionWithoutLosingBody() {
        String prefix = "「 登陆大厅 」[ 万年鸽王服主 ] ";
        for (String separator : List.of(" ➤ ", " : ")) {
            var sender = actor("xll_x66" + separator, "xll_x66", PEER);
            var line = Component.literal(prefix).append(sender).append(": 1");
            var meta = ComponentIdentity.detect(line);
            assertNotNull(meta, separator);
            assertEquals(prefix + "xll_x66", meta.senderName());
            assertEquals(PEER, meta.senderUuid());
            assertEquals(IdentityEvidence.ENTITY, meta.evidence());
            assertEquals(": 1", meta.contentComponent().getString());
        }
    }

    @Test void trChatMePlaceholderIsNotProofOfLocalDelivery() {
        var line = Component.literal("[xll_x77 -> me] 1123");
        var plain = PrivateMessageRecognition.parse(line, SELF, "xll_x66", List.of("xll_x77"), null);
        assertTrue(plain.system());
        assertNull(plain.whisperPartnerUuid());
        assertTrue(ServerTemplateStore.install(List.of(rule("recv", MessageTemplate.Kind.INCOMING,
                "[{display} -> {target}] {message}"))));
        var configured = ServerTemplateRecognition.parse(line, null, "xll_x66", SELF);
        assertTrue(configured.whisper());
        assertNull(configured.whisperPartnerUuid());
        assertEquals(line.getString(), configured.originalContent());
    }

    private static final UUID SELF = UUID.fromString("fba900ed-9e1c-4c85-96b7-836d3fa89d15");
    private static final UUID PEER = UUID.fromString("6ff41e13-0a0c-4777-94f8-748b60e796c5");

    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private Field configField;
    private Object previousConfig;

    @BeforeEach void useInMemoryConfig() throws ReflectiveOperationException {
        configField = AtomChatConfig.class.getDeclaredField("instance");
        configField.setAccessible(true);
        previousConfig = configField.get(null);
        configField.set(null, new AtomChatConfig());
    }

    @AfterEach void resetServerRules() throws ReflectiveOperationException {
        ServerTemplateStore.clear();
        configField.set(null, previousConfig);
    }

    @Test void onlyKnownRegisteredRawAndPublicChatTypesCanConfirmEchoes() {
        assertTrue(ChatPipeline.isNativePublicEcho(chatType("paper:raw", "%s")));
        assertTrue(ChatPipeline.isNativePublicEcho(chatType("minecraft:raw", "%s")));
        assertTrue(ChatPipeline.isNativePublicEcho(chatType("minecraft:chat", "chat.type.text")));
        assertFalse(ChatPipeline.isNativePublicEcho(chatType("example:raw", "%s")));
        assertFalse(ChatPipeline.isNativePublicEcho(chatType("paper:raw", "chat.type.team.text")));
    }

    private static ChatType.Bound chatType(String id, String translation) {
        var types = new MappedRegistry<ChatType>(Registries.CHAT_TYPE, Lifecycle.stable());
        var decoration = new ChatTypeDecoration(translation, List.of(ChatTypeDecoration.Parameter.CONTENT), Style.EMPTY);
        var key = ResourceKey.create(Registries.CHAT_TYPE, Identifier.parse(id));
        var registered = types.register(key, new ChatType(decoration, decoration), RegistrationInfo.BUILT_IN);
        types.freeze();
        return new ChatType.Bound(registered, Component.literal("Local"), Optional.empty());
    }

    @Test void monitoringFallbackCannotReadAcrossTheConfiguredBodyBoundary() {
        var line = Component.literal("[监听] Remote -> Local: hello");
        var parsed = ServerTemplateRecognition.parse(line, null, "Observer", UUID.randomUUID(),
                List.of("[{channel}] {sender} -> {message}"), List.of(), List.of());
        assertFalse(parsed.system());
        assertEquals("Local: hello", parsed.contentText());
    }

    @Test void twoDecoratedActorSlotsIdentifyTheActualPrivatePeerInBothDirections() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("incoming", MessageTemplate.Kind.INCOMING, "[{display} ➥ {target}] {message}"),
                rule("outgoing", MessageTemplate.Kind.OUTGOING, "[{display} ➦ {target}] {message}"))));
        var self = actor("Blue　Fox", "Local", SELF);
        var peer = actor("Red  Fox", "Remote", PEER);
        var body = Component.literal("Local: hello").withStyle(style -> style.withBold(true));
        var incoming = Component.literal("[").append(peer).append(" ➥ ").append(self).append("] ").append(body);
        var outgoing = Component.literal("[").append(self).append(" ➦ ").append(peer).append("] ").append(body);

        var received = ServerTemplateRecognition.parse(incoming, null, "Local", SELF);
        assertTrue(received.whisper());
        assertEquals(PEER, received.senderUuid());
        assertEquals(PEER, received.whisperPartnerUuid());
        assertEquals("Remote", received.whisperPartner());
        assertEquals("Red  Fox", received.senderName());
        assertEquals("Local: hello", received.contentText());

        var sent = ServerTemplateRecognition.parse(outgoing, null, "Local", SELF);
        assertTrue(sent.whisper());
        assertEquals(SELF, sent.senderUuid());
        assertEquals(PEER, sent.whisperPartnerUuid());
        assertEquals("Remote", sent.whisperPartner());
        assertEquals("Blue　Fox", sent.senderName());
    }

    @Test void aDisplayOnlyRecipientHasNoPrivateRouteEvenIfTheBodyMentionsTheLocalPlayer() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("incoming", MessageTemplate.Kind.INCOMING, "[{display} ➥ {target}] {message}"))));
        var line = Component.literal("[").append(actor("Red  Fox", "Remote", PEER))
                .append(" ➥ Blue Fox] Hello ")
                .append(actor("Blue Fox", "Local", SELF));

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertFalse(parsed.system());
        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertNull(parsed.whisperPartnerUuid());
        assertEquals(line.getString(), parsed.originalContent());
    }

    @Test void aRealThirdPartyRecipientTakesPrecedenceOverTheDisplayNamedYou() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("incoming", MessageTemplate.Kind.INCOMING, "[{display} ➥ {target}] {message}"))));
        var line = Component.literal("[").append(actor("Red  Fox", "Remote", PEER))
                .append(" ➥ ").append(actor("you", "SomeoneElse", UUID.randomUUID())).append("] hi");

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertTrue(parsed.system());
        assertEquals(IdentityEvidence.CONFLICT, parsed.evidence());
    }

    @Test void unverifiedMonitoringTranscriptKeepsItsSystemRouteAndRealAuthorWins() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("public", MessageTemplate.Kind.PUBLIC, "[{channel}] {display}: {message}"))));
        var watched = Component.literal("[监听] Remote -> Local: hello");
        var monitored = ServerTemplateRecognition.parse(watched, null, "Observer", SELF);
        assertTrue(monitored.system());
        assertNull(monitored.senderUuid());

        var publicLine = Component.literal("[监听] Remote: Local -> someone");
        assertFalse(ServerTemplateRecognition.parse(publicLine, null, "Observer", SELF).system());

        var realAuthor = Component.literal("[监听] ").append(actor("Remote", "Remote", PEER))
                .append(" -> Local: hello");
        var resolved = ServerTemplateRecognition.parse(realAuthor, null, "Observer", SELF);
        assertFalse(resolved.system());
        assertEquals(PEER, resolved.senderUuid());
    }

    @Test void inlineChatHeadDoesNotOccupyTheAccountSlotOrRemoveLiteralBodyText() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("public", MessageTemplate.Kind.PUBLIC, "⌈{sender}⌋ ➡️ {message}"))));
        var sprite = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Local"), true));
        var line = Component.literal("⌈").append(sprite).append(actor("Remote", "Remote", PEER))
                .append("⌋ ➡️ ").append(Component.literal("[Local head] hi").withStyle(style -> style.withBold(true)));

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertNotNull(parsed);
        assertEquals(PEER, parsed.senderUuid());
        assertEquals("Remote", parsed.profileName());
        assertEquals("[Local head] hi", parsed.contentText());
        assertTrue(parsed.contentComponent().getSiblings().getFirst().getStyle().isBold());
    }

    @Test void translatedOutgoingRecipientWithNoIdentityStaysUnassigned() {
        var line = Component.translatable("commands.message.display.outgoing", Component.literal("Red Fox"), "hello");

        var parsed = PrivateChatParser.tryParse(line, "Local", SELF);

        assertFalse(parsed.system());
        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertEquals("hello", parsed.contentText());
    }

    @Test void translatedPrivateReceiptWrappedByAHeadStillUsesTheRecipientArgument() {
        var head = Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Local"), true));
        var line = Component.empty().append(head).append(Component.translatable("commands.message.display.outgoing",
                actor("Red Fox", "Remote", PEER), "hello"));

        var parsed = PrivateChatParser.tryParse(line, "Local", SELF);

        assertNotNull(parsed);
        assertTrue(parsed.whisper());
        assertEquals(PEER, parsed.whisperPartnerUuid());
        assertEquals("Remote", parsed.whisperPartner());
    }

    @Test void textAddressAndSenderEntityCannotProveTheRecipientsIdentity() {
        var label = actor("Red Fox", "Remote", PEER);
        var body = Component.literal("hello");
        var line = Component.empty().append(label).append(" whispers to you: ").append(body);
        var sender = new SenderMeta(PEER, "Red Fox", "Remote", "hello", false, label, body)
                .withEvidence(IdentityEvidence.ENTITY);

        var parsed = PrivateMessageRecognition.parse(line, SELF, "Local", List.of("Local", "Remote"), sender);

        assertNotNull(parsed);
        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertNull(parsed.whisperPartnerUuid());
    }

    @Test void structuredDelimiterAttributionDoesNotDependOnAListOfKnownSymbols() {
        var line = Component.literal("⌈").append(actor("Red  Fox", "Remote", PEER))
                .append(Component.literal("⌋ ➡️ ")).append(Component.literal("真实正文").withStyle(s -> s.withBold(true)));

        var inspected = ComponentIdentity.inspect(line);

        assertFalse(inspected.conflict());
        assertNotNull(inspected.meta());
        assertEquals(PEER, inspected.meta().senderUuid());
        assertEquals("Red  Fox", inspected.meta().senderName());
        assertEquals("真实正文", inspected.meta().contentText());
    }

    @Test void aPlayerMentionInsideAnAnnouncementDoesNotBecomeTheAuthor() {
        var line = Component.literal("Server notice about ").append(actor("Red  Fox", "Remote", PEER))
                .append(Component.literal(" ➡️ ")).append(Component.literal("restart at midnight"));

        assertNull(ComponentIdentity.inspect(line).meta());
    }

    @Test void privateTemplateUsesASeparateDelimiterComponentWhenTheBodyAlsoContainsIt() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("incoming", MessageTemplate.Kind.INCOMING, "[{display} ➥ {target}] {message}"))));
        var line = Component.literal("[").append(actor("Red Fox", "Remote", PEER))
                .append(" ➥ ").append(actor("Blue Fox", "Local", SELF))
                .append("] ").append(Component.literal("first] second"));

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertTrue(parsed.whisper());
        assertEquals(PEER, parsed.whisperPartnerUuid());
        assertEquals("first] second", parsed.contentText());
    }

    @Test void systemDeliveryUsesTheScopedWireEnvelopeOnlyAfterVanillaAddsIt() {
        var wire = Component.translatable("chat.type.text", actor("Red Fox", "Remote", PEER), "hello");
        var clientStyled = Component.empty()
                .append(Component.object(new PlayerSprite(ResolvableProfile.createUnresolved("Remote"), true)))
                .append(wire);
        var timestamped = Component.literal("[10:30] ").append(clientStyled);

        SystemChatDelivery.listen(wire, () -> {
            assertSame(timestamped, SystemChatDelivery.consume(timestamped).semantic());
            SystemChatDelivery.addToHud(clientStyled, () -> {
                var accepted = SystemChatDelivery.consume(timestamped);
                assertSame(wire, accepted.semantic());
                assertSame(clientStyled, accepted.deliveryIdentity());
                assertSame(timestamped, SystemChatDelivery.consume(timestamped).semantic());
            });
        });

        assertSame(timestamped, SystemChatDelivery.consume(timestamped).semantic());
    }

    @Test void visibleChangesBeforeTheHudArePreservedAndScopesRestoreTheirParent() {
        var original = Component.literal("original");
        var filtered = Component.literal("visible");
        var nested = Component.literal("notification");
        SystemChatDelivery.listen(original, () -> SystemChatDelivery.addToHud(filtered, () -> {
            SystemChatDelivery.listen(nested, () -> SystemChatDelivery.addToHud(nested,
                    () -> assertSame(nested, SystemChatDelivery.consume(original).semantic())));
            assertSame(filtered, SystemChatDelivery.consume(original).semantic());
        }));
        assertSame(original, SystemChatDelivery.consume(original).semantic());
    }

    @Test void aBodyMentionCannotBecomeTheRecipientWhenTheActualDelimiterSharesARun() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("incoming", MessageTemplate.Kind.INCOMING, "[{display} ➥ {target}] {message}"))));
        var line = Component.literal("[").append(actor("Red Fox", "Remote", PEER))
                .append(" ➥ ").append("Bob] for ").append(actor("Blue Fox", "Local", SELF))
                .append("] ").append("hello");

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertTrue(parsed.system());
        assertNull(parsed.whisperPartnerUuid());
    }

    @Test void aSpyRankInAnExplicitPublicRuleDoesNotOverrideTheVerifiedAuthor() {
        assertTrue(ServerTemplateStore.install(List.of(
                rule("public", MessageTemplate.Kind.PUBLIC, "[Spy] {display}: {message}"))));
        var line = Component.literal("[Spy] ").append(actor("Red Fox", "Remote", PEER)).append(": hello");

        var parsed = ServerTemplateRecognition.parse(line, null, "Local", SELF);

        assertFalse(parsed.system());
        assertEquals(PEER, parsed.senderUuid());
    }

    @Test void cancelledNativeDeliveryDoesNotPassIdentityToTheNextMessage() {
        var sender = new SenderMeta(PEER, "Red Fox", "Remote", "secret", false);
        MessageCapture.deliver(sender, () -> {
            MessageCapture.deliver(null, () -> assertNull(MessageCapture.consume()));
        });

        assertNull(MessageCapture.consume());
    }

    @Test void onlyThePublicTranslationIsEligibleForThePublicEchoQueue() {
        var self = actor("Blue Fox", "Local", SELF);
        var team = ChatPipeline.structuredPlayerLine(Component.translatable(
                "chat.type.team.sent", Component.literal("Team"), self, "same"));
        var publicChat = ChatPipeline.structuredPlayerLine(Component.translatable("chat.type.text", self, "same"));

        assertEquals(SELF, team.senderUuid());
        assertFalse(team.publicEchoEligible());
        assertTrue(publicChat.publicEchoEligible());
    }

    @Test void sameWordsWithDifferentInteractionsKeepTheActuallyDeliveredComponent() {
        Component original = actor("Red Fox", "Remote", PEER);
        var plain = Component.literal("Red Fox");
        SystemChatDelivery.listen(original, () -> SystemChatDelivery.addToHud(plain,
                () -> assertSame(plain, SystemChatDelivery.consume(Component.empty()).semantic())));
    }

    @Test void systemHistoryRetainsAnExplicitUnconfirmedRecipientPresentation() throws ReflectiveOperationException {
        var line = Component.literal("[Red Fox ➥ Blue Fox] Hello");
        var annotation = Component.translatable("atomchat.chat.recipient_unknown").append(" · ").append(line);
        var message = new ChatMessage(line, false, true, null, null, null, null, null, line.getString(),
                com.atom.chat.text.RichText.empty(), com.atom.chat.text.RichText.of(annotation)).retainPresentation(true);
        var history = com.atom.chat.history.ChatHistory.class;
        var lookup = net.minecraft.core.RegistryAccess.EMPTY;
        var toEntry = history.getDeclaredMethod("toEntry", ChatMessage.class, net.minecraft.core.HolderLookup.Provider.class, PlayerRef.class);
        toEntry.setAccessible(true);
        var saved = toEntry.invoke(null, message, lookup, null);
        var fromEntry = history.getDeclaredMethod("fromEntry", saved.getClass(), net.minecraft.core.HolderLookup.Provider.class);
        fromEntry.setAccessible(true);

        var restored = (ChatMessage) fromEntry.invoke(null, saved, lookup);

        assertEquals(line.getString(), restored.getComponent().getString());
        assertEquals(annotation.getString(), restored.getContentRich().getString());
    }

    @Test void localOutgoingTemplateKeepsAnUnverifiedTrChatRecipientInTotalHistory() {
        var build = Component.literal("[Local ➦ Blue Fox] hello");

        var parsed = ServerTemplateRecognition.parse(build, null, "Local", SELF,
                List.of(), List.of("[{display} ➥ {target}] {message}"),
                List.of("[{display} ➦ {target}] {message}"), List.of(), null);

        assertTrue(parsed.whisper());
        assertNull(parsed.whisperPartner());
        assertEquals("hello", parsed.contentText());
    }

    private static MessageTemplate rule(String id, MessageTemplate.Kind kind, String format) {
        return new MessageTemplate(id, id, kind, format, true);
    }

    private static Component actor(String display, String account, UUID uuid) {
        var tooltip = new HoverEvent.EntityTooltipInfo(BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("player")),
                uuid, Optional.of(Component.literal(account)));
        return Component.literal(display).withStyle(style -> style
                .withHoverEvent(new HoverEvent.ShowEntity(tooltip))
                .withClickEvent(new ClickEvent.SuggestCommand("/msg " + account + " ")));
    }
    @Test
    void nativeSelfWhisperRetainsItsSeparateReceiveAndSendDirections() {
        var name = Component.literal("Self");
        var inbound = PrivateChatParser.tryParse(
                Component.translatable("commands.message.display.incoming", name, "hello"), "Self", SELF);
        var outbound = PrivateChatParser.tryParse(
                Component.translatable("commands.message.display.outgoing", name, "hello"), "Self", SELF);

        assertEquals(SenderMeta.WhisperDirection.INCOMING, inbound.whisperDirection());
        assertEquals(SenderMeta.WhisperDirection.OUTGOING, outbound.whisperDirection());
    }


    @Test
    void decoratedWhispersRetainVisibleActionsAndInheritedStyleWithoutChangingIdentity() {
        var self = UUID.randomUUID();
        var button = Component.literal(" [Map]").setStyle(net.minecraft.network.chat.Style.EMPTY.withInsertion("/test"));
        for (var direction : List.of("incoming", "outgoing")) {
            var line = Component.translatable("commands.message.display." + direction,
                    Component.literal("Peer"), Component.literal("visible"))
                    .setStyle(net.minecraft.network.chat.Style.EMPTY.withBold(true)).append(button);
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
        var label = Component.literal("Peer");
        var body = Component.literal("visible");
        var expected = Component.translatable("chat.type.text", label, body);
        var alteredBody = body.copy().setStyle(net.minecraft.network.chat.Style.EMPTY.withInsertion("action"));
        var delivered = Component.translatable("chat.type.text", label, alteredBody);
        var meta = ChatPipeline.deliveredPlayerLine(expected, delivered, label, body, player, "Account", null);
        assertEquals("visible", meta.contentText());
        assertEquals("action", meta.contentComponent().getStyle().getInsertion());
        assertEquals(player, meta.senderUuid());
        assertEquals("Account", meta.profileName());
        assertFalse(meta.whisper());

        var masked = Component.literal("###");
        var filtered = ChatPipeline.deliveredPlayerLine(expected, masked, label, body, player, "Account", null);
        assertEquals("###", filtered.contentText());
        assertSame(masked, filtered.contentComponent());

        var incoming = Component.translatable("commands.message.display.incoming", label, body);
        var translated = Component.translatable("commands.message.display.incoming", label, "translated");
        var whisper = ChatPipeline.deliveredPlayerLine(incoming, translated, label, body, player, "Account", null);
        assertEquals("translated", whisper.contentText());
        assertEquals(player, whisper.whisperPartnerUuid());
        assertEquals(SenderMeta.WhisperDirection.INCOMING, whisper.whisperDirection());
        var reversed = Component.translatable("commands.message.display.outgoing", label, "translated");
        assertTrue(ChatPipeline.deliveredPlayerLine(incoming, reversed, label, body, player, "Account", null).system());
        assertTrue(ChatPipeline.deliveredPlayerLine(reversed, reversed, label, body, player, "Account", null).system());
    }

    @Test
    void rewrittenRawNameCannotRevealTheSuppressedLineAndOuterWhisperDecorationsKeepTheirRoute() {
        var player = UUID.randomUUID();
        var label = Component.literal("Peer");
        var hidden = Component.literal("secret body");
        var raw = Component.literal("Peer: secret body");
        var masked = Component.literal("###");
        var publicLine = ChatPipeline.deliveredPlayerLine(raw, masked, raw, hidden, player, "Account", null);
        assertEquals("Account", publicLine.senderName());
        assertEquals("Account", publicLine.senderComponent().getString());
        assertEquals("###", publicLine.contentText());

        var wire = Component.translatable("commands.message.display.incoming", label, hidden);
        var received = Component.empty()
                .append(Component.translatable("commands.message.display.incoming", label, masked))
                .append(Component.literal(" [More]").setStyle(net.minecraft.network.chat.Style.EMPTY.withInsertion("action")));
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
        var name = Component.literal("Peer");
        var body = Component.literal("visible");
        var wire = Component.translatable("commands.message.display.incoming", name, body);
        var style = net.minecraft.network.chat.Style.EMPTY.withInsertion("inner only");
        var delivered = Component.empty().append(wire.copy().setStyle(style)).append(" passive");
        var meta = ChatPipeline.deliveredPlayerLine(wire, delivered, name, body, UUID.randomUUID(), "Peer", null);
        var runs = com.atom.chat.text.RichText.of(meta.contentComponent()).runs();
        assertEquals("visible passive", meta.contentText());
        assertEquals("inner only", runs.get(0).style().getInsertion());
        assertNull(runs.get(runs.size()-1).style().getInsertion());
    }

    @Test void bothDecoratedWhisperDirectionsResolveByParticipantNotByDisplayName() {
        UUID alice = SELF, bob = PEER;
        var from = Component.literal("「 大厅 」[管理] ").append(actor("Red Fox", "Local", alice));
        var to = Component.literal("《lobby_1》[会员] ").append(actor("Blue Fox", "Remote", bob));
        var incoming = Component.literal("[").append(from).append(" -> ").append(to).append("] 12:34");
        var outgoing = Component.literal("已发送 ").append(from).append(" ➦ ").append(to).append(" : 12:34");
        var receivedRules = List.of("[{display} -> {target}] {message}");
        var sentRules = List.of("已发送 {display} ➦ {target} : {message}");
        var received = ServerTemplateRecognition.parse(incoming, null, "Remote", bob, List.of(), receivedRules,
                sentRules, List.of(), ComponentIdentity.inspect(incoming));
        assertNotNull(received);
        assertEquals(SenderMeta.WhisperDirection.INCOMING, received.whisperDirection());
        assertEquals(alice, received.whisperPartnerUuid());
        assertEquals("Local", received.whisperPartner());
        assertEquals("12:34", received.contentText());
        var sent = ServerTemplateRecognition.parse(outgoing, null, "Local", alice, List.of(), receivedRules,
                sentRules, List.of(), ComponentIdentity.inspect(outgoing));
        assertNotNull(sent);
        assertEquals(SenderMeta.WhisperDirection.OUTGOING, sent.whisperDirection());
        assertEquals(bob, sent.whisperPartnerUuid());
        assertEquals("Remote", sent.whisperPartner());
        assertEquals("12:34", sent.contentText());
        var observed = ServerTemplateRecognition.parse(incoming, null, "Monitor", UUID.randomUUID(),
                List.of(), receivedRules, sentRules, List.of(), ComponentIdentity.inspect(incoming));
        assertTrue(observed.system());
        assertNull(observed.whisperPartnerUuid());
    }

    @Test void identicalPrivateFormatsRequireTwoVerifiedParticipantsAndAnUnambiguousLocalRole() {
        UUID alice = SELF, bob = PEER;
        var from = actor("[管理] Red Fox", "Local", alice);
        var to = actor("[会员] Blue Fox", "Remote", bob);
        var line = Component.literal("私信 ").append(from).append(" → ").append(to).append(" | hi");
        var rules = List.of("私信 {display} → {target} | {message}");
        var sent = ServerTemplateRecognition.parse(line, null, "Local", alice, List.of(), rules, rules,
                List.of(), ComponentIdentity.inspect(line));
        var received = ServerTemplateRecognition.parse(line, null, "Remote", bob, List.of(), rules, rules,
                List.of(), ComponentIdentity.inspect(line));
        assertEquals(SenderMeta.WhisperDirection.OUTGOING, sent.whisperDirection());
        assertEquals(bob, sent.whisperPartnerUuid());
        assertEquals(SenderMeta.WhisperDirection.INCOMING, received.whisperDirection());
        assertEquals(alice, received.whisperPartnerUuid());
        var noProof = Component.literal("私信 ").append(from).append(" → me | hi");
        for (var unresolved : List.of(
                ServerTemplateRecognition.parse(line, null, "Monitor", UUID.randomUUID(), List.of(), rules, rules,
                        List.of(), ComponentIdentity.inspect(line)),
                ServerTemplateRecognition.parse(noProof, null, "Remote", bob, List.of(), rules, rules,
                        List.of("Local","Remote"), ComponentIdentity.inspect(noProof)),
                ServerTemplateRecognition.parse(line, null, "Local", alice, rules, rules, rules,
                        List.of(), ComponentIdentity.inspect(line)))) {
            assertNull(unresolved.whisperPartnerUuid());
            assertTrue(unresolved.system());
        }
    }

    private static SenderMeta bothWays(Component line, String format) {
        var rules = List.of(format);
        return ServerTemplateRecognition.parse(line, null, "Remote", PEER, List.of(), rules, rules,
                List.of("Local", "Remote"), ComponentIdentity.inspect(line));
    }

    @Test void decorationAloneDoesNotIdentifyTheRecipient() {
        var line = Component.literal("私信 ").append(actor("Red", "Local", SELF)).append(" → ")
                .append(actor("[VIP]", "Remote", PEER)).append(" Bob | hi");
        assertNull(bothWays(line, "私信 {display} → {target} | {message}").whisperPartnerUuid());
    }

    @Test void verifiedDisplayCorroboratesPlainAccount() {
        var line = Component.literal("Local (").append(actor("Red", "Local", SELF)).append(") → ")
                .append(actor("Blue", "Remote", PEER)).append(" | hi");
        assertEquals(SELF, bothWays(line, "{sender} ({display}) → {target} | {message}").whisperPartnerUuid());
    }

    @Test void standaloneBoundaryWinsOverBodyRunPrefix() {
        var line = Component.literal("[").append(actor("Red", "Local", SELF)).append(" → ")
                .append(actor("Blue", "Remote", PEER)).append("] ").append("hello").append("] reply");
        var received = bothWays(line, "[{display} → {target}] {message}");
        assertEquals(SELF, received.whisperPartnerUuid());
        assertEquals("hello] reply", received.contentText());
    }
}
