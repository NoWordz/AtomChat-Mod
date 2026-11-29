package com.atom.chat.platform;

import net.minecraft.network.chat.ClickEvent;

/** Legacy string values used by card and chat component classification. */
public final class VanillaClickValue {
    private VanillaClickValue() {}

    public static String get(ClickEvent event) {
        return switch (event) {
            case ClickEvent.OpenUrl url -> url.uri().toString();
            case ClickEvent.OpenFile file -> file.path();
            case ClickEvent.RunCommand command -> command.command();
            case ClickEvent.SuggestCommand command -> command.command();
            case ClickEvent.CopyToClipboard copy -> copy.value();
            case ClickEvent.ChangePage page -> Integer.toString(page.page());
            default -> null;
        };
    }
}
