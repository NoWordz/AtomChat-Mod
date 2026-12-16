package com.atom.chat.net;

import com.atom.chat.config.*;
import java.util.*;
import java.util.concurrent.*;

/** Server-thread ownership; workers never access players. */
final class HistoryDelivery {
    private static final Map<UUID, CompletableFuture<List<AdminProtocol.Chunk>>> requests = new HashMap<>();
    static void forget(UUID id) { requests.remove(id); }
    static void request(UUID id, AdminProtocol.Request request) {
        var log = ServerHotReload.history();
        var options = ServerConfigValues.History.of(AtomChatServerConfig.get());
        if (log == null || !options.distribute() || requests.containsKey(id)) return;
        long cutoff = Long.parseLong(request.name());
        if (cutoff < 0) return;
        requests.put(id, log.replay(options).thenApplyAsync(rows -> {
            var lines = rows.stream().filter(row -> row.entry().timestamp > cutoff)
                    .map(com.atom.chat.history.ServerHistory.Row::encode).toList();
            var reply = new AdminProtocol.Reply("history", true, "", null, null, null, request.requestId(), lines);
            return AdminProtocol.chunks(AdminProtocol.JSON.toJson(reply));
        }));
    }
    static void pump(UUID id, Map<UUID,Queue<AdminProtocol.Chunk>> outgoing) {
        var pending = requests.get(id);
        if (pending == null) return;
        if (AtomChatServerConfig.get().historyDistribute) {
            if (!pending.isDone()) return;
            try {
                var chunks = pending.join();
                var queue = outgoing.computeIfAbsent(id, key -> new ArrayDeque<>());
                if (queue.size() + chunks.size() > 4224) return;
                queue.addAll(chunks);
            } catch (CompletionException failure) {
                System.getLogger(HistoryDelivery.class.getName()).log(System.Logger.Level.ERROR,"History delivery failed",failure);
            }
        }
        requests.put(id, null);
    }
}
