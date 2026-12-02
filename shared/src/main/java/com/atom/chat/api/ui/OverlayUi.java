package com.atom.chat.api.ui;

import com.atom.chat.onboarding.TutorialSandbox;
import com.atom.chat.ui.UiLayout;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.types.Rect;

import java.util.EnumMap;
import java.util.List;
import java.util.Objects;

/** Ordered, clipped layers for AtomChat's active HUD passes. */
public final class OverlayUi {
    public enum Surface { CHAT, NOTIFICATIONS }
    public sealed interface Layer permits HostLayer, Drawing {}
    public enum HostLayer implements Layer { KEEP }

    @FunctionalInterface
    public non-sealed interface Drawing extends Layer {
        void draw(Canvas canvas, UiLayout.Rect bounds);
    }

    private static final EnumMap<Surface, UiContributions<Layer>> SLOTS = new EnumMap<>(Surface.class);
    private static final EnumMap<Surface, List<UiContributions.Entry<Layer>>> DEFAULTS = new EnumMap<>(Surface.class);
    private static final System.Logger LOGGER = System.getLogger(OverlayUi.class.getName());
    static {
        for (Surface surface : Surface.values()) {
            SLOTS.put(surface, new UiContributions<>());
            DEFAULTS.put(surface, List.of(new UiContributions.Entry<>(builtIn(surface), HostLayer.KEEP)));
        }
    }

    private OverlayUi() {}

    public static UiContributions<Layer> layers(Surface surface) {
        return SLOTS.get(Objects.requireNonNull(surface));
    }

    public static String builtIn(Surface surface) {
        return switch (surface) {
            case CHAT -> "atomchat:overlay/chat";
            case NOTIFICATIONS -> "atomchat:overlay/notifications";
        };
    }

    public static boolean extended(Surface surface) {
        return !TutorialSandbox.active() && layers(surface).hasEdits();
    }

    public static boolean hostVisible(Surface surface) {
        if (!extended(surface)) return true;
        return layers(surface).resolve(DEFAULTS.get(surface)).stream().anyMatch(entry ->
                entry.id().equals(builtIn(surface)) && entry.value() == HostLayer.KEEP);
    }

    public static void paint(Surface surface, Canvas canvas, UiLayout.Rect bounds, Runnable paintHost) {
        for (var entry : layers(surface).resolve(DEFAULTS.get(surface))) {
            if (entry.value() instanceof Drawing layer) {
                int save = canvas.save();
                try {
                    canvas.clipRect(Rect.makeXYWH(bounds.x(), bounds.y(), bounds.w(), bounds.h()));
                    layer.draw(canvas, bounds);
                } catch (RuntimeException | LinkageError failure) {
                    LOGGER.log(System.Logger.Level.WARNING, "Could not draw HUD layer " + entry.id(), failure);
                } finally {
                    canvas.restoreToCount(save);
                }
            } else if (entry.id().equals(builtIn(surface))) {
                paintHost.run();
            }
        }
    }
}
