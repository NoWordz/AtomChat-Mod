package com.atom.chat.chat;

import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;

/** Final text-envelope fallback. Attribution evidence and private direction remain separate. */
public final class PrivateMessageRecognition {
    private PrivateMessageRecognition() {}
    public static SenderMeta parse(Component message, UUID self, String ownName, List<String> knownNames,
                                   SenderMeta identity) {
        String raw = message.getString();
        var hit = WhisperTextParser.tryParse(raw, ownName);
        if (hit == null) hit = WhisperTextParser.tryParseAnchored(raw, knownNames);
        if (hit == null) return null;
        if (identity == null || !identity.evidence().confirmsIdentity() || identity.senderUuid() == null) {
            return SenderMeta.systemMeta();
        }
        boolean ownSender = identity.senderUuid().equals(self);
        if (hit.incoming() == ownSender || hit.incoming() && !matchesSender(hit.partnerDisplay(), identity)) {
            return SenderMeta.systemMeta().withEvidence(IdentityEvidence.CONFLICT);
        }
        // A text envelope can explain the format once other guards miss. It cannot identify its recipient.
        return new SenderMeta(identity.senderUuid(), identity.senderName(), identity.profileName(),
                hit.content(), false, true, null, identity.senderComponent(), null,
                identity.evidence(), raw);
    }

    private static boolean matchesSender(String name, SenderMeta identity) {
        return name.equalsIgnoreCase(identity.profileName()) || name.equalsIgnoreCase(identity.senderName())
                || name.equalsIgnoreCase(visibleSender(identity));
    }

    private static String visibleSender(SenderMeta identity) {
        if (identity.senderComponent() == null) return null;
        return identity.senderComponent().getString().strip();
    }
}
