package com.atom.chat.util;

import com.atom.chat.AtomChat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;

import java.nio.file.Path;
import java.util.function.Predicate;

/** Mapping-specific client access. Called from upload, download and settings workers. */
public final class FilePicker {
    private FilePicker() {}

    private static DesktopPicker.Window window() {
        return new DesktopPicker.Window(task -> MinecraftClient.getInstance().execute(task),
                () -> MinecraftClient.getInstance().getWindow().getHandle());
    }

    public static Path pickImage(Runnable beforeShow, Runnable afterShow) {
        return pickImage(beforeShow, afterShow, null);
    }

    public static Path pickImage(Runnable beforeShow, Runnable afterShow, Predicate<String> nameFilter) {
        var request = new DesktopPicker.Request(DesktopPicker.directory(), tr("atomchat.picker.title"), null,
                tr(nameFilter == null ? "atomchat.picker.filter.image" : "atomchat.picker.filter.emote"),
                nameFilter == null ? ImageFiles::isImageName : nameFilter);
        return DesktopPicker.choose(window(), request, tr("atomchat.picker.invalid"),
                beforeShow, afterShow, FilePicker::reportHeadless);
    }

    public static Path pickSavePath(String suggestedName) {
        return pickSavePath(suggestedName, null, null);
    }

    public static Path pickSavePath(String suggestedName, Runnable beforeShow, Runnable afterShow) {
        var request = new DesktopPicker.Request(DesktopPicker.directory(), tr("atomchat.picker.save.title"),
                ImageFileNames.sanitize(suggestedName), null, null);
        return DesktopPicker.choose(window(), request, null, beforeShow, afterShow, FilePicker::reportHeadless);
    }

    private static String tr(String key) {
        return Text.translatable(key).getString();
    }

    /**
     * AWT is unusable in this process - either a mod reached it before we did
     * (its headless answer is cached for the life of the JVM; see
     * {@link AwtDisplay}) or the machine has no display. Nothing can be shown,
     * so say why instead of leaving the player staring at a button that does
     * nothing.
     */
    private static void reportHeadless() {
        Throwable failure = AwtDisplay.failure();
        if (failure != null) {
            AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("compat", "Image picker unavailable: AWT could not be initialised ({}). "
                    + "Headless state: {}"), AwtDisplay.outcome(), failure.toString(), failure);
        } else {
            AtomChat.LOGGER.error(com.atom.chat.diagnostics.AtomChatLog.message("compat", "Image picker unavailable: AWT is headless ({}). "
                    + "Another mod most likely reached AWT first."), AwtDisplay.outcome());
        }
        try {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) {
                return;
            }
            client.execute(() -> {
                try {
                    if (client.inGameHud != null) {
                        client.inGameHud.getChatHud().addMessage(Text.translatable("atomchat.picker.headless"));
                    }
                } catch (Throwable t) {
                    AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("compat", "Could not tell the player the picker is unavailable"), t);
                }
            });
        } catch (Throwable t) {
            AtomChat.LOGGER.warn(com.atom.chat.diagnostics.AtomChatLog.message("compat", "Could not reach the client to report the headless picker"), t);
        }
    }
}
