package com.atom.chat.example.session;

import net.fabricmc.api.ClientModInitializer;

public final class FabricEntry implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        SessionExample.register();
    }
}
