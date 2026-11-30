package net.minecraft.client.gui.screen.atomchat;

import net.minecraft.client.gui.components.CommandSuggestions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Lives inside MC's own screen package so the package-private SuggestionWindow
 * type can be referenced by the accessor.
 */
@Mixin(CommandSuggestions.class)
public interface ChatInputSuggestorAccessor {
    @Accessor("suggestions")
    CommandSuggestions.SuggestionsList atomchat$getWindow();
    @Accessor("commandUsage")
    java.util.List<net.minecraft.util.FormattedCharSequence> atomchat$getUsage();
    @org.spongepowered.asm.mixin.Mutable
    @Accessor("suggestionLineLimit")
    void atomchat$setLineLimit(int limit);
}
