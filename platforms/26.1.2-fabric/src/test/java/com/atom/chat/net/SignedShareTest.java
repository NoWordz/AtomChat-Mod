package com.atom.chat.net;

import com.atom.chat.api.card.ComposerLocationCard;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.UUID;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.SignedMessageBody;
import net.minecraft.network.chat.SignedMessageChain;
import net.minecraft.util.Signer;
import net.minecraft.world.entity.player.ProfilePublicKey;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SignedShareTest {
    private static KeyPair profileKeys;

    @BeforeAll
    static void createProfileKeys() throws Exception {
        var generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        profileKeys = generator.generateKeyPair();
    }

    @Test
    void successfulDecodeKeepsNativeBodyAndBindsOnlyItsCard() throws Exception {
        UUID sender = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var card = ComposerLocationCard.create("SignedSender", 8, 70, 19, "minecraft:overworld");
        var pairing = new PlayerCardPairing<UUID>();
        String text = PlayerCardPairing.nativeText(card);
        var body = new SignedMessageBody(text, Instant.now(), 123, LastSeenMessages.EMPTY);
        var signature = encoder(sender, session).pack(body);
        pairing.arm(sender, text, card, 1);
        var accepted = decoder(sender, session).unpack(signature, body);

        assertEquals(sender, accepted.sender());
        assertEquals(signature, accepted.signature());
        assertSame(body, accepted.signedBody());
        pairing.bindAccepted(sender, accepted.signedBody(), accepted.signedContent(), 2);
        assertNull(pairing.takeAccepted(sender, new SignedMessageBody(text, body.timeStamp(), 123, body.lastSeen()), 3));
        assertSame(card, pairing.takeAccepted(sender, accepted.signedBody(), 3));
        assertNull(pairing.takeAccepted(sender, accepted.signedBody(), 4));
    }

    @Test
    void modifiedTextCannotPassMinecraftsSignatureDecoder() {
        UUID sender = UUID.randomUUID();
        UUID session = UUID.randomUUID();
        var body = new SignedMessageBody("original text", Instant.now(), 456, LastSeenMessages.EMPTY);
        var signature = encoder(sender, session).pack(body);
        var changed = new SignedMessageBody("modified text", body.timeStamp(), body.salt(), body.lastSeen());

        assertThrows(SignedMessageChain.DecodeException.class,
                () -> decoder(sender, session).unpack(signature, changed));
    }

    private static SignedMessageChain.Encoder encoder(UUID sender, UUID session) {
        return new SignedMessageChain(sender, session)
                .encoder(Signer.from(profileKeys.getPrivate(), "SHA256withRSA"));
    }

    private static SignedMessageChain.Decoder decoder(UUID sender, UUID session) {
        var profileKey = new ProfilePublicKey(new ProfilePublicKey.Data(
                Instant.now().plusSeconds(60), profileKeys.getPublic(), new byte[0]));
        return new SignedMessageChain(sender, session).decoder(profileKey);
    }
}
