package com.atom.chat.net;

import com.atom.chat.config.*;
import com.atom.chat.chat.ServerTemplateStore;
import java.util.*;
import java.util.function.Consumer;

/** Client-thread session. Connection and operation identity keep late replies away from a newer draft. */
public final class ConfigAdminClient {
    private ConfigAdminClient(){}
    private static AdminProtocol.Receiver receiver=new AdminProtocol.Receiver();
    private static final Queue<AdminProtocol.Chunk> outgoing=new ArrayDeque<>();
    private record FileRequest(AdminAsset expected,Consumer<byte[]> receive,ServerConfigPage owner){}
    private static final Map<String,FileRequest> files=new HashMap<>();
    private static String detail="",pendingOpen,pendingSave,pendingStatus;
    private static ServerConfigPage saveOwner;
    private record AvatarRequest(String id, ServerConfigPage owner, long deadline, byte[] png) {}
    private record Conflict(String id, ServerConfigPage owner, AvatarRequest avatar) {}
    private static Conflict conflict;
    private static AvatarRequest avatarRequest;
    private static final PublicAvatarSubscription publicAvatar = new PublicAvatarSubscription();
    private static boolean joined, templatesSubscribed, requestedHistory;
    private static String historyRequest, historyKey;
    public static void cancelHistory() { historyRequest = null; }
    private static ConfigAdminServer.SyncStatus sync;
    private static long pollUntil,lastPoll;
    public static ConfigAdminServer.SyncStatus sync(){return sync;}
    public static String detail(){return detail;}
    public static void onJoin(){
        onDisconnect();
        joined = true;
    }

    // The admin channel is optional and may become available after the pack channel.
    // The first tick after joining and each opt-in use the same handshake.
    static void updateReception(boolean enabled, boolean available, Consumer<AdminProtocol.Request> enqueue) {
        boolean subscribe = enabled && available;
        if (templatesSubscribed != subscribe) {
            templatesSubscribed = subscribe;
            if (subscribe) enqueue.accept(new AdminProtocol.Request("hello", 0, null, null, null, null));
            else ServerTemplateStore.clear();
        }
        var subscription = publicAvatar.update(enabled, available);
        if (subscription != null) enqueue.accept(subscription);
    }

    private static boolean liveStarted;
    public static void onDisconnect(){
        if(liveStarted) com.atom.chat.api.LiveChannel.stop();
        liveStarted=false;
        joined = templatesSubscribed = requestedHistory = false;
        historyRequest = historyKey = null;
        publicAvatar.reset();
        com.atom.chat.render.PublicChatAvatarPaint.clear();
        conflict=null;avatarRequest=null;outgoing.clear();files.clear();receiver=new AdminProtocol.Receiver();ServerTemplateStore.clear();
        detail="";sync=null;pollUntil=lastPoll=0;pendingOpen=pendingSave=pendingStatus=null;saveOwner=null;
    }
    public static void tick(){
        if (!joined) return;
        if (!liveStarted && ConfigAdminClientTransport.available()) {
            liveStarted=true;
            com.atom.chat.api.LiveChannel.start((key,data)->{
                if(joined && ConfigAdminClientTransport.available()) {
                    var request=new AdminProtocol.Request("live",0,null,null,null,data,key);
                    AdminProtocol.chunks(AdminProtocol.JSON.toJson(request)).forEach(ConfigAdminClientTransport::sendChunk);
                }
            });
        }
        if(liveStarted) com.atom.chat.api.LiveChannel.clientTick();
        if (!requestedHistory && ConfigAdminClientTransport.available()) {
            historyKey = com.atom.chat.history.ChatHistory.currentKey();
            if (com.atom.chat.history.HistoryStore.isWorldSpecific(historyKey)) {
                long cutoff = com.atom.chat.history.ReplayCutoff.read(historyKey);
                var request = new AdminProtocol.Request("history",0,null,null,null,Long.toString(cutoff));
                requestedHistory = true;
                historyRequest = request.requestId();
                send(request);
            }
        }
        long now=System.currentTimeMillis();receiver.expire(now);
        if (conflict != null && ConfigScreenClient.page() != conflict.owner()) conflict = null;
        updateReception(AtomChatConfig.get().serverPacksEnabled, ConfigAdminClientTransport.available(), ConfigAdminClient::send);
        if (avatarRequest != null && now > avatarRequest.deadline()) {
            var request = avatarRequest;
            avatarRequest = null;
            if (ConfigScreenClient.page() == request.owner()) request.owner().publicAvatarResult(null, "failed");
        }
        if(now<pollUntil&&now-lastPoll>1000){lastPoll=now;request("status");}
        for(int i=0;i<8&&!outgoing.isEmpty();i++){
            if(!ConfigAdminClientTransport.available()){outgoing.clear();break;}
            ConfigAdminClientTransport.sendChunk(outgoing.remove());
        }
    }
    private static void send(AdminProtocol.Request request){
        outgoing.addAll(AdminProtocol.chunks(AdminProtocol.JSON.toJson(request)));
    }
    public static void request(String action){
        var request=new AdminProtocol.Request(action,0,null,null,null,null);
        if(action.equals("open"))pendingOpen=request.requestId();
        if(action.equals("status"))pendingStatus=request.requestId();
        if(action.equals("retry")){sync=null;pollUntil=System.currentTimeMillis()+120_000;lastPoll=0;}
        send(request);
    }
    public static void save(int version,ServerConfigValues values,List<AdminAsset> assets,String fingerprint){
        var request=new AdminProtocol.Request("save",version,fingerprint,values,assets,null);
        conflict=null;pendingSave=request.requestId();saveOwner=ConfigScreenClient.page();send(request);
    }
    public static void savePublicAvatar(ServerConfigPage owner, String revision, byte[] png) {
        if (ConfigScreenClient.page() != owner || !ConfigAdminClientTransport.available()) {
            owner.publicAvatarResult(null, "failed");
            return;
        }
        String action = png == null ? "public_avatar_reset" : "public_avatar_set";
        String data = png == null ? null : Base64.getEncoder().encodeToString(png);
        var request = new AdminProtocol.Request(action, 0, revision, null, null, data);
        conflict = null;
        avatarRequest = new AvatarRequest(request.requestId(), owner, System.currentTimeMillis() + 45_000, png);
        send(request);
    }

