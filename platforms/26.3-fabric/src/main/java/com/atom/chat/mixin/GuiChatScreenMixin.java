package com.atom.chat.mixin;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.render.SkiaSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.components.ChatComponent.ChatMethod;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.gui.screen.AtomChatScreen.AtomChatOpenMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
abstract class GuiChatScreenMixin {
    @Inject(method = "openChatScreen", at = @At("HEAD"), cancellable = true)
    private void atomchat$openChatScreen(ChatMethod method, CallbackInfo callback) {
        if (!AtomChatConfig.get().enabled || !SkiaSupport.available()) return;
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) return;
        client.gui.setScreen(new AtomChatScreen(method.prefix(), AtomChatOpenMode.DIRECT_WORLD));
        callback.cancel();
    }
}
