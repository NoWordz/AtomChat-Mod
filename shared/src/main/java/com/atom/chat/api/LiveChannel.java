package com.atom.chat.api;
import java.util.*;
import java.util.function.Consumer;
import com.atom.chat.net.Host;

/** Game-thread endpoints for optional, connection-scoped add-ons. */
public final class LiveChannel {
    private LiveChannel() {}
    private static final List<java.util.function.Predicate<UUID>> permissions=new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Server moderation integrations can deny live chat for muted players. */
    public static void restrict(java.util.function.Predicate<UUID> permits){permissions.add(Objects.requireNonNull(permits));}
    private static boolean allowed(Object player){return Host.allowsLive(player) && permissions.stream().allMatch(rule->rule.test(Host.playerId(player)));}
    public record Peer(UUID id,String name,String team,Object connection,Consumer<String> output,java.util.function.BooleanSupplier permitted,java.util.function.Supplier<String> display) {
        public Peer(UUID id,String name,String team,Object connection,Consumer<String> output){this(id,name,team,connection,output,()->true,()->name);}
        public boolean allowed(){return permitted.getAsBoolean();}
        public String displayName(){return display.get();}
        public void send(String data) { if (allowed() && data.length()<=7000) output.accept(data); }
    }
    public interface Server {
        void receive(Peer peer,String data);
        void leave(UUID id);
        void tick(Peer peer);
    }
    public interface Client {
        void receive(String data);
        void connected(Consumer<String> send);
        void disconnected();
        default void tick() {}
    }
    private static final Map<String,Server> servers=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Map<String,Client> clients=new java.util.concurrent.ConcurrentHashMap<>();
    public static void server(String channel,Server handler) { servers.put(channel,handler); }
    public static void client(String channel,Client handler) { clients.put(channel,handler); }
    public static void receive(Object player,String channel,String data,Consumer<String> reply) {
        var endpoint=servers.get(channel);
        if(endpoint==null || data==null || data.length()>7000) return;
        if(allowed(player))endpoint.receive(peer(player,reply),data);
    }
    private static Peer peer(Object player,Consumer<String> reply) {
        var id=Host.playerId(player);var team=Host.team(player);
        return new Peer(id,Host.playerName(player),team,player,reply,()->allowed(player) && Objects.equals(team,Host.team(player)) && Host.playerById(Host.serverOf(player),id)==player,()->Host.displayName(player));
    }
    public static void tick(Object player,java.util.function.BiConsumer<String,String> reply) {
        if(!allowed(player)){leave(Host.playerId(player));return;}
        servers.forEach((k,h)->h.tick(peer(player,s->reply.accept(k,s))));
    }
    public static void leave(UUID id) { servers.values().forEach(h->h.leave(id)); }
    public static void start(java.util.function.BiConsumer<String,String> send) {
        clients.forEach((k,h)->h.connected(s->{if(s.length()<=7000)send.accept(k,s);}));
    }
    public static void deliver(String channel,String data) {
        Client h=channel==null?null:clients.get(channel);
        if(h!=null && data!=null && data.length()<=7000) h.receive(data);
    }
    public static void clientTick() { clients.values().forEach(Client::tick); }
    public static void stop() { clients.values().forEach(Client::disconnected); }
}