    private static void publicAvatarReply(AdminProtocol.Reply reply) {
        if (avatarRequest == null || !Objects.equals(reply.requestId(), avatarRequest.id())) return;
        var request = avatarRequest;
        avatarRequest = null;
        if (ConfigScreenClient.page() != request.owner()) return;
        request.owner().publicAvatarResult(reply.ok() ? reply.error() : null, reply.ok() ? "" : reply.error());
        if (!reply.ok() && "conflict".equals(reply.error())) latest(request.owner(), request);
    }

    /** Use the existing permission-checked open action, including when talking to an older server. */
    private static void latest(ServerConfigPage page, AvatarRequest avatar) {
        var request = new AdminProtocol.Request("open", 0, null, null, null, null);
        conflict = new Conflict(request.requestId(), page, avatar);
        send(request);
    }

    private static void latestReply(AdminProtocol.Reply reply) {
        var pending = conflict;
        conflict = null;
        if (pending.owner() != ConfigScreenClient.page()) return;
        if (!reply.ok() || reply.snapshot() == null) {
            ConfigScreenClient.managementError(reply.ok() ? "failed" : reply.error());
        } else if (pending.avatar() != null) {
            pending.owner().avatarConflict(reply.snapshot().publicAvatarRevision(), pending.avatar().png());
        } else {
            pending.owner().conflict(reply.snapshot());
        }
    }

