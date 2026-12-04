package com.atom.chat.net;

/** Client-only transport; common registration must remain loadable on a dedicated server. */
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
                if (client.level == null || client.player == null || client.screen != null
                        || !com.atom.chat.config.AtomChatConfig.get().enabled || !com.atom.chat.render.SkiaSupport.available()) return false;
                client.setScreen(new com.atom.chat.ui.AccountFormScreen(session));
                return true;
            }
        });
    }

    public static Object connection(){var c=net.minecraft.client.Minecraft.getInstance().getConnection();return c==null?null:c.getConnection();}
    public static boolean available() {
        var c = net.minecraft.client.Minecraft.getInstance().getConnection();
        return c != null && c.getConnection().isEncrypted() && (AccountFormPayloads.channel!=null&&c!=null&&PlayClient.canSend(AccountFormPayloads.channel));
    }
    public static void sendPacket(byte[] c){PlayClient.send(AccountFormPayloads.channel, new AccountFormPayloads.Request(c));}
}
