package com.atom.chat.chat;
import org.junit.jupiter.api.*;
import net.minecraft.network.chat.*;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class ServerTemplateRecognitionTest {
    @BeforeAll static void bootstrap(){net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();}
    private java.lang.reflect.Field configField;private Object previousConfig;
    @BeforeEach void config()throws Exception{configField=com.atom.chat.config.AtomChatConfig.class.getDeclaredField("instance");configField.setAccessible(true);previousConfig=configField.get(null);configField.set(null,new com.atom.chat.config.AtomChatConfig());}
    @AfterEach void clear()throws Exception{ServerTemplateStore.clear();SeenPlayers.clear();configField.set(null,previousConfig);}
    private void install(MessageTemplate.Kind kind,String format){assertTrue(ServerTemplateStore.install(List.of(new MessageTemplate("test","test",kind,format,true))));}
    @Test void monitoringFallbackCannotReadAcrossTheConfiguredBodyBoundary() {
        var line = Component.literal("[监听] Remote -> Local: hello");
        var parsed = ServerTemplateRecognition.parse(line, null, "Observer", UUID.randomUUID(),
                List.of("[{channel}] {sender} -> {message}"), List.of(), List.of());
        assertFalse(parsed.system());
        assertEquals("Local: hello", parsed.contentText());
    }

    @Test void coldNameAndRichBodyRemainWithoutInventingIdentity(){
        install(MessageTemplate.Kind.PUBLIC,"[{channel}] {sender}: {message}");
        var line=Component.literal("[Global] Remote: ").append(Component.literal("hello").setStyle(Style.EMPTY.withBold(true)));
        var meta=ServerTemplateRecognition.parse(line,null,null,null);
        assertNotNull(meta);assertNull(meta.senderUuid());assertNull(meta.profileName());
        assertTrue(meta.senderComponent().getString().contains("[Global]"));assertEquals("hello",meta.contentComponent().getString());
        assertTrue(meta.contentComponent().getStyle().isBold()||meta.contentComponent().getSiblings().stream().anyMatch(c->c.getStyle().isBold()));
    }
    @Test void wireIdentityConflictIsTerminalAndAmbiguityIsNotClaimed(){
        install(MessageTemplate.Kind.PUBLIC,"{sender}: {message}");
        var known=new SenderMeta(UUID.randomUUID(),"Other","Other",null,false);
        var meta=ServerTemplateRecognition.parse(Component.literal("Remote: hi"),known,null,null);assertTrue(meta.system());assertEquals(IdentityEvidence.CONFLICT,meta.evidence());
        install(MessageTemplate.Kind.PUBLIC,"{sender}{message}");assertTrue(ServerTemplateRecognition.parse(Component.literal("Remotehello"),null,null,null).system());
    }
    @Test void corroboratingOnlyTheRecipientCannotConfirmAnOutgoingTemplate(){
        install(MessageTemplate.Kind.OUTGOING,"You -> {target}: {message}");UUID own=UUID.randomUUID(),remote=UUID.randomUUID();
        var recipient=new SenderMeta(remote,"Remote","Remote",null,false).withEvidence(IdentityEvidence.ENTITY);
        var meta=ServerTemplateRecognition.parse(Component.literal("You -> Remote: hi"),recipient,"Me",own);
        assertWhisperUnconfirmed(meta);
        assertNull(meta.senderUuid());
        assertNull(meta.profileName());
        assertNull(SeenPlayers.findAccountUuid("Remote"));
    }
    @Test void bareCrossServerNameDoesNotBorrowALocallySeenIdentity(){
        install(MessageTemplate.Kind.PUBLIC,"[{channel}] {sender}: {message}");
        SeenPlayers.remember(UUID.randomUUID(),"Remote","Remote");
        var parsed=ServerTemplateRecognition.parse(Component.literal("[OtherServer] Remote: hi"),null,null,null);
        assertNull(parsed.senderUuid());assertNull(parsed.profileName());
    }

    @Test void configuredPublicAndIncomingSourcesCannotDisagreeOnTheSameLine(){
        install(MessageTemplate.Kind.PUBLIC,"[Hub] {sender}: {message}");
        var line=Component.literal("[Hub] Remote: hello");
        var parsed=ServerTemplateRecognition.parse(line,null,"Self",UUID.randomUUID(),
                List.of(),List.of("[Hub] {name}: {content}"),List.of("Remote"));
        assertTrue(parsed.system());
        assertEquals(IdentityEvidence.CONFLICT,parsed.evidence());
    }

    @Test void velocityYouerRawSystemComponentKeepsLiteralBodyAndItsInteractions(){
        var click=new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/msg Remote");
        var line=Component.literal("§6[Hub] 云狐: §r").append(Component.literal(" 云狐\n😀 §q  ")
                .setStyle(Style.EMPTY.withBold(true).withClickEvent(click)));
        var parsed=ServerTemplateRecognition.parse(line,null,"Self",UUID.randomUUID(),
                List.of("[{channel}] {display}: {message}"),List.of(),List.of());
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE,parsed.evidence());
        assertEquals(" 云狐\n😀 §q  ",parsed.contentText());
        assertTrue(parsed.senderComponent().getString().contains("[Hub] 云狐"));
        assertTrue(com.atom.chat.text.RichText.of(parsed.contentComponent()).runs().stream()
                .anyMatch(run->run.style().isBold() && click.equals(run.style().getClickEvent())));
        var bubble=new ChatMessage(line,false,false,null,null,parsed.senderUuid(),parsed.senderName(),"",parsed.contentText());
        assertTrue(bubble.isIdentityUnknown());
        assertNull(bubble.getProfileName());
        assertEquals(parsed.contentText(),bubble.getContentText());
    }

    @Test void monitoringTranscriptWithNoAuthorProofKeepsTheSystemRoute(){
        install(MessageTemplate.Kind.PUBLIC,"[{channel}] {display}: {message}");
        var observed = Component.literal("[监听] Remote -> Local: hello");
        var publicLine = Component.literal("[监听] Remote: Local -> someone");
        assertTrue(ServerTemplateRecognition.parse(observed, null, "Observer", UUID.randomUUID()).system());
        assertFalse(ServerTemplateRecognition.parse(publicLine, null, "Observer", UUID.randomUUID()).system());
    }

    @Test void declaredUuidWithoutIndependentEvidenceIsOnlyAHint(){
        install(MessageTemplate.Kind.PUBLIC,"[{uuid}] {sender}: {message}");
        UUID claimed=UUID.randomUUID();
        var line=Component.literal("["+claimed+"] Remote: hello");
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE,ServerTemplateRecognition.parse(line,null,null,null).evidence());
        var corroboration=new SenderMeta(claimed,"Remote","Remote",null,false).withEvidence(IdentityEvidence.NATIVE);
        assertEquals(claimed,ServerTemplateRecognition.parse(line,corroboration,null,null).senderUuid());
        var other=new SenderMeta(UUID.randomUUID(),"Remote","Remote",null,false).withEvidence(IdentityEvidence.ENTITY);
        assertTrue(ServerTemplateRecognition.parse(line,other,null,null).system());
    }

    @Test void senderSlotCanVerifyAnEntityButALineWideHoverCannot(){
        install(MessageTemplate.Kind.PUBLIC,"[Hub] {sender}: {message}");
        UUID remote=UUID.randomUUID();
        var entity=playerEntity(remote,"Remote");
        var hover=new HoverEvent(HoverEvent.Action.SHOW_ENTITY,entity);
        var style=Style.EMPTY.withHoverEvent(hover).withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/msg Remote"));
        var body=Component.literal(" hello  ");
        var verified=Component.literal("[Hub] ").append(Component.literal("Remote").setStyle(style)).append(": ").append(body);
        assertEquals(remote,ServerTemplateRecognition.parse(verified,null,null,null).senderUuid());
        var unverified=Component.literal("[Hub] Remote:  hello  ").setStyle(style);
        var parsed=ServerTemplateRecognition.parse(unverified,ComponentIdentity.detect(unverified),null,null);
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE,parsed.evidence());
        assertEquals(body.getString(),parsed.contentText());
        var nested=Component.literal("").append(Component.literal("[Hub] Remote: ").setStyle(style).append(
                Component.literal("First").setStyle(Style.EMPTY.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,Component.literal("Other"))))
                        .append(" rest")));
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE,ServerTemplateRecognition.parse(nested,null,null,null).evidence());
        var argument=Component.literal("[Hub] Remote: body").setStyle(style);
        var translated=Component.translatableWithFallback("atomchat.tests.unknown_envelope","%s",argument);
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE,ServerTemplateRecognition.parse(translated,null,null,null).evidence());
    }

    @Test void incomingTemplateNeedsMatchingDirectionAndLocalParticipation(){
        install(MessageTemplate.Kind.INCOMING,"[{sender} -> {target}] {message}");
        UUID self=UUID.randomUUID(), remote=UUID.randomUUID();
        var verified=Component.literal("[").append(actor("Remote","Remote",remote)).append(" -> ").append(actor("Self", "Self", self)).append("] hello");
        var incoming = ServerTemplateRecognition.parse(verified, null, "Self", self);
        assertTrue(incoming.whisper());
        assertEquals("Remote", incoming.whisperPartner());
        assertEquals(remote, incoming.whisperPartnerUuid());
        assertEquals(SenderMeta.WhisperDirection.INCOMING, incoming.whisperDirection());
        var wrongDirection=Component.literal("[").append(actor("Self","Self",self)).append(" -> Self] hello");
        assertTrue(ServerTemplateRecognition.parse(wrongDirection,null,"Self",self).system());
        install(MessageTemplate.Kind.INCOMING,"{sender}: {message}");
        var noConversation=Component.literal("").append(actor("Remote","Remote",remote)).append(": hello");
        assertWhisperUnconfirmed(ServerTemplateRecognition.parse(noConversation,null,"Self",self));
        install(MessageTemplate.Kind.INCOMING,"{sender} whispers: {message}");
        var unspecifiedRecipient=Component.literal("").append(actor("Remote","Remote",remote)).append(" whispers: hello");
        assertWhisperUnconfirmed(ServerTemplateRecognition.parse(unspecifiedRecipient,null,"Self",self));
        install(MessageTemplate.Kind.INCOMING,"{sender} whispers to you: {message}");
        var addressed=Component.literal("").append(actor("Remote","Remote",remote)).append(" whispers to you: hello");
        assertWhisperUnconfirmed(ServerTemplateRecognition.parse(addressed,null,"Self",self));
    }

    @Test void configuredOutgoingWithBothActorSlotsCanCorrelateAUniqueSend(){
        install(MessageTemplate.Kind.OUTGOING,"{sender} -> {target}: {message}");
        UUID own=UUID.randomUUID(), peer=UUID.randomUUID();
        var line=Component.literal("").append(actor("Self","Self",own)).append(" -> ").append(actor("Remote","Remote",peer)).append(": hello");
        var parsed=ServerTemplateRecognition.parse(line,null,"Self",own);
        assertTrue(parsed.whisper());
        assertEquals(own,parsed.senderUuid());
        assertEquals(peer,parsed.whisperPartnerUuid());
        assertFalse(WhisperTextParser.isThirdPartyEnvelope(line.getString(),"Self"));
    }

    @Test void vanillaPrivateReceiptUsesTheReceiverSlotInsteadOfASameNamedAlias(){
        UUID self=UUID.randomUUID(), receiver=UUID.randomUUID();
        SeenPlayers.remember(UUID.randomUUID(),"Remote","Remote");
        var line=Component.translatable("commands.message.display.outgoing",actor("Remote","Actual",receiver),"hello");
        var parsed=PrivateChatParser.tryParse(line,"Self",self);
        assertEquals("Actual",parsed.whisperPartner());
        assertEquals(receiver,parsed.whisperPartnerUuid());
        var bare=Component.translatable("commands.message.display.outgoing",Component.literal("Remote"),"hello");
        assertWhisperUnconfirmed(PrivateChatParser.tryParse(bare,"Self",self));
    }

    @Test void trChatDefaultGlobalAndPrivateLayoutsAreDisplayOnlyWithoutPacketIdentity(){
        UUID self=UUID.randomUUID();
        SeenPlayers.remember(self,"Self","Self");
        assertTrue(ServerTemplateStore.install(List.of(
                new MessageTemplate("global","Global",MessageTemplate.Kind.PUBLIC,"[{channel}] {sender}: {message}",true),
                new MessageTemplate("recv","Receive",MessageTemplate.Kind.INCOMING,"[{sender} ➥ {target}] {message}",true),
                new MessageTemplate("sent","Send",MessageTemplate.Kind.OUTGOING,"[{sender} ➦ {target}] {message}",true))));
        for (String value : List.of("[Lobby] Self: same", "[Remote ➥ Self] same", "[Self ➦ Remote] same")) {
            var meta=ServerTemplateRecognition.parse(Component.literal(value),null,"Self",self);
            if (value.startsWith("[Lobby]")) {
                assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE, meta.evidence(), value);
                assertFalse(meta.whisper(), value);
            } else {
                assertWhisperUnconfirmed(meta);
            }
            assertEquals("same", meta.contentText(), value);
            assertNull(meta.senderUuid(), value);
        }
        assertNull(ServerTemplateRecognition.parse(Component.literal("Server: notice"),null,"Self",self));
    }

    @Test void paperRawEchoUsesTheSynchronizedRegistryIdentity() {
        assertNativePublicEchoType("paper:raw", "%s", true);
        assertNativePublicEchoType("minecraft:raw", "%s", true);
        assertNativePublicEchoType("minecraft:chat", "chat.type.text", true);
        assertNativePublicEchoType("example:raw", "%s", false);
        assertNativePublicEchoType("paper:raw", "chat.type.team.text", false);
    }

    private static void assertNativePublicEchoType(String id, String translation, boolean expected) {
        var registry = new MappedRegistry<ChatType>(Registries.CHAT_TYPE, Lifecycle.stable());
        var key = ResourceKey.create(Registries.CHAT_TYPE, ResourceLocation.tryParse(id));
        var decoration = new ChatTypeDecoration(translation, List.of(ChatTypeDecoration.Parameter.CONTENT), Style.EMPTY);
        var type = Registry.register(registry, key, new ChatType(decoration, decoration));
        registry.freeze();

        assertEquals(expected, ChatPipeline.isNativePublicEchoType(type, registry::getKey), id);
        assertEquals(expected, ChatPipeline.isNativePublicEchoType(registry.getHolder(key).orElseThrow(), ignored -> {
            throw new AssertionError("Chat type holder already has a registry key");
        }), id);
        if ("%s".equals(translation)) {
            assertFalse(ChatPipeline.isNativePublicEchoType(type, ignored -> null), id);
        }
    }

    @Test void velocityYouerNativeChatAndRawRendererCanConfirmARewrittenUniqueEcho(){
        UUID self=UUID.randomUUID();
        ChatStore.reset();
        OutgoingMessages.clear();
        try {
            for (boolean raw : List.of(false,true)) {
                String input=raw?"two":"one";
                var body=Component.literal("RENDERED "+input).setStyle(Style.EMPTY.withBold(true));
                var name=Component.literal("Self");
                var label=Component.literal("[Proxy] Self: ").append(body);
                var wire=ChatPipeline.nativePublicLine(label,raw?label:name,body,self,"Self").withOriginalContent(input);
                var pending=new ChatMessage(Component.literal(input),true,false,null,null,self,"Self","Self",input);
                OutgoingMessages.sent(pending,null,input);
                ChatStore.get().add(pending);
                var received=new ChatMessage(label,true,false,null,null,wire.senderUuid(),wire.senderName(),wire.profileName(),wire.contentText());
                assertTrue(OutgoingMessages.reconcile(received,null,wire.evidence().confirmsIdentity(),wire.originalContent()));
                var rows=ChatStore.get().snapshot();
                var corrected=rows.get(rows.size()-1);
                assertEquals(pending.getId(),corrected.getId());
                assertEquals(body.getString(),corrected.getContentText());
            }
        } finally {
            OutgoingMessages.clear();
            ChatStore.reset();
        }
    }

    private Component actor(String display,String account,UUID uuid){
        var entity=playerEntity(uuid,account);
        return Component.literal(display).setStyle(Style.EMPTY.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND,"/msg "+account))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_ENTITY,entity)));
    }

    private static HoverEvent.EntityTooltipInfo playerEntity(UUID uuid,String account) {
        for (var constructor : HoverEvent.EntityTooltipInfo.class.getConstructors()) {
            if (constructor.getParameterCount() != 3) continue;
            Object name = constructor.getParameterTypes()[2] == Optional.class
                    ? Optional.of(Component.literal(account)) : Component.literal(account);
            try {
                return (HoverEvent.EntityTooltipInfo) constructor.newInstance(net.minecraft.world.entity.EntityType.PLAYER, uuid, name);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError(error);
            }
        }
        throw new AssertionError("Missing entity tooltip constructor");
    }

    @Test void trChatSeparateEnvelopeDelimiterPreservesTheColonInTheBody() {
        String body = "YG-04 test [brackets]: text";
        String format = "[{channel}] {display}: {message}";
        var message = net.minecraft.network.chat.Component.empty().append(net.minecraft.network.chat.Component.literal("[world] "))
                .append(net.minecraft.network.chat.Component.literal("LabGame")).append(net.minecraft.network.chat.Component.literal(": ")).append(net.minecraft.network.chat.Component.literal(body));
        var parsed = ServerTemplateRecognition.parse(message, null, "Other", java.util.UUID.randomUUID(),
                java.util.List.of(format), java.util.List.of(), java.util.List.of());
        assertNotNull(parsed);
        assertFalse(parsed.system());
        assertEquals(IdentityEvidence.UNKNOWN_TEMPLATE, parsed.evidence());
        assertNull(parsed.senderUuid());
        assertEquals(body, parsed.contentComponent().getString());

        var flat = net.minecraft.network.chat.Component.literal(message.getString());
        var ambiguous = ServerTemplateRecognition.parse(flat, null, "Other", java.util.UUID.randomUUID(),
                java.util.List.of(format), java.util.List.of(), java.util.List.of());
        assertNotNull(ambiguous);
        assertTrue(ambiguous.system(), "a flat message still has no separator evidence");

        var ambiguousComponents = net.minecraft.network.chat.Component.empty().append(net.minecraft.network.chat.Component.literal("[world] LabGame"))
                .append(net.minecraft.network.chat.Component.literal(": ")).append(net.minecraft.network.chat.Component.literal("first"))
                .append(net.minecraft.network.chat.Component.literal(": ")).append(net.minecraft.network.chat.Component.literal("second"));
        var twoSeparators = ServerTemplateRecognition.parse(ambiguousComponents, null, "Other", java.util.UUID.randomUUID(),
                java.util.List.of(format), java.util.List.of(), java.util.List.of());
        assertNotNull(twoSeparators);
        assertTrue(twoSeparators.system(), "two equally valid isolated delimiters must remain ambiguous");
    }
    @Test
    void visibleSignedWhisperMayRemoveDecorationWithoutErasingPacketIdentity() {
        UUID author = UUID.randomUUID();
        UUID receiver = UUID.randomUUID();
        var original = PrivateChatParser.tryParse(Component.translatable("commands.message.display.incoming",
                actor("Alice", "Alice", author), "before"), "Receiver", receiver);
        var withoutHover = PrivateChatParser.tryParse(Component.translatable("commands.message.display.incoming",
                Component.literal("Blue Fox"), "visible"), "Receiver", receiver);
        var differentEntity = PrivateChatParser.tryParse(Component.translatable("commands.message.display.incoming",
                actor("Bob", "Bob", UUID.randomUUID()), "visible"), "Receiver", receiver);

        var accepted = PrivateChatParser.visibleAfterClientRewrite(original, withoutHover, author);
        assertNotNull(accepted);
        assertEquals(SenderMeta.WhisperDirection.INCOMING, accepted.whisperDirection());
        assertEquals("Blue Fox", accepted.senderComponent().getString());
        assertEquals("visible", accepted.contentComponent().getString());
        assertNull(accepted.senderUuid());
        assertNull(PrivateChatParser.visibleAfterClientRewrite(original, differentEntity, author));
    }

    private static void assertWhisperUnconfirmed(SenderMeta meta) {
        assertNotNull(meta);
        assertFalse(meta.system());
        assertTrue(meta.whisper());
        assertNull(meta.whisperPartner());
        assertNull(meta.whisperPartnerUuid());
    }


    @Test void bothDecoratedWhisperDirectionsResolveByParticipantNotByDisplayName() {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        var from = Component.literal("「 大厅 」[管理] ").append(actor("Red Fox", "Alice", alice));
        var to = Component.literal("《lobby_1》[会员] ").append(actor("Blue Fox", "Bob", bob));
        var incoming = Component.literal("[").append(from).append(" -> ").append(to).append("] 12:34");
        var outgoing = Component.literal("已发送 ").append(from).append(" ➦ ").append(to).append(" : 12:34");
        var receivedRules = List.of("[{display} -> {target}] {message}");
        var sentRules = List.of("已发送 {display} ➦ {target} : {message}");
        var received = ServerTemplateRecognition.parse(incoming, null, "Bob", bob, List.of(), receivedRules,
                sentRules, List.of(), ComponentIdentity.inspect(incoming));
        assertNotNull(received);
        assertEquals(SenderMeta.WhisperDirection.INCOMING, received.whisperDirection());
        assertEquals(alice, received.whisperPartnerUuid());
        assertEquals("Alice", received.whisperPartner());
        assertEquals("12:34", received.contentText());
        var sent = ServerTemplateRecognition.parse(outgoing, null, "Alice", alice, List.of(), receivedRules,
                sentRules, List.of(), ComponentIdentity.inspect(outgoing));
        assertNotNull(sent);
        assertEquals(SenderMeta.WhisperDirection.OUTGOING, sent.whisperDirection());
        assertEquals(bob, sent.whisperPartnerUuid());
        assertEquals("Bob", sent.whisperPartner());
        assertEquals("12:34", sent.contentText());
        var observed = ServerTemplateRecognition.parse(incoming, null, "Monitor", UUID.randomUUID(),
                List.of(), receivedRules, sentRules, List.of(), ComponentIdentity.inspect(incoming));
        assertTrue(observed.system());
        assertNull(observed.whisperPartnerUuid());
    }

    @Test void identicalPrivateFormatsRequireTwoVerifiedParticipantsAndAnUnambiguousLocalRole() {
        UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
        var from = actor("[管理] Red Fox", "Alice", alice);
        var to = actor("[会员] Blue Fox", "Bob", bob);
        var line = Component.literal("私信 ").append(from).append(" → ").append(to).append(" | hi");
        var rules = List.of("私信 {display} → {target} | {message}");
        var sent = ServerTemplateRecognition.parse(line, null, "Alice", alice, List.of(), rules, rules,
                List.of(), ComponentIdentity.inspect(line));
        var received = ServerTemplateRecognition.parse(line, null, "Bob", bob, List.of(), rules, rules,
                List.of(), ComponentIdentity.inspect(line));
        assertEquals(SenderMeta.WhisperDirection.OUTGOING, sent.whisperDirection());
        assertEquals(bob, sent.whisperPartnerUuid());
        assertEquals(SenderMeta.WhisperDirection.INCOMING, received.whisperDirection());
        assertEquals(alice, received.whisperPartnerUuid());
        var noProof = Component.literal("私信 ").append(from).append(" → me | hi");
        for (var unresolved : List.of(
                ServerTemplateRecognition.parse(line, null, "Monitor", UUID.randomUUID(), List.of(), rules, rules,
                        List.of(), ComponentIdentity.inspect(line)),
                ServerTemplateRecognition.parse(noProof, null, "Bob", bob, List.of(), rules, rules,
                        List.of("Alice","Bob"), ComponentIdentity.inspect(noProof)),
                ServerTemplateRecognition.parse(line, null, "Alice", alice, rules, rules, rules,
                        List.of(), ComponentIdentity.inspect(line)))) {
            assertNull(unresolved.whisperPartnerUuid());
            assertTrue(unresolved.system());
        }
    }
}
