package com.atom.chat.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screen.AtomChatScreen;
import net.minecraft.client.gui.screen.AtomChatScreen.AtomChatOpenMode;
import com.atom.chat.render.SkiaSupport;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void atomchat$restoreDialogFocus(CallbackInfo ci) {
        com.atom.chat.image.PickerFocus.checkGameFocus();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void atomchat$finishDiagnostics(CallbackInfo ci) {
        com.atom.chat.render.FrameTail.close();
        com.atom.chat.config.ClientHotReload.stop();
        com.atom.chat.diagnostics.AtomChatLog.finishDiagnostics();
    }

    @Inject(method = "openChatScreen", at = @At("HEAD"), cancellable = true)
    private void atomchat$openChatScreen(net.minecraft.client.gui.components.ChatComponent.ChatMethod method, CallbackInfo ci) {
        // 原生库不在就不接管这一下：cancel 掉等于连原版聊天都不给开。
        // 面板在这个平台上开不了 —— Skija 的失败落在原生层，开出来是必崩而不是难看 ——
        // 而"失败得干净"的意思正是原版照常。
        if (!com.atom.chat.config.AtomChatConfig.get().enabled || !SkiaSupport.available()) {
            return;
        }
        Minecraft client = (Minecraft) (Object) this;
        if (client.player == null) return;
        client.setScreen(new AtomChatScreen(method.prefix(), AtomChatOpenMode.DIRECT_WORLD));
        ci.cancel();
    }
}
