package com.atom.chat.net;
import com.atom.chat.config.AdminProtocol;

/** Client-only transport; common registration must remain loadable on a dedicated server. */
public final class ConfigAdminClientTransport {
    private ConfigAdminClientTransport() {}
    public static Object connection(){var c=net.minecraft.client.Minecraft.getInstance().getConnection();return c==null?null:c.getConnection();}
    public static boolean available(){var c=net.minecraft.client.Minecraft.getInstance().getConnection();return ConfigAdminPayloads.channel!=null&&c!=null&&PlayClient.canSend(ConfigAdminPayloads.channel);}
    public static void sendChunk(AdminProtocol.Chunk c){PlayClient.send(ConfigAdminPayloads.channel, new ConfigAdminPayloads.Request(c));}
}
