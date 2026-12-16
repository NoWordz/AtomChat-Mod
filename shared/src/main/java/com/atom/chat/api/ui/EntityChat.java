package com.atom.chat.api.ui;

import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Image;
import java.util.*;

/** Client API. Resolvers must have evidence about the author, never just a matching display name. */
public final class EntityChat {
    private EntityChat() {}
    public record Speaker(UUID uuid, String type, String label) {
        public Speaker {
            Objects.requireNonNull(uuid);
            if (type == null || type.isBlank() || label == null || label.isBlank()) throw new IllegalArgumentException();
        }
    }
    public record Line(Speaker speaker, String body) {
        public Line { Objects.requireNonNull(speaker); Objects.requireNonNull(body); }
    }
    public interface Resolver { Line resolve(Object nativeComponent, String plain); }
    public interface Avatar {
        /** Borrowed until this frame ends. Return null to defer to another provider. */
        Image face(Speaker speaker);
        default boolean draw(Speaker speaker, Canvas canvas, float x, float y, float size) { return false; }
    }
    private static final UiContributions<Resolver> RESOLVERS = new UiContributions<>();
    private static final UiContributions<Avatar> AVATARS = new UiContributions<>();
    public static UiContributions<Resolver> resolvers() { return RESOLVERS; }
    public static UiContributions<Avatar> avatars() { return AVATARS; }
    public static Line resolve(Object component, String plain) {
        for (var entry : RESOLVERS.resolve(List.of())) {
            try {
                var line = entry.value().resolve(component, plain);
                if (line != null) return line;
            } catch (RuntimeException failure) { report(entry.id(), failure); }
        }
        return null;
    }
    public static void report(String id, RuntimeException failure) {
        System.getLogger(EntityChat.class.getName()).log(System.Logger.Level.WARNING, id, failure);
    }
}
