package com.atom.chat.platform;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

public final class ComponentJson {
    private ComponentJson() {}

    public static String toJson(Component text, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.encodeStart(
                registries.createSerializationContext(JsonOps.INSTANCE), text).getOrThrow().toString();
    }

    public static Component fromJson(String json, HolderLookup.Provider registries) {
        return ComponentSerialization.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE),
                JsonParser.parseString(json)).result().orElse(null);
    }
}
