package com.atom.chat.mixin;

import com.atom.chat.render.HotbarBlurClip;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.render.state.GuiElementRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(GuiGraphics.class)
abstract class HotbarBlurSpriteMixin {
    @ModifyArg(method = "submitBlit", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/state/GuiRenderState;submitGuiElement(Lnet/minecraft/client/gui/render/state/GuiElementRenderState;)V"))
    private GuiElementRenderState atomchat$recordSprite(GuiElementRenderState sprite) {
        HotbarBlurClip.record(sprite);
        return sprite;
    }
}
