package com.atom.chat.net;

import com.atom.chat.config.ServerConfigPage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/** Client bridge for the command-only server settings detail page. */
public final class ConfigScreenClient {
    private static ServerConfigPage open;
    private static Runnable pendingOpen;
    private static long requestEpoch;
    private static long pendingEpoch;
    private static net.minecraft.client.gui.screens.Screen preparationScreen;
    private ConfigScreenClient() {}
    public static void init() {
        ConfigAdminClientTransport.initClient();
        ClientPlayNetworking.registerGlobalReceiver(ConfigPayloads.Snapshot.ID, (payload, context) -> context.client().execute(() -> onSnapshot(payload)));
        ClientPlayNetworking.registerGlobalReceiver(ConfigPayloads.Status.ID, (payload, context) -> context.client().execute(() -> onStatus(payload.pack())));
        ClientPlayNetworking.registerGlobalReceiver(ConfigPayloads.Result.ID, (payload, context) -> context.client().execute(() -> onResult(payload)));
    }
    private static boolean active() {
        return Minecraft.getInstance().gui.screen() instanceof AtomChatScreen panel && panel.serverConfigPage() == open;
    }
    public static ServerConfigPage page(){return open!=null&&active()?open:null;}
    private static boolean awaitNatives(Runnable action) {
        if (com.atom.lib.NativePreparation.status().state() == com.atom.lib.NativePreparation.State.AVAILABLE) return false;
        var client = Minecraft.getInstance();
        pendingOpen = action;
        pendingEpoch = requestEpoch;
        if (preparationScreen == null || client.gui.screen() != preparationScreen) {
            var parent = client.gui.screen();
            preparationScreen = com.atom.lib.client.natives.NativePreparationScreen.whenReady(parent, () -> {
                var pending = pendingOpen;
                long epoch = pendingEpoch;
                pendingOpen = null;
                preparationScreen = null;
                // NativePreparationScreen owns this switch; open only after its parent has been restored.
                if (pending != null) client.schedule(() -> {
                    if (requestEpoch == epoch && client.gui.screen() == parent) pending.run();
                });
                return parent;
            });
            if (client.gui.screen() != preparationScreen) client.gui.setScreen(preparationScreen);
        }
        return true;
    }
    public static void onAdministration(com.atom.chat.config.AdminProtocol.Snapshot snapshot){
        requestEpoch++;
        if (awaitNatives(() -> onAdministration(snapshot))) return;
        if(open!=null&&active()&&(open.draft().dirty()||open.draft().saving()))return;
        openSnapshot(new ConfigPayloads.Snapshot(snapshot.version(),snapshot.values(),new ConfigPayloads.PackStatus(0,0,"")));
        if (open != null) {
            open.resources(snapshot.fingerprint(), snapshot.assets());
            open.publicAvatarSnapshot(snapshot.publicAvatarRevision());
        }
    }
    public static void onSnapshot(ConfigPayloads.Snapshot payload) {
        requestEpoch++;
        if(ConfigAdminClientTransport.available()){ConfigAdminClient.request("open");return;}
        if (awaitNatives(() -> onSnapshot(payload))) return;
        openSnapshot(payload);
    }
    private static void openSnapshot(ConfigPayloads.Snapshot payload){
        Minecraft client = Minecraft.getInstance();
        if (open != null && active()) {
            if (open.acceptSnapshot(payload.configVersion(), payload.values())) { onStatus(payload.pack()); return; }
            if (open.draft().dirty() || open.draft().saving()) return;
        }
        AtomChatScreen panel = client.gui.screen() instanceof AtomChatScreen current ? current : new AtomChatScreen("");
        if(open!=null)open.dispose();
        open = new ServerConfigPage(new ServerConfigPage.Host() {
            public String label(String key) { return net.minecraft.network.chat.Component.translatable(key).getString(); }
            public void save(int version, com.atom.chat.config.ServerConfigValues values) { sendSave(version, values); }
            public void saveDraft(int version,com.atom.chat.config.ServerConfigValues values,java.util.List<com.atom.chat.config.AdminAsset> assets,String fingerprint){if(ConfigAdminClientTransport.available())ConfigAdminClient.save(version,values,assets,fingerprint);else save(version,values);}
            public boolean administration(){return ConfigAdminClientTransport.available();}
            public void requestAsset(com.atom.chat.config.AdminAsset asset,java.util.function.Consumer<byte[]> receive){ConfigAdminClient.file(asset,receive);}
            public void retrySync(){ConfigAdminClient.request("retry");com.atom.chat.net.PackSyncClient.resync();}
            public void choosePublicAvatar(java.util.function.Consumer<byte[]> receive) {
                panel.pickPublicChatAvatar(open, receive);
            }
            public void savePublicAvatar(ServerConfigPage owner, String revision, byte[] png) {
                ConfigAdminClient.savePublicAvatar(owner, revision, png);
            }
            public void chooseImage(java.util.function.Consumer<java.nio.file.Path> receive){panel.pickServerConfigImage(receive);}
            public void refresh() { if (client.player != null) client.player.connection.sendCommand("atomchat gui"); }
            public void rescan() { ConfigScreenClient.rescan(); }
            public void back() { panel.closeServerConfig(); open = null; }
            public String clipboard() { return client.keyboardHandler.getClipboard(); }
            public void clipboard(String text) { client.keyboardHandler.setClipboard(text); }
        }, payload.configVersion(), payload.values());
        if (client.gui.screen() != panel) client.gui.setScreen(panel);
        panel.openServerConfig(open);
        onStatus(payload.pack());
    }
    private static void sendSave(int version, com.atom.chat.config.ServerConfigValues values) {
        ClientPlayNetworking.send(new ConfigPayloads.Save(version, values));
    }
    public static void rescan() { ClientPlayNetworking.send(new ConfigPayloads.Refresh()); }
    public static void onStatus(ConfigPayloads.PackStatus status) {
        if (open != null) open.status(net.minecraft.network.chat.Component.translatable("atomchat.config.pack_status", status.files(), status.bytes()/1024).getString());
    }
    public static void onResult(ConfigPayloads.Result result) {
        if (open != null && active()) open.result(result.ok(), result.error());
        if (result.ok()) PackSyncClient.resync();
    }
    public static void managementError(String reason){var client=Minecraft.getInstance();if(client.player!=null)client.player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("atomchat.admin.error."+reason));}
    public static void onDisconnect() { requestEpoch++; pendingOpen = null; preparationScreen = null; if(open!=null)open.dispose();open = null; }
}
