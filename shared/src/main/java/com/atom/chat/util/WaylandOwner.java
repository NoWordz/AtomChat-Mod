package com.atom.chat.util;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;

import java.lang.ref.Reference;

/** The portal needs an exported token, never a wl_surface address or a guessed XWayland XID. */
record WaylandOwner(String id, Runnable release) implements AutoCloseable {
    static WaylandOwner x11(long xid) {
        if (xid == 0) throw new IllegalStateException("Missing X11 window");
        return new WaylandOwner("x11:" + Long.toHexString(xid), () -> {});
    }

    static WaylandOwner export(long display, long surface) {
        if (display == 0 || surface == 0) throw new IllegalStateException("Missing Wayland surface");
        return new Export(new Pointer(display)).open(new Pointer(surface));
    }

    @Override
    public void close() {
        release.run();
    }

    /** xdg-foreign-unstable-v2, version 1. Use a private queue so roundtrips cannot reenter GLFW/SDL. */
    private static final class Export {
        private static final String LIB = "libwayland-client.so.0";
        private static final Client API = Native.load(LIB, Client.class);
        private static final NativeLibrary LIBRARY = NativeLibrary.getInstance(LIB);
        private static final Pointer REGISTRY = LIBRARY.getGlobalVariableAddress("wl_registry_interface");
        private static final Pointer SURFACE = LIBRARY.getGlobalVariableAddress("wl_surface_interface");
        private static final Protocol EXPORTED = new Protocol("zxdg_exported_v2", "handle", "s");
        private static final Protocol EXPORTER = new Protocol("zxdg_exporter_v2", "export_toplevel", "no");

        private final Pointer display;
        private Pointer queue;
        private Pointer exported;
        private int global;
        private String token;
        private final Global announce = (data, proxy, id, name, version) -> {
            if (EXPORTER.name.equals(name)) global = id;
        };
        private final Remove remove = (data, proxy, id) -> {
            if (id == global) global = 0;
        };
        private final Handle receive = (data, proxy, value) -> token = value;
        private final Memory registryEvents = pointers(CallbackReference.getFunctionPointer(announce),
                CallbackReference.getFunctionPointer(remove));
        private final Memory exportedEvents = pointers(CallbackReference.getFunctionPointer(receive));

        Export(Pointer display) {
            this.display = display;
        }

        WaylandOwner open(Pointer surface) {
            queue = require(API.wl_display_create_queue(display));
            try {
                Pointer registry = registry();
                try {
                    listen(registry, registryEvents);
                    if (global == 0) throw new IllegalStateException("Compositor lacks xdg-foreign-v2");
                    // wl_registry.bind(name, interface, version, new_id)
                    try (Memory args = pointers(null, EXPORTER.getPointer().getPointer(0), null, null)) {
                        args.setInt(0, global);
                        args.setInt(16, 1);
                        Pointer exporter = create(registry, 0, EXPORTER.getPointer(), args);
                        try (Memory exportArgs = pointers(null, surface)) {
                            exported = create(exporter, 1, EXPORTED.getPointer(), exportArgs);
                        } finally {
                            destroy(exporter);
                        }
                    }
                    listen(exported, exportedEvents);
                    if (token == null || token.isBlank()) throw new IllegalStateException("No Wayland export token");
                    return new WaylandOwner("wayland:" + token, this::close);
                } finally {
                    API.wl_proxy_destroy(registry);
                }
            } catch (RuntimeException | Error failure) {
                close();
                throw failure;
            }
        }

        private Pointer registry() {
            Pointer wrapper = require(API.wl_proxy_create_wrapper(display));
            try (Memory args = pointers((Pointer) null)) {
                API.wl_proxy_set_queue(wrapper, queue);
                return create(wrapper, 1, REGISTRY, args);
            } finally {
                API.wl_proxy_wrapper_destroy(wrapper);
            }
        }

        private void listen(Pointer target, Memory events) {
            if (API.wl_proxy_add_listener(target, events, null) != 0
                    || API.wl_display_roundtrip_queue(display, queue) < 0) {
                throw new IllegalStateException("Wayland export roundtrip failed");
            }
        }

        private void close() {
            if (exported != null) destroy(exported);
            API.wl_event_queue_destroy(queue);
            Reference.reachabilityFence(this);
        }

        private static Pointer require(Pointer pointer) {
            if (pointer == null) throw new IllegalStateException("Wayland proxy allocation failed");
            return pointer;
        }

        private static Pointer create(Pointer proxy, int opcode, Pointer type, Memory args) {
            return require(API.wl_proxy_marshal_array_flags(proxy, opcode, type, 1, 0, args));
        }

        private static void destroy(Pointer proxy) {
            API.wl_proxy_marshal_array_flags(proxy, 0, null, 1, 1, null);
        }

        // union wl_argument is pointer-sized on the supported 64-bit Linux runtimes.
        private static Memory pointers(Pointer... values) {
            if (Native.POINTER_SIZE != 8) throw new UnsupportedOperationException("Wayland requires LP64");
            Memory memory = new Memory(8L * values.length);
            memory.write(0, values, 0, values.length);
            return memory;
        }

        @Structure.FieldOrder({"name", "version", "methodCount", "methods", "eventCount", "events"})
        public static final class Protocol extends Structure {
            public String name;
            public int version = 1;
            public int methodCount;
            public Pointer methods;
            public int eventCount;
            public Pointer events;
            private final Message[] messages = (Message[]) new Message().toArray(2);

            Protocol(String name, String second, String signature) {
                this.name = name;
                boolean exporter = signature.equals("no");
                messages[0].name = "destroy";
                messages[0].signature = "";
                messages[1].name = second;
                messages[1].signature = signature;
                messages[1].types = exporter ? pointers(EXPORTED.getPointer(), SURFACE) : pointers((Pointer) null);
                for (var message : messages) message.write();
                methodCount = exporter ? 2 : 1;
                methods = messages[0].getPointer();
                eventCount = exporter ? 0 : 1;
                events = exporter ? null : messages[1].getPointer();
                write();
            }
        }

        @Structure.FieldOrder({"name", "signature", "types"})
        public static final class Message extends Structure {
            public String name;
            public String signature;
            public Pointer types;
        }
    }

    interface Global extends Callback { void invoke(Pointer data, Pointer proxy, int id, String name, int version); }
    interface Remove extends Callback { void invoke(Pointer data, Pointer proxy, int id); }
    interface Handle extends Callback { void invoke(Pointer data, Pointer proxy, String token); }

    interface Client extends Library {
        Pointer wl_display_create_queue(Pointer display);
        void wl_event_queue_destroy(Pointer queue);
        Pointer wl_proxy_create_wrapper(Pointer proxy);
        void wl_proxy_wrapper_destroy(Pointer proxy);
        void wl_proxy_set_queue(Pointer proxy, Pointer queue);
        int wl_proxy_add_listener(Pointer proxy, Pointer listener, Pointer data);
        int wl_display_roundtrip_queue(Pointer display, Pointer queue);
        Pointer wl_proxy_marshal_array_flags(Pointer proxy, int opcode, Pointer type, int version, int flags, Pointer args);
        void wl_proxy_destroy(Pointer proxy);
    }
}
