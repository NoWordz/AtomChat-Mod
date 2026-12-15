package com.atom.chat.mixin;

import net.minecraft.client.gui.AbstractParentElement;
import net.minecraft.client.gui.Element;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Restores the selected native child when a chat screen only accepts its EditBox. */
@Mixin(AbstractParentElement.class)
public interface ChildFocusAccessor {
    @Accessor("focused")
    void atomchat$setFocusedChild(Element child);
}
