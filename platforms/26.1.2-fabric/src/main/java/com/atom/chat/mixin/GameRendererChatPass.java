package com.atom.chat.mixin;

import com.atom.chat.render.FrameTail;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererChatPass {
    @Inject(method = "extractGui", at = @At("HEAD"))
    private void atomchat$beginChatPaint(CallbackInfo cb) {
        FrameTail.begin();
    }

    @Inject(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V",
            shift = At.Shift.AFTER))
    private void atomchat$paintBeforePresentation(CallbackInfo cb) {
        FrameTail.finish();
    }
}