    public static void packAck(String hash,boolean ok){if(joined&&ConfigAdminClientTransport.available()&&AtomChatConfig.get().serverPacksEnabled)send(new AdminProtocol.Request(ok?"pack_ack":"pack_failed",0,hash,null,null,null));}
    public static void file(AdminAsset asset,Consumer<byte[]> callback){
        if(asset.data()!=null){callback.accept(asset.bytes());return;}
        var request=new AdminProtocol.Request("file",0,null,null,null,asset.name());
        files.put(request.requestId(),new FileRequest(asset,callback,ConfigScreenClient.page()));send(request);
    }
    public static void receive(AdminProtocol.Chunk chunk,Object origin){
        if(origin==null||origin!=ConfigAdminClientTransport.connection())return;
        try{
            String text=receiver.offer(chunk,System.currentTimeMillis());if(text==null)return;
            var reply=AdminProtocol.JSON.fromJson(text,AdminProtocol.Reply.class);if(reply==null)return;
            if ("live".equals(reply.action())) {
                if(joined && liveStarted) com.atom.chat.api.LiveChannel.deliver(reply.requestId(),reply.error());
                return;
            }
            if ("history".equals(reply.action())) {
                if (!joined || historyRequest == null || !historyRequest.equals(reply.requestId())) return;
                cancelHistory();
                if (reply.ok() && reply.history() != null && reply.history().size() <= 500
                        && historyKey.equals(com.atom.chat.history.ChatHistory.currentKey()))
                    com.atom.chat.history.ChatHistory.replay(reply.history());
                return;
            }
            if (publicAvatar.receive(reply, AtomChatConfig.get().serverPacksEnabled)) return;
            if (conflict != null && conflict.id().equals(reply.requestId())
                    && ("snapshot".equals(reply.action()) || "open_error".equals(reply.action()))) {
                latestReply(reply);
                return;
            }
            if(!reply.ok()){failure(reply);return;}
            switch(reply.action()){
                case "snapshot"->{
                    if(pendingOpen != null && pendingOpen.equals(reply.requestId())){pendingOpen=null;ConfigScreenClient.onAdministration(reply.snapshot());}
                }
                case "saved"->{
                    var page=ConfigScreenClient.page();
                    if(Objects.equals(reply.requestId(),pendingSave)&&page!=null&&page==saveOwner&&page.draft().saving()){
                        page.result(true,"");
                        if(page.acceptSnapshot(reply.snapshot().version(),reply.snapshot().values())) {
                            page.resources(reply.snapshot().fingerprint(),reply.snapshot().assets());
                            page.publicAvatarSnapshot(reply.snapshot().publicAvatarRevision());
                        }
                        pendingSave=null;saveOwner=null;
                        detail="syncing";sync=null;pollUntil=System.currentTimeMillis()+120_000;lastPoll=0;
                    }
                }
                case "public_avatar_saved" -> publicAvatarReply(reply);
                case "file"->{
                    var waiting=files.remove(reply.requestId());var asset=reply.asset();
                    if(waiting!=null&&asset!=null&&waiting.expected().hash().equals(asset.hash())&&waiting.expected().size()==asset.size()){
                        try{byte[] bytes=asset.bytes();
                            if(bytes.length==asset.size()&&com.atom.chat.pack.ServerPack.sha256Hex(bytes).equals(asset.hash()))waiting.receive().accept(bytes);
                            else if(waiting.owner()!=null)waiting.owner().assetFailure(waiting.expected().hash(),"bad_image");
                        }catch(RuntimeException invalid){if(waiting.owner()!=null)waiting.owner().assetFailure(waiting.expected().hash(),"bad_image");}
                    }else if(waiting!=null&&waiting.owner()!=null)waiting.owner().assetFailure(waiting.expected().hash(),"conflict");
                }
                case "templates"->{
                    if (!templatesSubscribed || !AtomChatConfig.get().serverPacksEnabled) break;
                    int revision=Integer.parseInt(reply.error());
                    boolean ok=ServerTemplateStore.install(reply.templates());detail=ok?"synced":"bad_template";
                    send(new AdminProtocol.Request(ok?"templates_ack":"templates_failed",revision,null,null,null,null));
                }
                case "sync"->{
                    if(Objects.equals(reply.requestId(),pendingStatus)){
                        sync=AdminProtocol.JSON.fromJson(reply.error(),ConfigAdminServer.SyncStatus.class);
                        if(sync.waiting()==0)pollUntil=0;
                    }
                }
                default->{}
            }
        }catch(RuntimeException invalid){detail="failed";}
    }
    private static void failure(AdminProtocol.Reply reply){
        detail=reply.error()==null?"failed":reply.error();
        if (reply.action().equals("public_avatar_set_error") || reply.action().equals("public_avatar_reset_error")) {
            publicAvatarReply(reply);
        } else if(reply.action().equals("save_error")&&Objects.equals(reply.requestId(),pendingSave)){
            var page=ConfigScreenClient.page();
            if(page!=null&&page==saveOwner&&page.draft().saving()) {
                page.result(false,detail);
                if ("conflict".equals(detail)) latest(page, null);
            }
            pendingSave=null;saveOwner=null;
        }else if(reply.action().equals("file_error")){
            var file=files.remove(reply.requestId());if(file!=null&&file.owner()!=null)file.owner().assetFailure(file.expected().hash(),detail);
        }else if(reply.action().equals("open_error")&&Objects.equals(reply.requestId(),pendingOpen)){
            pendingOpen=null;ConfigScreenClient.managementError(detail);
        }
    }
}
