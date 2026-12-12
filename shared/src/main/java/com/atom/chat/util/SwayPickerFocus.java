package com.atom.chat.util;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/** GTK sometimes requests activation with serial 0. Sway rejects it for a fullscreen parent. */
final class SwayPickerFocus {
    private static final byte[] MAGIC = "i3-ipc".getBytes(StandardCharsets.US_ASCII);
    private final String title;
    private final UnixDomainSocketAddress address;
    private final long parent;

    private SwayPickerFocus(String title, UnixDomainSocketAddress address, long parent) {
        this.title = title;
        this.address = address;
        this.parent = parent;
    }

    static SwayPickerFocus before(String owner, String title) {
        if (!owner.startsWith("wayland:")) return null;
        String socket = System.getenv("SWAYSOCK");
        if (socket == null || socket.isBlank()) return null;
        try {
            var address = UnixDomainSocketAddress.of(socket);
            var snapshot = inspect(exchange(address, 4, "", 200), title, ProcessHandle.current().pid());
            if (snapshot.parent <= 0 || snapshot.picker != 0) return null;
            return new SwayPickerFocus(requestTitle(title, java.util.UUID.randomUUID()), address, snapshot.parent);
        } catch (IOException | RuntimeException problem) {
            diagnostic(problem);
            return null;
        }
    }

    // GTK shares a PID between applications. Correlate the exact title returned by Sway with this
    // request, even when another application uses the same label. Default-ignorable variation
    // selectors after a word joiner leave the visible label intact. If stripped, do not focus.
    static String requestTitle(String label, java.util.UUID id) {
        StringBuilder tagged = new StringBuilder(label).append('\u2060');
        for (long value : new long[]{id.getMostSignificantBits(), id.getLeastSignificantBits()}) {
            for (int i = 0; i < 16; i++, value >>>= 4) tagged.append((char) (0xFE00 + (value & 15)));
        }
        return tagged.toString();
    }

    String title() { return title; }

    void opened(CompletableFuture<?> result, LongSupplier gtkPid) {
        Thread worker = new Thread(() -> {
            try {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                long pid = ProcessHandle.current().pid();
                while (!result.isDone() && System.nanoTime() < deadline) {
                    Thread.sleep(75);
                    Snapshot current = inspect(exchange(address, 4, "", 750), title, pid);
                    if (current.parent != parent || current.picker < 0) return;
                    if (current.picker == 0) continue;
                    if (current.pid <= 0 || current.pid != gtkPid.getAsLong()) return;
                    // Recheck after the bus round trip. Never steal focus back after a user switched away.
                    if (!current.equals(inspect(exchange(address, 4, "", 750), title, pid)) || result.isDone()) return;
                    var reply = exchange(address, 0, "[con_id=" + current.picker + "] focus", 750).getAsJsonArray();
                    if (reply.size() != 1 || !reply.get(0).getAsJsonObject().get("success").getAsBoolean()) {
                        throw new IOException("Sway declined file picker focus");
                    }
                    return;
                }
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException | LinkageError problem) {
                diagnostic(problem);
            }
        }, "AtomChat-SwayPicker");
        worker.setDaemon(true);
        worker.start();
    }

    record Snapshot(long parent, long picker, long pid) {}

    static Snapshot inspect(JsonElement tree, String title, long pid) {
        List<JsonObject> workspaces = new ArrayList<>();
        collect(tree.getAsJsonObject(), "workspace", workspaces);
        for (var workspace : workspaces) {
            List<JsonObject> windows = new ArrayList<>();
            collect(workspace, "con", windows);
            collect(workspace, "floating_con", windows);
            long parent = 0, picker = 0, gtk = 0;
            for (var window : windows) {
                if (!window.has("pid") || window.get("pid").isJsonNull()) continue;
                if (window.get("pid").getAsLong() == pid && window.get("focused").getAsBoolean()
                        && window.get("fullscreen_mode").getAsInt() != 0) {
                    parent = window.get("id").getAsLong();
                } else if (title.equals(text(window, "name")) && "xdg-desktop-portal-gtk".equals(text(window, "app_id"))
                        && "xdg_shell".equals(text(window, "shell"))) {
                    picker = picker == 0 && window.get("visible").getAsBoolean() ? window.get("id").getAsLong() : -1;
                    gtk = window.get("pid").getAsLong();
                }
            }
            if (parent > 0) return new Snapshot(parent, picker, gtk);
        }
        return new Snapshot(0, 0, 0);
    }

    private static String text(JsonObject node, String key) {
        var value = node.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsString();
    }

    private static void collect(JsonObject node, String type, List<JsonObject> found) {
        if (type.equals(text(node, "type"))) found.add(node);
        for (var key : List.of("nodes", "floating_nodes")) {
            if (node.has(key)) for (var child : node.getAsJsonArray(key)) collect(child.getAsJsonObject(), type, found);
        }
    }

    /** Sway IPC uses native-endian lengths and opcodes. Limit each exchange independently of the portal. */
    private static JsonElement exchange(UnixDomainSocketAddress socket, int opcode, String command, int timeoutMs) throws IOException {
        try (var channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
            channel.configureBlocking(false);
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs);
            channel.connect(socket);
            while (!channel.finishConnect()) pause(deadline);
            byte[] data = command.getBytes(StandardCharsets.US_ASCII);
            var request = ByteBuffer.allocate(14 + data.length).order(ByteOrder.nativeOrder());
            request.put(MAGIC).putInt(data.length).putInt(opcode).put(data).flip();
            while (request.hasRemaining()) if (channel.write(request) == 0) pause(deadline);
            var header = read(channel, 14, deadline);
            for (byte b : MAGIC) if (b != header.get()) throw new IOException("Invalid Sway header");
            int length = header.getInt();
            if (header.getInt() != opcode || length < 1 || length > 4194304) throw new IOException("Invalid Sway reply");
            return JsonParser.parseString(StandardCharsets.UTF_8.decode(read(channel, length, deadline)).toString());
        }
    }

    private static ByteBuffer read(SocketChannel channel, int count, long deadline) throws IOException {
        var bytes = ByteBuffer.allocate(count).order(ByteOrder.nativeOrder());
        while (bytes.hasRemaining()) {
            int n = channel.read(bytes);
            if (n < 0) throw new IOException("Sway disconnected");
            if (n == 0) pause(deadline);
        }
        return bytes.flip();
    }

    private static void pause(long deadline) throws IOException {
        if (System.nanoTime() >= deadline || Thread.currentThread().isInterrupted()) throw new IOException("Sway timeout");
        java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
    }

    private static void diagnostic(Throwable problem) {
        AtomChat.LOGGER.warn(AtomChatLog.message("ui", "Leaving portal keyboard focus to Sway"), problem);
    }
}
