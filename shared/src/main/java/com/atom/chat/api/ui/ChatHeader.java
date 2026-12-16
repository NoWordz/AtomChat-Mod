package com.atom.chat.api.ui;

import java.util.Objects;

/** Conversation header; actions execute on release inside the same slot. */
public final class ChatHeader {
    private ChatHeader() {}
    public static final String BACK = "atomchat:back", FILTER = "atomchat:filter";
    public record Button(ComposerUi.Painter painter, Runnable action, ComposerUi.Feedback feedback,
                         io.github.humbleui.skija.Path icon) {
        public Button(ComposerUi.Painter painter, Runnable action) {
            this(painter, action, ComposerUi.Feedback.ATOMCHAT, null);
        }
        public Button(ComposerUi.Painter painter, Runnable action, ComposerUi.Feedback feedback) {
            this(painter, action, feedback, null);
        }
        public static Button icon(io.github.humbleui.skija.Path icon, Runnable action) {
            return new Button(null, action, ComposerUi.Feedback.ATOMCHAT, icon);
        }
        public Button {
            Objects.requireNonNull(action);
            Objects.requireNonNull(feedback);
            if (painter == null) Objects.requireNonNull(icon);
            if (feedback == ComposerUi.Feedback.CUSTOM) Objects.requireNonNull(painter);
        }
    }
    private static final UiContributions<Button> BUTTONS = new UiContributions<>();
    public static UiContributions<Button> buttons() { return BUTTONS; }
}
