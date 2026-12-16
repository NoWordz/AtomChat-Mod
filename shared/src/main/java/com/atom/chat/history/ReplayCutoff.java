package com.atom.chat.history;

import java.nio.file.*;
import java.io.IOException;

public final class ReplayCutoff {
    private static final System.Logger LOG = System.getLogger(ReplayCutoff.class.getName());
    private static Path path(String key) {
        Path file = HistoryStore.file(key);
        return file.resolveSibling(file.getFileName() + ".cleared");
    }
    public static long read(String key) {
        try {
            long cutoff = Long.parseLong(Files.readString(path(key)));
            return cutoff < 0 ? Long.MAX_VALUE : cutoff;
        } catch (NoSuchFileException empty) { return 0; }
        catch (IOException | NumberFormatException error) {
            LOG.log(System.Logger.Level.WARNING, "Cannot read clear time; suppressing replay",error);
            return Long.MAX_VALUE;
        }
    }
    public static void clear(String key) {
        if (!HistoryStore.isWorldSpecific(key)) return;
        var file = path(key);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, Long.toString(System.currentTimeMillis()));
        } catch (IOException error) {
            LOG.log(System.Logger.Level.ERROR, "Cannot persist history clear time",error);
        }
    }
}
