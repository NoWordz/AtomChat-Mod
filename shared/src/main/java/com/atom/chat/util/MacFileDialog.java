package com.atom.chat.util;

import com.sun.jna.Callback;
import com.sun.jna.CallbackReference;
import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

/** AppKit sheets run asynchronously on the Cocoa main thread. No AWT owner or nested run loop. */
final class MacFileDialog {
    private static final NativeLibrary OBJC = NativeLibrary.getInstance("objc");
    private static final Function SEND = OBJC.getFunction("objc_msgSend");

    private MacFileDialog() {}

    interface Completion extends Callback {
        void invoke(Pointer block, long response);
    }

    // A non-capturing 64-bit Apple block. Its descriptor and invoke trampoline must outlive AppKit.
    // DesktopPicker permits only one sheet at a time. Read the URL before leaving the main thread.
    private static final Completion COMPLETE = MacFileDialog::complete;
    private static final Memory DESCRIPTOR = new Memory(16);
    private static final Memory BLOCK = new Memory(32);
    static {
        if (Native.POINTER_SIZE != 8) throw new UnsupportedOperationException("AppKit requires LP64");
        DESCRIPTOR.clear();
        DESCRIPTOR.setLong(8, BLOCK.size());
        BLOCK.clear();
        BLOCK.setPointer(0, NativeLibrary.getInstance("System").getGlobalVariableAddress("_NSConcreteGlobalBlock"));
        BLOCK.setInt(8, 1 << 28); // BLOCK_IS_GLOBAL
        BLOCK.setPointer(16, CallbackReference.getFunctionPointer(COMPLETE));
        BLOCK.setPointer(24, DESCRIPTOR);
    }

    private static Pointer panel;
    private static CompletableFuture<Path> pending;

    private static void complete(Pointer ignored, long response) {
        var result = pending;
        var current = panel;
        pending = null;
        panel = null;
        try {
            if (response == 0) result.complete(null);
            else if (response == 1) {
                Pointer url = send(current, "URL");
                Pointer path = send(send(url, "path"), "UTF8String");
                result.complete(Path.of(path.getString(0, "UTF-8")));
            } else result.completeExceptionally(new IllegalStateException("AppKit response " + response));
        } catch (RuntimeException | LinkageError failure) {
            result.completeExceptionally(failure);
        }
    }

    static CompletableFuture<Path> show(long owner, DesktopPicker.Request r) {
        if (owner == 0) throw new IllegalStateException("Missing NSWindow");
        if (send(type("NSThread"), "isMainThread") == null) throw new IllegalStateException("Not Cocoa main thread");
        Pointer dialog = r.save() ? send(type("NSSavePanel"), "savePanel") : send(type("NSOpenPanel"), "openPanel");
        if (dialog == null) throw new IllegalStateException("No AppKit panel");
        send(dialog, "setTitle:", string(r.title()));
        send(dialog, "setDirectoryURL:", send(type("NSURL"), "fileURLWithPath:", string(r.directory().getAbsolutePath())));
        if (r.save()) send(dialog, "setNameFieldStringValue:", string(r.suggestedName()));
        else {
            Pointer types = send(type("NSMutableArray"), "array");
            for (String ext : r.extensions()) send(types, "addObject:", string(ext));
            send(dialog, "setAllowedFileTypes:", types);
        }
        var result = new CompletableFuture<Path>();
        panel = dialog;
        pending = result;
        send(dialog, "beginSheetModalForWindow:completionHandler:", new Pointer(owner), BLOCK);
        return result;
    }

    private static Pointer type(String name) {
        return OBJC.getFunction("objc_getClass").invokePointer(new Object[]{name});
    }

    private static Pointer string(String value) {
        return send(type("NSString"), "stringWithUTF8String:", (value + '\0').getBytes(StandardCharsets.UTF_8));
    }

    private static Pointer send(Pointer target, String selector, Object... args) {
        if (target == null) throw new IllegalStateException("Missing receiver for " + selector);
        Object[] call = new Object[args.length + 2];
        call[0] = target;
        call[1] = OBJC.getFunction("sel_registerName").invokePointer(new Object[]{selector});
        System.arraycopy(args, 0, call, 2, args.length);
        return SEND.invokePointer(call);
    }
}
