package com.atom.chat.util;

import com.sun.jna.Callback;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.ptr.PointerByReference;

import java.lang.ref.Reference;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** XDG Desktop Portal over the system GIO session bus. Never run a shell or parse command output. */
final class PortalDialog {
    private static final String DESKTOP = "org.freedesktop.portal.Desktop";
    private static final String OBJECT = "/org/freedesktop/portal/desktop";
    private static final Gio G = Native.load("gio-2.0", Gio.class, Map.of(Library.OPTION_STRING_ENCODING, "UTF-8"));

    private PortalDialog() {}

    static Path show(String owner, DesktopPicker.Request r) {
        Pointer context = G.g_main_context_new();
        G.g_main_context_push_thread_default(context);
        try {
            var error = new PointerByReference();
            Pointer bus = check(G.g_bus_get_sync(2, null, error), error);
            try {
                return request(bus, context, owner, r);
            } finally {
                G.g_object_unref(bus);
            }
        } finally {
            G.g_main_context_pop_thread_default(context);
            G.g_main_context_unref(context);
        }
    }

    private static Path request(Pointer bus, Pointer context, String owner, DesktopPicker.Request r) {
        String token = "atomchat" + UUID.randomUUID().toString().replace("-", "");
        String sender = G.g_dbus_connection_get_unique_name(bus).substring(1).replace('.', '_');
        String[] path = {OBJECT + "/request/" + sender + "/" + token};
        var result = new CompletableFuture<Path>();
        Signal response = (connection, source, object, iface, signal, data, ignored) -> {
            if (!path[0].equals(object)) return;
            try {
                result.complete(readResponse(data));
            } catch (RuntimeException | LinkageError failure) {
                result.completeExceptionally(failure);
            }
        };
        Signal lost = (connection, source, object, iface, signal, data, ignored) -> {
            // First use can itself start the portal. Only loss of a previous owner is an error.
            Pointer previous = G.g_variant_get_child_value(data, 1);
            try {
                if (!G.g_variant_get_string(previous, null).isEmpty()) {
                    result.completeExceptionally(new IllegalStateException("Portal service changed owner"));
                }
            } finally {
                G.g_variant_unref(previous);
            }
        };
        // Subscribe before the call. This private context dispatches only after its returned path is known.
        int subscription = G.g_dbus_connection_signal_subscribe(bus, DESKTOP, "org.freedesktop.portal.Request",
                "Response", null, null, 0, response, null, null);
        int watcher = G.g_dbus_connection_signal_subscribe(bus, "org.freedesktop.DBus", "org.freedesktop.DBus",
                "NameOwnerChanged", "/org/freedesktop/DBus", DESKTOP, 0, lost, null, null);
        try {
            if (subscription == 0 || watcher == 0) throw new IllegalStateException("Cannot monitor portal");
            var error = new PointerByReference();
            var focus = SwayPickerFocus.before(owner, r.title());
            String title = focus == null ? r.title() : focus.title();
            Pointer parameters = check(G.g_variant_parse(null, parameters(owner, token, r, title), null, null, error), error);
            Pointer reply = check(G.g_dbus_connection_call_sync(bus, DESKTOP, OBJECT,
                    "org.freedesktop.portal.FileChooser", r.save() ? "SaveFile" : "OpenFile",
                    parameters, null, 0, -1, null, error), error);
            try {
                if (!"(o)".equals(G.g_variant_get_type_string(reply))) {
                    throw new IllegalStateException("Unexpected portal request handle");
                }
                path[0] = firstString(reply);
            } finally {
                G.g_variant_unref(reply);
            }
            if (focus != null) focus.opened(result, PortalDialog::gtkProcess);
            while (!result.isDone()) {
                if (G.g_dbus_connection_is_closed(bus)) throw new IllegalStateException("Session bus closed");
                G.g_main_context_iteration(context, true);
            }
            return result.join();
        } finally {
            result.cancel(false);
            if (subscription != 0) G.g_dbus_connection_signal_unsubscribe(bus, subscription);
            if (watcher != 0) G.g_dbus_connection_signal_unsubscribe(bus, watcher);
            Reference.reachabilityFence(response);
            Reference.reachabilityFence(lost);
        }
    }

    private static long gtkProcess() {
        var error = new PointerByReference();
        Pointer bus = check(G.g_bus_get_sync(2, null, error), error);
        try {
            Pointer name = check(G.g_variant_parse(null, "('org.freedesktop.impl.portal.desktop.gtk',)",
                    null, null, error), error);
            Pointer reply = check(G.g_dbus_connection_call_sync(bus, "org.freedesktop.DBus", "/org/freedesktop/DBus",
                    "org.freedesktop.DBus", "GetConnectionUnixProcessID", name, null, 0, 500, null, error), error);
            try {
                if (!"(u)".equals(G.g_variant_get_type_string(reply))) return -1;
                Pointer pid = G.g_variant_get_child_value(reply, 0);
                try { return Integer.toUnsignedLong(G.g_variant_get_uint32(pid)); }
                finally { G.g_variant_unref(pid); }
            } finally { G.g_variant_unref(reply); }
        } finally { G.g_object_unref(bus); }
    }

