package com.atom.chat.mixin;

import com.atom.chat.render.HotbarBlurClip;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Gui.class)
abstract class HotbarBlurClipMixin {
    @WrapMethod(method = "extractItemHotbar")
    private void atomchat$recordHotbar(GuiGraphicsExtractor gui, DeltaTracker delta, Operation<Void> draw) {
        HotbarBlurClip.capture(() -> draw.call(gui, delta));
    }
}
