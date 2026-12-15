package com.atom.chat.chat;

import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import net.minecraft.text.TranslatableTextContent;

/**
 * Vanilla /msg key parser shared by the MessageHandler capture mixin and the
 * ChatHud fallback. Returns structured SenderMeta for
 * commands.message.display.incoming/outgoing, or null for any other message.
 */
public final class PrivateChatParser {
    private static final String INCOMING = "commands.message.display.incoming";
    private static final String OUTGOING = "commands.message.display.outgoing";

    private PrivateChatParser() {}

    public static boolean isOutgoingKey(String key) {
        return OUTGOING.equals(key);
    }

    public static SenderMeta tryParse(Text message) {
        var client = MinecraftClient.getInstance();
        var player = client == null ? null : client.player;
        return tryParse(message, player == null ? null : player.getName().getString(),
                player == null ? null : player.getUuid());
    }

    static SenderMeta tryParse(Text message, String own, UUID ownUuid) {
        Text envelope = unwrap(message);
        if (!(envelope.getContent() instanceof TranslatableTextContent tc)) {
            return null;
        }
        String key = tc.getKey();
        Object[] args = tc.getArgs();
        if (key.equals(INCOMING) && args.length >= 2) {
            Text name = asText(args[0]);
            Text content = visibleBody(envelope, asText(args[1]));
            String display = clean(name.getString());
            var identity = ComponentIdentity.resolveSender(name);
            if (identity.conflict()) return SenderMeta.systemMeta().withEvidence(IdentityEvidence.CONFLICT);
            UUID uuid = identity.evidence() == IdentityEvidence.ENTITY ? identity.uuid() : null;
            String profile = identity.account() != null ? identity.account() : ChatClassifier.profileName(uuid);
            return new SenderMeta(uuid, display, profile, content.getString(), false, true,
                    profile, name, content).withEvidence(IdentityEvidence.TRANSLATION)
                    .withWhisperDirection(SenderMeta.WhisperDirection.INCOMING);
        }
        if (key.equals(OUTGOING) && args.length >= 2) {
            Text partnerText = asText(args[0]);
            Text content = visibleBody(envelope, asText(args[1]));
            var peer = ComponentIdentity.resolveSender(partnerText);
            if (peer.conflict()) return SenderMeta.systemMeta().withEvidence(IdentityEvidence.CONFLICT);
            if (ownUuid == null || peer.uuid() == null || !peer.evidence().confirmsIdentity() || peer.account() == null) {
                return new SenderMeta(ownUuid, own, own, content.getString(), false, true, null,
                        partnerText, content, IdentityEvidence.TRANSLATION, null)
                        .withWhisperDirection(SenderMeta.WhisperDirection.OUTGOING);
            }
            return new SenderMeta(ownUuid, own, own, content.getString(), false, true,
                    peer.account(), Text.literal(own), content, IdentityEvidence.TRANSLATION, null, peer.uuid())
                    .withWhisperDirection(SenderMeta.WhisperDirection.OUTGOING);
        }
        return null;
    }

    /** Only an already identified native whisper may accept an outer action wrapper. */
    static SenderMeta decoratedDelivery(Text delivered) {
        SenderMeta direct = tryParse(delivered);
        if (direct != null || !delivered.getContent().equals(Text.empty().getContent())) return direct;
        var parts = delivered.getSiblings();
        if (parts.size() < 2) return null;
        Text first = parts.get(0);
        if (!(first.getContent() instanceof TranslatableTextContent)) return null;
        SenderMeta parsed = tryParse(first);
        if (parsed == null || parsed.system()) return parsed;
        // Keep the translation and its siblings at their original depth. A command
        // on the translation must never become the parent style of a passive suffix.
        var displayed = Text.empty().setStyle(delivered.getStyle()).append(parsed.contentComponent());
        for (int i = 1; i < parts.size(); i++) displayed.append(parts.get(i));
        return new SenderMeta(parsed.senderUuid(), parsed.senderName(), parsed.profileName(),
                displayed.getString(), false, true, parsed.whisperPartner(), parsed.senderComponent(), displayed,
                parsed.evidence(), parsed.originalContent(), parsed.whisperPartnerUuid())
                .withWhisperDirection(parsed.whisperDirection());
    }

    // Client decorators append actions beside the translation, outside its body argument.
    // Inherit the envelope style without modifying the original contents or sender evidence.
    private static Text visibleBody(Text envelope, Text body) {
        if (envelope.getSiblings().isEmpty() && envelope.getStyle().equals(net.minecraft.text.Style.EMPTY)) return body;
        var result = Text.empty().setStyle(envelope.getStyle()).append(body);
        for (Text sibling : envelope.getSiblings()) result.append(sibling);
        return result;
    }

    private static Text unwrap(Text message) {
        Text current = message;
        for (int depth = 0; depth < 32 && current.getContent().equals(Text.empty().getContent()); depth++) {
            Text only = null;
            for (Text sibling : current.getSiblings()) {
                if (sibling.getString().isEmpty()) continue;
                if (only != null) return current;
                only = sibling;
            }
            if (only == null) return current;
            current = current.getStyle().equals(net.minecraft.text.Style.EMPTY) ? only
                    : only.copy().setStyle(only.getStyle().withParent(current.getStyle()));
        }
        return current;
    }

    private static Text asText(Object arg) {
        return arg instanceof Text text ? text : Text.literal(String.valueOf(arg));
    }

    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String stripped = s.replaceAll("§.", "").trim();
        return stripped.isEmpty() ? null : stripped;
    }
}