    private static String quote(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "\\'") + "'";
    }

    static String parameters(String owner, String token, DesktopPicker.Request r) {
        return parameters(owner, token, r, r.title());
    }

    private static String parameters(String owner, String token, DesktopPicker.Request r, String title) {
        StringBuilder options = new StringBuilder("{'handle_token': <").append(quote(token))
                .append(">, 'modal': <true>, 'current_folder': <b'");
        for (byte b : r.directory().getAbsolutePath().getBytes(StandardCharsets.UTF_8)) {
            options.append('\\').append(Integer.toOctalString(512 + (b & 255)).substring(1));
        }
        options.append("'>");
        if (r.save()) {
            options.append(", 'current_name': <").append(quote(r.suggestedName())).append(">");
        } else {
            String patterns = r.extensions().stream().map(ext -> "(uint32 0, '*."
                    + ext.chars().mapToObj(c -> "[" + (char) c + (char) Character.toUpperCase(c) + "]")
                            .collect(Collectors.joining()) + "')").collect(Collectors.joining(", "));
            options.append(", 'filters': <[(").append(quote(r.label())).append(", [").append(patterns)
                    .append("])]>");
        }
        return "(" + quote(owner) + ", " + quote(title) + ", " + options + "})";
    }

    static Path readResponse(Pointer response) {
        if (!"(ua{sv})".equals(G.g_variant_get_type_string(response))) {
            throw new IllegalStateException("Unexpected portal response");
        }
        Pointer status = G.g_variant_get_child_value(response, 0);
        try {
            return new Response(G.g_variant_get_uint32(status)).resolve(() -> readSelection(response));
        } finally {
            G.g_variant_unref(status);
        }
    }

    record Response(int code) {
        Path resolve(Supplier<Path> selection) {
            return switch (code) {
                case 0 -> selection.get();
                case 1 -> null;
                case 2 -> {
                    // GTK also sends "other" for Escape. The request ended, so never open another picker.
                    DesktopPicker.reportNoSelection("Portal response 2 (other/unknown)");
                    yield null;
                }
                default -> throw new IllegalStateException("Portal response " + code);
            };
        }
    }

    private static Path readSelection(Pointer response) {
        Pointer values = G.g_variant_get_child_value(response, 1);
        try {
            Pointer uris = G.g_variant_lookup_value(values, "uris", null);
            if (uris == null) throw new IllegalStateException("No portal URIs");
            try {
                if (!"as".equals(G.g_variant_get_type_string(uris))) throw new IllegalStateException("Invalid URIs");
                return Path.of(URI.create(firstString(uris)));
            } finally {
                G.g_variant_unref(uris);
            }
        } finally {
            G.g_variant_unref(values);
        }
    }

    private static String firstString(Pointer tuple) {
        if (G.g_variant_n_children(tuple) != 1) throw new IllegalStateException("Expected a single portal value");
        Pointer child = G.g_variant_get_child_value(tuple, 0);
        try {
            String value = G.g_variant_get_string(child, null);
            if (value == null || value.isEmpty()) throw new IllegalStateException("Missing portal value");
            return value;
        } finally {
            G.g_variant_unref(child);
        }
    }

    private static Pointer check(Pointer value, PointerByReference error) {
        if (value != null) return value;
        Pointer details = error.getValue();
        if (details == null) throw new IllegalStateException("GIO request failed");
        try {
            throw new IllegalStateException(details.getPointer(8).getString(0, "UTF-8"));
        } finally {
            G.g_error_free(details);
        }
    }

    interface Signal extends Callback {
        void invoke(Pointer bus, String sender, String object, String iface, String signal, Pointer params, Pointer data);
    }

    interface Gio extends Library {
        Pointer g_main_context_new();
        void g_main_context_push_thread_default(Pointer context);
        void g_main_context_pop_thread_default(Pointer context);
        void g_main_context_unref(Pointer context);
        boolean g_main_context_iteration(Pointer context, boolean block);
        Pointer g_bus_get_sync(int type, Pointer cancel, PointerByReference error);
        String g_dbus_connection_get_unique_name(Pointer bus);
        boolean g_dbus_connection_is_closed(Pointer bus);
        int g_dbus_connection_signal_subscribe(Pointer bus, String sender, String iface, String signal,
                String path, String arg0, int flags, Signal callback, Pointer data, Pointer destroy);
        void g_dbus_connection_signal_unsubscribe(Pointer bus, int subscription);
        Pointer g_dbus_connection_call_sync(Pointer bus, String dest, String path, String iface, String method,
                Pointer parameters, Pointer type, int flags, int timeout, Pointer cancel, PointerByReference error);
        Pointer g_variant_parse(Pointer type, String text, Pointer limit, Pointer end, PointerByReference error);
        Pointer g_variant_get_child_value(Pointer value, long index);
        long g_variant_n_children(Pointer value);
        int g_variant_get_uint32(Pointer value);
        String g_variant_get_type_string(Pointer value);
        String g_variant_get_string(Pointer value, Pointer length);
        Pointer g_variant_lookup_value(Pointer dict, String key, Pointer type);
        void g_variant_unref(Pointer value);
        void g_object_unref(Pointer object);
        void g_error_free(Pointer error);
    }
}
