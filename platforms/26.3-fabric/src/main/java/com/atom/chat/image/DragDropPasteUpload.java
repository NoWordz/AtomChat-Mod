package com.atom.chat.image;

import com.atom.chat.AtomChat;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.util.ClipboardImages;
import com.atom.chat.util.ImageFiles;
import java.awt.datatransfer.DataFlavor;
import java.nio.file.Path;
import java.util.List;

public final class DragDropPasteUpload {
    public interface Host {
        boolean worldChatPage();
        ImageUploadPipeline uploads();
    }

    private final Host host;

    public DragDropPasteUpload(Host host) {
        this.host = host;
    }

    public void onFilesDropped(List<Path> files) {
        if (!host.worldChatPage()) return;
        for (Path file : files) {
            if (ImageFiles.isImage(file)) {
                host.uploads().uploadAndAppend(file);
                return;
            }
        }
        if (!files.isEmpty()) {
            AtomChat.LOGGER.info(AtomChatLog.message("resource", "Ignored {} dropped file(s): none was an image"), files.size());
        }
    }

    public void pasteFromClipboard(DataFlavor flavor) {
        Thread worker = new Thread(() -> {
            Path file = ClipboardImages.read(flavor);
            if (file == null) {
                AtomChat.LOGGER.warn(AtomChatLog.message("resource", "Clipboard held no usable image"));
                return;
            }
            host.uploads().uploadAndAppend(file);
        }, "AtomChat-Paste");
        worker.setDaemon(true);
        worker.start();
    }
}
