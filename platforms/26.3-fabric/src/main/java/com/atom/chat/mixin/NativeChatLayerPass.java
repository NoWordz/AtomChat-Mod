package com.atom.chat.mixin;

import com.atom.chat.render.FrameTail;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.render.GuiRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GuiRenderer.class)
abstract class NativeChatLayerPass {
    @Shadow @Final private List<?> draws;

    @WrapOperation(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;II)V"))
    private void atomchat$submitBetweenNativeRanges(GuiRenderer renderer, Supplier<String> label,
                    RenderTarget target, GpuBufferSlice transforms, int from, int to, Operation<Void> original) {
        if (!FrameTail.hasLayers()) {
            original.call(renderer, label, target, transforms, from, to);
            return;
        }
        int next = from;
        for (int index = from; index < to; index++) {
            var view = ((GuiDrawAccess) draws.get(index)).atomchat$textures().texure0();
            if (!FrameTail.waitsFor(view)) continue;
            if (next < index) original.call(renderer, label, target, transforms, next, index);
            next = FrameTail.paintLayer(view) ? index : index + 1;
        }
        if (next < to) original.call(renderer, label, target, transforms, next, to);
    }
}
