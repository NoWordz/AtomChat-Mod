package com.atom.chat.chat;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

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

    public static SenderMeta tryParse(Component message) {
        var client = Minecraft.getInstance();
        var player = client == null ? null : client.player;
        return tryParse(message, player == null ? null : player.getName().getString(),
                player == null ? null : player.getUUID());
    }

    static SenderMeta tryParse(Component message, String own, UUID ownUuid) {
        Component envelope = unwrap(message);
        if (!(envelope.getContents() instanceof TranslatableContents tc)) {
            return null;
        }
        String key = tc.getKey();
        Object[] args = tc.getArgs();
        if (key.equals(INCOMING) && args.length >= 2) {
            Component name = asText(args[0]);
            Component content = asText(args[1]);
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
            Component partnerText = asText(args[0]);
            Component content = asText(args[1]);
            var peer = ComponentIdentity.resolveSender(partnerText);
            if (peer.conflict()) return SenderMeta.systemMeta().withEvidence(IdentityEvidence.CONFLICT);
            if (ownUuid == null || peer.uuid() == null || !peer.evidence().confirmsIdentity() || peer.account() == null) {
                return new SenderMeta(ownUuid, own, own, content.getString(), false, true, null,
                        partnerText, content, IdentityEvidence.TRANSLATION, null)
                        .withWhisperDirection(SenderMeta.WhisperDirection.OUTGOING);
            }
            return new SenderMeta(ownUuid, own, own, content.getString(), false, true,
                    peer.account(), Component.literal(own), content, IdentityEvidence.TRANSLATION, null, peer.uuid())
                    .withWhisperDirection(SenderMeta.WhisperDirection.OUTGOING);
        }
        return null;
    }

    /** A client formatter can remove role decoration while the signed packet keeps its identity. */
    public static SenderMeta visibleAfterClientRewrite(SenderMeta original, SenderMeta visible, UUID nativeSender) {
        if (visible == null || visible.system() || original.whisperDirection() != visible.whisperDirection()) {
            return null;
        }
        boolean outgoing = original.whisperDirection() == SenderMeta.WhisperDirection.OUTGOING;
        UUID known = outgoing ? original.whisperPartnerUuid() : nativeSender;
        UUID shown = outgoing ? visible.whisperPartnerUuid() : visible.senderUuid();
        return known != null && shown != null && !known.equals(shown) ? null : visible;
    }

    private static Component unwrap(Component message) {
        Component current = message;
        for (int depth = 0; depth < 32 && current.getContents().equals(Component.empty().getContents()); depth++) {
            Component only = null;
            for (Component sibling : current.getSiblings()) {
                if (sibling.getString().isEmpty()) continue;
                if (only != null) return current;
                only = sibling;
            }
            if (only == null) return current;
            current = only;
        }
        return current;
    }

    private static Component asText(Object arg) {
        return arg instanceof Component text ? text : Component.literal(String.valueOf(arg));
    }

    private static String clean(String s) {
        if (s == null) {
            return null;
        }
        String stripped = s.replaceAll("§.", "").trim();
        return stripped.isEmpty() ? null : stripped;
    }
}
