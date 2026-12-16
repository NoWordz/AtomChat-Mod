package com.atom.chat.history;

import com.atom.chat.config.ServerConfigValues.History;
import com.google.gson.JsonParser;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/** One world's public broadcast log. IO is serialized off the server thread. */
public final class ServerHistory implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(ServerHistory.class.getName());
    private final Path file;
    private final LinkedHashMap<UUID,Row> rows = new LinkedHashMap<>();
    private final LinkedHashMap<UUID,Row> online = new LinkedHashMap<>();
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> new Thread(r,"AtomChat public history"));
    private boolean persistent, dirty;
    private int onDisk;
    public record Row(UUID id, HistoryStore.Entry entry) {
        public Row {
            Objects.requireNonNull(id);
            if (entry == null || entry.priv || entry.peer != null || entry.own || entry.timestamp <= 0
                    || entry.componentJson == null) throw new IllegalArgumentException("Invalid public history row");
        }
        public String encode() {
            var object = JsonParser.parseString(HistoryStore.toLine(entry)).getAsJsonObject();
            object.addProperty("broadcastId",id.toString());
            return object.toString();
        }
        public static Row decode(String line) {
            var obj = JsonParser.parseString(line).getAsJsonObject();
            if (!HistoryStore.CHANNEL_PUBLIC.equals(obj.get("ch").getAsString())) throw new IllegalArgumentException("Not public");
            return new Row(UUID.fromString(obj.get("broadcastId").getAsString()),HistoryStore.fromLine(line));
        }
    }
    public static boolean joinEvent(String key) {
        return "multiplayer.player.joined".equals(key) || "multiplayer.player.joined.renamed".equals(key);
    }

    public static boolean publicEvent(String key) {
        return key != null && (key.startsWith("death.attack.") || key.startsWith("death.fell.")
                || joinEvent(key)
                || key.equals("multiplayer.player.left") || key.equals("chat.type.advancement.task")
                || key.equals("chat.type.advancement.goal") || key.equals("chat.type.advancement.challenge"));
    }

    public static void capture(UUID id, java.util.function.Supplier<HistoryStore.Entry> source) {
        var log = com.atom.chat.net.ServerHotReload.history();
        if (log == null) return;
        var options = History.of(com.atom.chat.config.AtomChatServerConfig.get());
        if (!options.save() && !options.distribute()) return;
        try { log.accept(options, id, source.get()); }
        catch (RuntimeException failure) { LOG.log(System.Logger.Level.WARNING,"Cannot encode broadcast",failure); }
    }

    public ServerHistory(Path world) { file = world.resolve("atomchat/history.jsonl"); }
    private void configure(History options) throws IOException {
        if (options.limit()<1 || options.count()<1 || options.count()>500) throw new IllegalArgumentException("Invalid history size");
        if (persistent != options.save()) {
            if (persistent) compact();
            rows.clear(); onDisk=0;
            if (options.save()) {
                try (var input = Files.newBufferedReader(file)) {
                    String line;
                    while ((line=input.readLine())!=null) {
                        onDisk++;
                        try {
                            var row = Row.decode(line);
                            rows.put(row.id(),row);
                            trim(options.limit());
                        } catch (RuntimeException invalid) {
                            LOG.log(System.Logger.Level.WARNING,"Skipping invalid public history row "+onDisk,invalid);
                        }
                    }
                } catch (NoSuchFileException absent) { /* first use */ }
            }
            persistent = options.save();
        }
        trim(persistent ? options.limit() : 0);
        trimOnline(options);
        if (persistent && onDisk>options.limit()) dirty=true;
    }
    private void trim(int limit) {
        while (rows.size()>limit) rows.remove(rows.keySet().iterator().next());
    }
    private void trimOnline(History options) {
        int limit = options.distribute() ? options.count() : 0;
        while (online.size()>limit) online.remove(online.keySet().iterator().next());
    }
    void record(History options, UUID id, HistoryStore.Entry entry) throws IOException {
        var row = new Row(id,entry);
        configure(options);
        if (online.containsKey(id) || rows.containsKey(id)) return;
        if (options.distribute()) {
            online.put(id,row);
            trimOnline(options);
        }
        if (!persistent) return;
        rows.put(id,row);
        trim(options.limit());
        dirty=true;
        Files.createDirectories(file.getParent());
        Files.writeString(file,row.encode()+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
        onDisk++;
        if (onDisk-options.limit()>=Math.max(1,options.limit()/10)) compact();
    }
    List<Row> recent(History options) throws IOException {
        configure(options);
        if (!options.distribute()) return List.of();
        var tail = new LinkedHashMap<UUID,Row>();
        rows.values().stream().skip(Math.max(0,rows.size()-options.count()))
                .filter(row -> !online.containsKey(row.id())).forEach(row -> tail.put(row.id(),row));
        tail.putAll(online);
        return tail.values().stream().skip(Math.max(0,tail.size()-options.count())).toList();
    }
    private void compact() throws IOException {
        if (!dirty) return;
        Files.createDirectories(file.getParent());
        var staged = Files.createTempFile(file.getParent(),"history-",".tmp");
        try {
            try (var out = Files.newBufferedWriter(staged)) {
                for (var row : rows.values()) { out.write(row.encode()); out.newLine(); }
            }
            try { Files.move(staged,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(staged,file,StandardCopyOption.REPLACE_EXISTING); }
            dirty=false; onDisk=rows.size();
        } finally { Files.deleteIfExists(staged); }
    }
    public void configureAsync(History options) {
        io.execute(() -> {
            try {
                configure(options);
                if (persistent && onDisk > options.limit()) compact();
            } catch (IOException | RuntimeException error) {
                LOG.log(System.Logger.Level.ERROR,"Cannot configure public history",error);
            }
        });
    }
    public void accept(History options, UUID id, HistoryStore.Entry entry) {
        io.execute(() -> {
            try { record(options,id,entry); }
            catch (IOException | RuntimeException error) { LOG.log(System.Logger.Level.ERROR,"Cannot store public history",error); }
        });
    }
    public CompletableFuture<List<Row>> replay(History options) {
        return CompletableFuture.supplyAsync(() -> {
            try { return recent(options); }
            catch (IOException error) { throw new UncheckedIOException(error); }
        },io);
    }
    @Override public void close() {
        var flush = io.submit(() -> { compact(); return null; });
        io.shutdown();
        try { flush.get(); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
        catch (ExecutionException failed) { throw new IllegalStateException("Cannot flush public history",failed.getCause()); }
    }
}
