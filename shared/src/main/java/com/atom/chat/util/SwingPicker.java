package com.atom.chat.util;

import javax.swing.Action;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.filechooser.FileFilter;
import javax.swing.filechooser.FileView;
import java.awt.FileDialog;
import java.awt.Frame;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.awt.event.ActionEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

final class SwingPicker {
    private SwingPicker() {}

    private static Path onEdt(Supplier<Path> show) {
        if (SwingUtilities.isEventDispatchThread()) return show.get();
        var result = new CompletableFuture<Path>();
        SwingUtilities.invokeLater(() -> {
            try {
                result.complete(show.get());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        return result.join();
    }

    // Last system implementation where no window-system-specific bridge is available.
    static Path systemDialog(DesktopPicker.Request r) {
        AwtDisplay.claim();
        if (!AwtDisplay.usable() || AwtDisplay.failure() != null) {
            throw new IllegalStateException("AWT " + AwtDisplay.outcome(), AwtDisplay.failure());
        }
        return onEdt(() -> {
            var dialog = new FileDialog((Frame) null, r.title(), r.save() ? FileDialog.SAVE : FileDialog.LOAD);
            try {
                dialog.setDirectory(r.directory().getAbsolutePath());
                if (r.save()) dialog.setFile(r.suggestedName());
                else dialog.setFilenameFilter((dir, name) -> r.accept().test(name));
                dialog.setAlwaysOnTop(true);
                dialog.setVisible(true);
                return dialog.getFile() == null ? null : new File(dialog.getDirectory(), dialog.getFile()).toPath();
            } finally {
                dialog.dispose();
            }
        });
    }

    static Path choose(DesktopPicker.Request request, String invalidTitle) {
        return onEdt(() -> showChooser(request, invalidTitle));
    }

    private static Path showChooser(DesktopPicker.Request request, String invalidTitle) {
        Predicate<String> accept = request.accept();
        JFileChooser chooser = request.save() ? new JFileChooser() : new JFileChooser() {
            @Override
            public void approveSelection() {
                File file = getSelectedFile();
                if (file != null && file.isFile() && accept.test(file.getName())) {
                    super.approveSelection();
                } else if (SwingUtilities.getWindowAncestor(this) instanceof java.awt.Dialog dialog) {
                    dialog.setTitle(invalidTitle);
                }
            }
        };
        chooser.setDialogTitle(request.title());
        chooser.setCurrentDirectory(request.directory());
        if (request.save()) {
            chooser.setSelectedFile(new File(request.directory(), request.suggestedName()));
        } else {
            chooser.setAcceptAllFileFilterUsed(false);
            chooser.setFileFilter(new FileFilter() {
                @Override
                public boolean accept(File file) {
                    return file.isDirectory() || accept.test(file.getName());
                }

                @Override
                public String getDescription() {
                    return request.label();
                }
            });
            switchToDetailsView(chooser);
            chooser.setFileView(new ThumbnailFileView(chooser));
        }
        JFrame frame = new JFrame(request.title());
        try {
            frame.setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            frame.setAlwaysOnTop(true);
            frame.toFront();
            int result = request.save() ? chooser.showSaveDialog(frame) : chooser.showOpenDialog(frame);
            if (result == JFileChooser.CANCEL_OPTION) return null;
            if (result != JFileChooser.APPROVE_OPTION || chooser.getSelectedFile() == null) {
                throw new IllegalStateException("No file returned by Swing");
            }
            return chooser.getSelectedFile().toPath();
        } finally {
            frame.dispose();
        }
    }

    /**
     * JFileChooser has no public view-type setter; the FilePane registers
     * standard actions on the chooser's action map, so invoking the details
     * action before the dialog is shown gives us the same effect as the user
     * clicking the toolbar's details toggle.
     */
    private static void switchToDetailsView(JFileChooser chooser) {
        Action details = chooser.getActionMap().get("viewTypeDetails");
        if (details != null) {
            details.actionPerformed(new ActionEvent(chooser, ActionEvent.ACTION_PERFORMED,
                    "viewTypeDetails"));
        }
    }

    /**
     * Supplies inline thumbnails as file icons. The first paint of an image row
     * returns no custom icon (so the default file icon is used); a small decoder
     * thread then produces a 48px thumbnail and repaints the chooser. Decoding
     * reuses {@link ImagePreview#decode}'s subsampling path, so huge photos are
     * never read at full resolution on the EDT.
     */
    private static final class ThumbnailFileView extends FileView {
        private static final int THUMB_SIZE = 48;
        private static final ExecutorService LOADER = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "AtomChat-Thumbnail");
            t.setDaemon(true);
            return t;
        });

        private final JFileChooser chooser;
        private final ConcurrentMap<String, ImageIcon> cache = new ConcurrentHashMap<>();
        private final Set<String> loading = ConcurrentHashMap.newKeySet();

        private ThumbnailFileView(JFileChooser chooser) {
            this.chooser = chooser;
        }

        @Override
        public Icon getIcon(File file) {
            if (file == null || !file.isFile() || !ImageFiles.isImageName(file.getName())) {
                return null;
            }
            String key = file.getAbsolutePath();
            Icon cached = cache.get(key);
            if (cached != null) {
                return cached;
            }
            if (!loading.add(key)) {
                return null;
            }
            LOADER.execute(() -> {
                BufferedImage image = ImagePreview.decode(file, THUMB_SIZE, THUMB_SIZE);
                if (image != null) {
                    cache.put(key, new ImageIcon(image));
                }
                loading.remove(key);
                if (image != null) {
                    SwingUtilities.invokeLater(chooser::repaint);
                }
            });
            return null;
        }
    }
}
