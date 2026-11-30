package com.atom.chat.net;

import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

final class MinecraftComponentJson {
    private MinecraftComponentJson() {
    }

    static String encode(Component component, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.encodeStart(
                registries.createSerializationContext(JsonOps.INSTANCE), component).getOrThrow().toString();
    }
}
