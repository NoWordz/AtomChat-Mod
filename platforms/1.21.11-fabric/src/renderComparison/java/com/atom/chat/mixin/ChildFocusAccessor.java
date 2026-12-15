package com.atom.chat.mixin;

import net.minecraft.client.gui.components.events.AbstractContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Restores the selected native child when a chat screen only accepts its EditBox. */
@Mixin(AbstractContainerEventHandler.class)
public interface ChildFocusAccessor {
    @Accessor("focused")
    void atomchat$setFocusedChild(GuiEventListener child);
}
