package com.atom.chat.render;

import com.atom.chat.chat.ChatMessage;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.notification.ChatHudPlacement;
import com.atom.chat.text.RichText;
import com.atom.chat.ui.ChatShortcutHint;
import com.atom.chat.ui.HudTransform;
import io.github.humbleui.skija.Canvas;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Private sample rows exercise the gameplay painter without touching its live message store. */
public final class ChatHudPreview {
    private static final UUID SAMPLE_ID = UUID.fromString("ec134a79-a927-486d-9bdb-4005a28a304a");
    private final ChatHudRenderer renderer = new ChatHudRenderer((url, visible) -> null);
    private final List<ChatMessage> messages;

    public ChatHudPreview(Function<String, String> translate) {
        String sent = translate.apply("atomchat.notify.editor.chat.sample_sent");
        String received = translate.apply("atomchat.notify.editor.chat.sample_received");
        messages = List.of(new ChatMessage(RichText.literal(sent).toText(), true, false),
                new ChatMessage(RichText.literal(received).toText(), false, false,
                        null, null, SAMPLE_ID, "Alex", "Alex", received));
    }

    public void draw(Canvas canvas, ChatHudPlacement.Metrics metrics, ChatHudPlacement placement,
                     float guiToCanvas, String key, boolean customPosition) {
        float unit = metrics.guiPerUnit();
        if (unit <= 0F || placement.messageBottom() <= placement.bounds().y()) return;
        var config = AtomChatConfig.get();
        var viewport = new ChatHudRenderer.Viewport(0F, 0F, metrics.width() / unit, metrics.height() / unit,
                metrics.guiScale() * unit, unit).withPlacement(placement)
                .fit(Math.max(1, config.effectiveChatHudMaxMessages()));
        int save = canvas.save();
        try {
            canvas.scale(viewport.guiPerUnit() * guiToCanvas, viewport.guiPerUnit() * guiToCanvas);
            renderer.paint(canvas, messages, viewport, SAMPLE_ID, "Alex", "Alex", config,
                    messages.size(), 255, 1F, false, 0L);
        } finally {
            canvas.restoreToCount(save);
        }
        ChatShortcutHint.renderOnHud(canvas, metrics.height(), guiToCanvas, metrics.guiScale(),
                HudTransform.IDENTITY, key, 1F, customPosition ? placement : null);
    }

    public void clear() {
        renderer.clear();
    }
}
