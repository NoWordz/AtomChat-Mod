# Java API and add-ons

These examples target the AtomChat 1.2.3 development build. Compile against the AtomChat JAR for your platform and its matching Skija API. Keep UI code out of the dedicated server entry point. Earlier builds with the same version number may lack Shortcut.

## Add a button to the left of Send

Once graphics are ready, call QuickReply.install(icon) once with your Skija icon. Clicking inserts OK at the cursor. The player can edit the draft before sending.

~~~java
import com.atom.chat.api.ui.ComposerUi;
import com.atom.chat.api.ui.UiContributions.Position;
import io.github.humbleui.skija.Path;

final class QuickReply {
    static void install(Path icon) {
        ComposerUi.buttons().add("example:reply",
            new ComposerUi.Button(icon, ctx -> ctx.insertText("OK"),
                ComposerUi.ButtonShape.SQUARE).besideSend(() -> false),
            Position.before(ComposerUi.SEND_BUTTON));
    }
}
~~~

Use namespaced IDs. Position.before sets the ordering anchor. besideSend places the button on the trailing side and takes a supplier that returns true for the active tint. Use the default AtomChat feedback or supply a Painter with Feedback.CUSTOM for your own visuals. AtomChat still handles layout and clicks. Use move, replace or remove to edit existing entries.

## Settings and shortcuts

1. At client initialization, call NavigationUi.registerPage with a page ID and a NavigationUi.Page containing a title translation key and a view factory.
2. Once icons are ready, add a HomeEntry to SettingsUi.home() with the same page ID. Voice uses Position.after("atomchat:settings/chat") to follow Chat.
3. Pass a Shortcut (shortcut ID, page ID, GLFW key code) to NavigationUi.registerShortcut. It fires on a new press during focused gameplay with no screen open. Voice uses V (86). Typing in chat or holding the key will not repeatedly open the page.

## Temporary editors and live messages

Use Context.start(ChatEditor) to take over the input area temporarily. Read destination() to identify the conversation, release capture resources on cancellation and transmit only on Send. Register the same channel ID with LiveChannel.client and LiveChannel.server. Validate sender identity, size, destination and team membership on the server. Use LiveChannel.restrict for mute integration. Render interactive bubbles with LiveBody and clear playback and caches on disconnect. Live messages bypass public chat history.

[UI example](https://github.com/NoWordz/AtomChat-Mod/tree/main/examples/ui-extension) · [AtomChat: Voice](https://github.com/NoWordz/AtomChat-Voice-Mod/tree/main/shared/src/main/java/com/niuqu/atomchatvoice)
