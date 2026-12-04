package com.atom.chat.net;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.fabricmc.api.Environment;
import net.fabricmc.api.EnvType;

/** Client-only transport; common registration must remain loadable on a dedicated server. */
@Environment(EnvType.CLIENT)
public final class AccountFormClientTransport {
    private AccountFormClientTransport() {}

    public static void initClient() {
        AccountFormClient.INSTANCE.install(new AccountFormClient.Port() {
            public Object connection() { return AccountFormClientTransport.connection(); }
            public String serverName() {
                var server = net.minecraft.client.Minecraft.getInstance().getCurrentServer();
                return server == null ? null : server.ip;
            }
            public boolean available() { return AccountFormClientTransport.available(); }
            public void send(byte[] packet) { sendPacket(packet); }
            public boolean present(AccountFormClient.Session session) {
                var client = net.minecraft.client.Minecraft.getInstance();
                if (client.level == null || client.player == null || client.gui.screen() != null
                        || !com.atom.chat.config.AtomChatConfig.get().enabled || !com.atom.chat.render.SkiaSupport.available()) return false;
                client.gui.setScreen(new com.atom.chat.ui.AccountFormScreen(session));
                return true;
            }
        });
        ClientPlayNetworking.registerGlobalReceiver(AccountFormPayloads.Reply.ID,(p,c)->{var origin=c.responseSender();c.client().execute(()->AccountFormClient.INSTANCE.receive(p.data(), origin));});
    }

    public static Object connection(){return net.minecraft.client.Minecraft.getInstance().getConnection()==null?null:ClientPlayNetworking.getSender();}
    public static boolean available() {
        var c = net.minecraft.client.Minecraft.getInstance().getConnection();
        return c != null && AccountFormPayloads.encrypted(c.getConnection()) && (ClientPlayNetworking.canSend(AccountFormPayloads.Request.ID));
    }
    public static void sendPacket(byte[] c){ClientPlayNetworking.send(new AccountFormPayloads.Request(c));}
}
