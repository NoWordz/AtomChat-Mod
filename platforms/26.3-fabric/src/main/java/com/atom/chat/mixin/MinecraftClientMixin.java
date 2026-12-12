package com.atom.chat.mixin;

import net.minecraft.client.Minecraft;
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
}
