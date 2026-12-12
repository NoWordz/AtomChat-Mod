package com.atom.chat.util;

import com.sun.jna.Library;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.WString;
import com.sun.jna.win32.StdCallLibrary;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.ref.Reference;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/** NFDe backend using the game's existing JNA runtime on Windows x64. */
final class WindowsFileDialog {
    private static final int OK = 1;
    private static final int CANCEL = 2;
    private static final long ABI_VERSION = 2;
    private static final long WIN32_WINDOW = 1;
    private WindowsFileDialog() {}

    static void register(List<DesktopPicker.Backend> backends, LongSupplier owner) {
        if ("x86-64".equals(com.sun.jna.Platform.ARCH)) {
            backends.add(new DesktopPicker.Backend("NFDe", r -> choose(owner.getAsLong(), r)));
        }
        backends.add(new DesktopPicker.Backend("Win32", r -> common(owner.getAsLong(), r)));
    }

    private static Pointer hwnd(long handle) {
        if (handle == 0) throw new IllegalStateException("Missing game HWND");
        return Pointer.createConstant(handle);
    }

    static Path choose(long handle, DesktopPicker.Request r) {
        Pointer owner = hwnd(handle);
        Api api = ApiLoader.API;
        if (api.NFD_Init() != OK) throw new IllegalStateException(api.NFD_GetError());
        try {
            var pointer = new PointerByReference();
            int status;
            if (!r.save()) {
                var filter = new FilterItem();
                filter.name = r.label();
                filter.spec = String.join(",", r.extensions());
                filter.write();
                var args = new OpenArgs();
                args.filters = filter.getPointer();
                args.filterCount = 1;
                args.directory = r.directory().getAbsolutePath();
                args.owner = owner;
                args.title = r.title();
                status = api.NFD_OpenDialogU8_With_Impl(ABI_VERSION, pointer, args);
                Reference.reachabilityFence(filter);
            } else {
                var args = new SaveArgs();
                args.directory = r.directory().getAbsolutePath();
                args.defaultName = r.suggestedName();
                args.owner = owner;
                args.title = r.title();
                status = api.NFD_SaveDialogU8_With_Impl(ABI_VERSION, pointer, args);
            }
            if (status == CANCEL) return null;
            if (status != OK || pointer.getValue() == null) throw new IllegalStateException(api.NFD_GetError());
            Pointer value = pointer.getValue();
            try {
                return Path.of(value.getString(0, "UTF-8"));
            } finally {
                api.NFD_FreePathU8(value);
            }
        } finally {
            api.NFD_Quit();
        }
    }

    /** System common dialogs use UTF-16 on all Windows architectures, including ARM64. */
    static Path common(long handle, DesktopPicker.Request r) {
        var args = new OpenFileName();
        args.size = args.size();
        args.owner = hwnd(handle);
        args.title = new WString(r.title());
        args.directory = new WString(r.directory().getAbsolutePath());
        // EXPLORER | NOCHANGEDIR | PATHMUSTEXIST | HIDEREADONLY | (OVERWRITEPROMPT or FILEMUSTEXIST)
        args.flags = 0x80000 | 8 | 0x800 | 4 | (r.save() ? 2 : 0x1000);
        args.capacity = 32768;
        try (Memory file = new Memory((long) args.capacity * Native.WCHAR_SIZE)) {
            file.clear();
            args.file = file;
            if (r.save()) file.setWideString(0, r.suggestedName());
            else {
                args.filter = new WString(r.label() + "\0*." + String.join(";*.", r.extensions()) + "\0");
                args.filterIndex = 1;
            }
            Common api = Native.load("comdlg32", Common.class);
            if (r.save() ? api.GetSaveFileNameW(args) : api.GetOpenFileNameW(args)) {
                return Path.of(file.getWideString(0));
            }
            int error = api.CommDlgExtendedError();
            if (error != 0) throw new IllegalStateException("Common dialog error " + error);
            return null;
        }
    }

    interface Common extends StdCallLibrary {
        boolean GetOpenFileNameW(OpenFileName args);
        boolean GetSaveFileNameW(OpenFileName args);
        int CommDlgExtendedError();
    }

    @Structure.FieldOrder({"size", "owner", "instance", "filter", "customFilter", "customSize", "filterIndex",
            "file", "capacity", "fileTitle", "titleSize", "directory", "title", "flags", "offset", "extension",
            "defaultExtension", "data", "hook", "template", "reserved", "reservedSize", "flagsEx"})
    public static final class OpenFileName extends Structure {
        public int size;
        public Pointer owner, instance;
        public WString filter;
        public Pointer customFilter;
        public int customSize, filterIndex;
        public Pointer file;
        public int capacity;
        public Pointer fileTitle;
        public int titleSize;
        public WString directory, title;
        public int flags;
        public short offset, extension;
        public Pointer defaultExtension, data, hook, template, reserved;
        public int reservedSize, flagsEx;
    }

    private static final class ApiLoader {
        static final Api API = load();

        private static Api load() {
            try {
                File binary = Native.extractFromResourcePath("/win32-x86-64/atomchat-nfde.dll",
                        WindowsFileDialog.class.getClassLoader());
                return Native.load(binary.getAbsolutePath(), Api.class, Map.of(Library.OPTION_STRING_ENCODING, "UTF-8"));
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        }
    }

    public interface Api extends Library {
        int NFD_Init();
        void NFD_Quit();
        String NFD_GetError();
        int NFD_OpenDialogU8_With_Impl(long version, PointerByReference path, OpenArgs args);
        int NFD_SaveDialogU8_With_Impl(long version, PointerByReference path, SaveArgs args);
        void NFD_FreePathU8(Pointer path);
    }

    @Structure.FieldOrder({"name", "spec"})
    public static final class FilterItem extends Structure {
        public String name;
        public String spec;

        public FilterItem() {
            setStringEncoding("UTF-8");
        }
    }

    @Structure.FieldOrder({"filters", "filterCount", "directory", "ownerType", "owner", "title", "accept", "cancel"})
    public static final class OpenArgs extends Structure {
        public Pointer filters;
        public int filterCount;
        public String directory;
        public long ownerType = WIN32_WINDOW;
        public Pointer owner;
        public String title;
        public String accept;
        public String cancel;

        public OpenArgs() {
            setStringEncoding("UTF-8");
        }
    }

    @Structure.FieldOrder({"filters", "filterCount", "directory", "defaultName", "ownerType", "owner", "title", "accept", "cancel"})
    public static final class SaveArgs extends Structure {
        public Pointer filters;
        public int filterCount;
        public String directory;
        public String defaultName;
        public long ownerType = WIN32_WINDOW;
        public Pointer owner;
        public String title;
        public String accept;
        public String cancel;

        public SaveArgs() {
            setStringEncoding("UTF-8");
        }
    }
}
