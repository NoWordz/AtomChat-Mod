package com.atom.chat.mixin;

import com.atom.chat.render.HotbarBlurClip;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Hud.class)
abstract class HotbarBlurClipMixin {
    @WrapMethod(method = "extractItemHotbar")
    private void atomchat$recordHotbar(GuiGraphicsExtractor gui, DeltaTracker delta, Operation<Void> draw) {
        HotbarBlurClip.capture(() -> draw.call(gui, delta));
    }
}
