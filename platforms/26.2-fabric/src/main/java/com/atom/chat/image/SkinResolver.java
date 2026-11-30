package com.atom.chat.image;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import com.atom.chat.chat.ConfirmedSkinProfiles.Profile;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;

/**
 * Player-head skin resolution with merged UUID + name caches.
 * Ported from e33chat's SkinResolver (Fabric 1.21.1 Yarn).
 */
public final class SkinResolver {
    private SkinResolver() {
    }

    private static final int SKIN_CACHE_CAP = 256;
    private static final UUID NIL_UUID = new UUID(0, 0);

    private static final Map<UUID, Identifier> skinCache = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<UUID, Identifier> eldest) {
            return size() > SKIN_CACHE_CAP;
        }
    };

    private static final Map<String, Identifier> skinNameCache = new LinkedHashMap<>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Identifier> eldest) {
            return size() > SKIN_CACHE_CAP;
        }
    };

    public static void clear() { skinCache.clear(); skinNameCache.clear(); }

    private static String skinNameKey(String name) {
        return SkinNameCacheKey.of(name);
    }

    private static void rememberSkin(UUID uuid, String name, Identifier tex) {
        if (tex == null) {
            return;
        }
        if (uuid != null && !uuid.equals(NIL_UUID)) {
            skinCache.put(uuid, tex);
        }
        String key = skinNameKey(name);
        if (key != null) {
            skinNameCache.put(key, tex);
        }
    }

    public static Identifier getSkin(UUID uuid, String name) {
        Minecraft client = Minecraft.getInstance();
        // Online players: read PlayerListEntry fresh every frame. The entry kicks off
        // an async skin download on first access; caching that first (default) result
        // would freeze the head on Steve/Alex forever.
        // No client at all: there is nobody to ask, so fall through to the caches
        // and the default skin instead of dereferencing it. Every other client
        // access in the avatar layer already tolerates this.
        if (client != null && client.getConnection() != null && uuid != null && !uuid.equals(NIL_UUID)) {
            PlayerInfo info = client.getConnection().getPlayerInfo(uuid);
            if (info != null) {
                GameProfile observed = info.getProfile();
                for (var property : observed.properties().get("textures"))
                    com.atom.chat.chat.ConfirmedSkinProfiles.remember(observed.id(), observed.name(),
                            property.value(), property.signature());
                Identifier tex = info.getSkin().body().texturePath();
                rememberSkin(uuid, name, tex);
                return tex;
            }
        }
        if (uuid != null && !uuid.equals(NIL_UUID)) {
            Identifier cached = skinCache.get(uuid);
            if (cached != null) {
                return cached;
            }
        }
        String nameKey = skinNameKey(name);
        if ((uuid == null || uuid.equals(NIL_UUID)) && nameKey != null) {
            Identifier cachedByName = skinNameCache.get(nameKey);
            if (cachedByName != null) {
                return cachedByName;
            }
        }
        Identifier resolved = resolveSkin(uuid, name);
        return resolved;
    }

    private static Identifier resolveSkin(UUID uuid, String name) {
        Minecraft client = Minecraft.getInstance();
        if (client != null && uuid != null && !uuid.equals(NIL_UUID) && name != null && !name.isEmpty()) {
            try {
                GameProfile profile = new GameProfile(
                        uuid != null && !uuid.equals(NIL_UUID) ? uuid : NIL_UUID, name);
                var saved = com.atom.chat.chat.ConfirmedSkinProfiles.find(uuid);
                if (saved != null) profile = new GameProfile(uuid, name, new com.mojang.authlib.properties.PropertyMap(
                        com.google.common.collect.ImmutableMultimap.of("textures",
                                new com.mojang.authlib.properties.Property("textures", saved.value(), saved.signature()))));
                return client.getSkinManager().get(profile).getNow(java.util.Optional.empty())
                        .orElseGet(() -> DefaultPlayerSkin.get(uuid)).body().texturePath();
            } catch (Exception ignored) {
            }
        }
        return DefaultPlayerSkin.getDefaultTexture();
    }
}
