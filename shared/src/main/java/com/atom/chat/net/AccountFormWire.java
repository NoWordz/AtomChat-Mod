package com.atom.chat.net;

import com.atom.chat.api.auth.AccountForms.Mode;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;

/** Small bounded packets. Credentials use a mutable buffer so both endpoints can clear it. */
public final class AccountFormWire {
    public static final int MAX_BYTES = 512;
    public static final int MAX_USERNAME = 48;
    public static final int MAX_PASSWORD = 128;
    private static final int OPEN = 1, RESULT = 2, SUBMIT = 3, CANCEL = 4;

    public record Prompt(UUID id, Mode mode) {}
    public record Result(UUID id, int attempt, boolean accepted) {}
    public record Submission(UUID id, int attempt, String user, char[] secret) implements AutoCloseable {
        public boolean cancelled() { return attempt == 0; }
        @Override public void close() { Arrays.fill(secret, '\0'); }
    }

    private AccountFormWire() {}

    public static byte[] open(UUID id, Mode mode) {
        return packet(OPEN, id, out -> out.writeByte(mode.ordinal()));
    }

    public static byte[] result(UUID id, int attempt, boolean accepted) {
        return packet(RESULT, id, out -> {
            out.writeInt(attempt);
            out.writeBoolean(accepted);
        });
    }

    public static byte[] cancel(UUID id) {
        return packet(CANCEL, id, out -> {});
    }

    public static byte[] submit(UUID id, int attempt, String user, char[] secret) {
        if (attempt <= 0 || !valid(user, secret)) throw new IllegalArgumentException("Invalid account form input");
        return packet(SUBMIT, id, out -> {
            out.writeInt(attempt);
            out.writeUTF(user);
            out.writeShort(secret.length);
            for (char c : secret) out.writeChar(c);
        });
    }

    public static boolean valid(String user, char[] secret) {
        if (user.isBlank() || user.length() > MAX_USERNAME || user.chars().anyMatch(Character::isISOControl)
                || secret.length == 0 || secret.length > MAX_PASSWORD) return false;
        for (char c : secret) if (Character.isISOControl(c)) return false;
        return true;
    }

    public static Object readServer(byte[] packet) {
        if (packet.length > MAX_BYTES) return null;
        try (var in = new DataInputStream(new ByteArrayInputStream(packet))) {
            int kind = in.readUnsignedByte();
            UUID id = id(in);
            if (kind == OPEN) {
                int mode = in.readUnsignedByte();
                Mode[] modes = Mode.values();
                if (mode < modes.length && in.available() == 0) return new Prompt(id, modes[mode]);
            } else if (kind == RESULT) {
                int attempt = in.readInt();
                boolean accepted = in.readBoolean();
                if (attempt > 0 && in.available() == 0) return new Result(id, attempt, accepted);
            }
        } catch (IOException ignored) {
            // A partial packet has no effect.
        }
        return null;
    }

    public static Submission readClient(byte[] packet) {
        if (packet.length > MAX_BYTES) return null;
        try (var in = new DataInputStream(new ByteArrayInputStream(packet))) {
            int kind = in.readUnsignedByte();
            UUID id = id(in);
            if (kind == CANCEL && in.available() == 0) return new Submission(id, 0, "", new char[0]);
            if (kind != SUBMIT) return null;
            int attempt = in.readInt();
            String user = in.readUTF();
            int length = in.readUnsignedShort();
            if (attempt <= 0 || length > MAX_PASSWORD || in.available() != length * 2) return null;
            char[] secret = new char[length];
            for (int i = 0; i < length; i++) secret[i] = in.readChar();
            if (valid(user, secret)) return new Submission(id, attempt, user, secret);
            Arrays.fill(secret, '\0');
        } catch (IOException ignored) {
            // A partial packet has no effect.
        }
        return null;
    }

    private static UUID id(DataInputStream in) throws IOException {
        return new UUID(in.readLong(), in.readLong());
    }

    @FunctionalInterface
    private interface Body {
        void write(DataOutputStream out) throws IOException;
    }

    private static byte[] packet(int kind, UUID id, Body body) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeByte(kind);
            out.writeLong(id.getMostSignificantBits());
            out.writeLong(id.getLeastSignificantBits());
            body.write(out);
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException("Cannot encode account form packet", impossible);
        }
    }
}
