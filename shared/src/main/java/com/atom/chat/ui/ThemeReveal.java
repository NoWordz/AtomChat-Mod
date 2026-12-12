package com.atom.chat.ui;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.diagnostics.FaultTrace;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.render.SoftShadow;
import com.atom.chat.theme.AppearancePresetStore;
import com.atom.chat.theme.ThemeService;
import com.atom.chat.wallpaper.WallpaperImage;
import com.atom.chat.wallpaper.WallpaperStore;
import com.atom.lib.design.atomchat.SkiaDraw;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.ClipMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.skija.Picture;
import io.github.humbleui.skija.PictureRecorder;
import io.github.humbleui.skija.SamplingMode;
import io.github.humbleui.skija.Shader;
import io.github.humbleui.skija.Surface;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/** One per screen. The outgoing snapshot belongs to the same render context until reset. */
public final class ThemeReveal implements AutoCloseable {
    static final long DURATION_NS = 320_000_000L;
    static final long DECODE_TIMEOUT_NS = 2_000_000_000L;

    private record Selection(float x, float y, BooleanSupplier apply,
                             AppearancePresetStore.Selection preparation, java.util.concurrent.Executor client) {
        boolean ready() { return preparation == null || preparation.ready(); }
        void cancel() { if (preparation != null) preparation.cancel(); }
    }
    public record Frame(UiLayout.Rect panel, float density, float corner, float cx, float cy, float radius) {}
    private final UnaryOperator<UiLayout.Rect> toScreen;
    private Selection pending;
    private Image previous;
    private Frame from, frame;
    private float oldStroke;
    private int oldColor;
    private long waitingSince, started;
    private boolean running;
    private boolean deferred;
    private boolean capturing;

    /** The outgoing picture is replayed to a private surface, even on OpenGL. */
    public boolean capturing() { return capturing; }

    public ThemeReveal(UnaryOperator<UiLayout.Rect> toScreen) {
        this.toScreen = toScreen;
    }

    public static boolean applyBuiltIn(String id) {
        AtomChatConfig config = AtomChatConfig.get();
        var before = AppearancePresetStore.Snapshot.capture(config);
        String selected = config.selectedAppearancePresetId;
        boolean outline = config.panelOutline;
        float width = config.panelOutlineWidth;
        boolean saved = false;
        try {
            ThemeService.apply(config, id);
            saved = AtomChatConfig.saveChecked(config);
            FaultTrace.theme(config.themeName, saved);
            return saved;
        } finally {
            if (!saved) {
                before.applyTo(config);
                config.panelOutline = outline;
                config.panelOutlineWidth = width;
                config.selectedAppearancePresetId = selected;
            }
        }
    }

    /** Resolve the card at release. Only the latest choice before a paint needs a capture. */
    public void select(UiLayout.Rect card, BooleanSupplier apply) {
        AppearancePresetStore.supersede();
        select(card, apply, null, null);
    }

    public void selectPreset(UiLayout.Rect card, String id, java.util.function.Consumer<Boolean> feedback,
                             java.util.concurrent.Executor client) {
        var store = AppearancePresetStore.get();
        if (card == null || !Animations.enabled()) {
            select(null, () -> {
                boolean ok = store.apply(id, AtomChatConfig.get()).ok();
                feedback.accept(ok);
                return ok;
            });
            return;
        }
        var prepared = store.prepareSelection(id);
        select(card, () -> {
            boolean ok = prepared.commit();
            feedback.accept(ok);
            return ok;
        }, prepared, client);
    }

    private void select(UiLayout.Rect card, BooleanSupplier apply, AppearancePresetStore.Selection preparation,
                        java.util.concurrent.Executor client) {
        if (pending != null) pending.cancel();
        deferred = false;
        if (!Animations.enabled() || card == null) {
            clear();
            pending = null;
            apply.getAsBoolean();
            return;
        }
        var painted = toScreen.apply(card);
        pending = new Selection(painted.x() + painted.w() / 2, painted.y() + painted.h() / 2, apply, preparation, client);
    }

    public boolean active() { return previous != null; }
    /** Latch readiness once, before any layout or shadow decision, never partway through a frame. */
    public void beginFrame() { deferred = pending != null && !pending.ready(); }
    public boolean painting() { return active() || (pending != null && !deferred); }
    public Frame frame() { return frame; }

    public void advance(long now, UiLayout.Rect target, float density) {
        if (!active() || (pending != null && !deferred)) return;
        var path = WallpaperStore.current();
        boolean ready = running || path == null || WallpaperImage.current(path) != null;
        // The settled screen snaps both edges, not the width itself. Animating to the raw
        // rectangle makes an unchanged panel drift by fractions of a pixel for 320 ms.
        float left = Math.round(target.x() * density) / density;
        float top = Math.round(target.y() * density) / density;
        var snapped = new UiLayout.Rect(left, top, Math.round(target.right() * density) / density - left,
                Math.round(target.bottom() * density) / density - top);
        advance(now, snapped, density, UiTokens.panelRadius(AtomChatAppearance.theme()), ready);
    }

    // Interpolate in physical space. Zoom and panel size are independent axes, even when docked.
    void advance(long now, UiLayout.Rect target, float density, float corner, boolean ready) {
        if (!active()) return;
        if (!Animations.enabled()) {
            clear();
            return;
        }
        if (!running) {
            if (!ready && now - waitingSince < DECODE_TIMEOUT_NS) return;
            if (!ready) {
                AtomChat.LOGGER.warn(AtomChatLog.message("resource", "Theme wallpaper decode timed out, resuming normal wallpaper rendering"));
                clear();
                return;
            }
            started = now;
            running = true;
        }
        long elapsed = now - started;
        if (elapsed >= DURATION_NS) {
            clear();
            return;
        }
        float t = Math.max(0, elapsed / (float) DURATION_NS);
        float p = t * t * (3 - 2 * t);
        float d = from.density() + (density - from.density()) * p;
        float a = (1 - p) * from.density() / d, b = p * density / d;
        var old = from.panel();
        // Exact stationary geometry also keeps the glass and shadow cache keys stable.
        var panel = old.equals(target) && from.density() == density ? target :
                new UiLayout.Rect(old.x() * a + target.x() * b, old.y() * a + target.y() * b,
                old.w() * a + target.w() * b, old.h() * a + target.h() * b);
        float x = from.cx() * from.density() / d, y = from.cy() * from.density() / d;
        // A shrinking panel must never reverse the expanding circle. Measure the final
        // far corner in pixels and keep the point of origin fixed on the screen.
        float farX = Math.max(Math.abs(target.x() * density - x * d), Math.abs(target.right() * density - x * d));
        float farY = Math.max(Math.abs(target.y() * density - y * d), Math.abs(target.bottom() * density - y * d));
        float currentCorner = from.corner() == corner && from.density() == density
                ? corner : from.corner() * a + corner * b;
        frame = new Frame(panel, d, currentCorner, x, y,
                (float) Math.hypot(farX, farY) * p / d);
    }

    public float pointer(float coordinate, float targetDensity) {
        return frame == null ? coordinate : coordinate * targetDensity / frame.density();
    }

    public PanelOpenMotion.PanelRect blur(PanelOpenMotion.PanelRect capture, float inset, double guiScale) {
        if (frame == null) return capture;
        float radius = (float) (Math.max(0, frame.corner() - inset) * frame.density() / guiScale);
        return new PanelOpenMotion.PanelRect(capture.x(), capture.y(), capture.w(), capture.h(),
                Math.min(radius, Math.min(capture.w(), capture.h()) / 2));
    }

    /** During a reveal one moving contour clips both full-bleed backgrounds and their content. */
    public void tint(Canvas canvas, UiLayout.Rect panel, int color) {
        if (!painting()) {
            PanelBackground.drawTint(canvas, panel, color);
            return;
        }
        try (Paint fill = new Paint().setColor(color)) {
            canvas.drawRect(bounds(panel), fill);
        }
    }

    private static Rect bounds(UiLayout.Rect r) {
        return Rect.makeXYWH(r.x(), r.y(), r.w(), r.h());
    }

    /** Called only from the settled panel path, before screen-owned banners and dialogs. */
    public void paint(Canvas canvas, Surface target, UiLayout.Rect panel, float density, Consumer<Canvas> live) {
        float corner = frame == null ? UiTokens.panelRadius(AtomChatAppearance.theme()) : frame.corner();
        SoftShadow.drawPanel(canvas, panel.x(), panel.y(), panel.w(), panel.h(), corner,
                frame != null && from.panel().equals(panel) && from.corner() == corner && from.density() == density);
        int save = canvas.save();
        try {
            canvas.clipRRect(RRect.makeXYWH(panel.x(), panel.y(), panel.w(), panel.h(), corner), true);
            if (pending == null || deferred) {
                composite(canvas, panel, corner, live);
                return;
            }
            // Record this one frame only, so a retarget flattens exactly what is on screen.
            // Never re-run layout, media clocks, input handlers or page animations for a snapshot.
            Selection choice = pending;
            // An interrupted transition already contains the two clipped bezel colours.
            float stroke = active() ? 0 : PanelBackground.renderOutlineInset();
            int color = AtomChatConfig.get().panelOutlineColor;
            Image frozen;
            try (var recorder = new PictureRecorder()) {
                var recording = recorder.beginRecording(Rect.makeWH(target.getWidth(), target.getHeight()));
                recording.scale(density, density);
                capturing = true;
                try {
                    composite(recording, panel, corner, live);
                } finally {
                    capturing = false;
                }
                try (var picture = recorder.finishRecordingAsPicture()) {
                    frozen = freeze(picture, target, panel, density);
                    if (frozen == null) {
                        int before = canvas.save();
                        try {
                            canvas.scale(1 / density, 1 / density);
                            picture.playback(canvas);
                        } finally {
                            canvas.restoreToCount(before);
                        }
                    }
                }
            }
            try {
                // Show exactly the same raster as the zero-radius frame, including the edge pixels.
                if (frozen != null) drawFrozen(canvas, panel, frozen);
                if (!active()) bezel(canvas, panel, corner, stroke, color);
                pending = null;
                if (!choice.apply().getAsBoolean()) return;
                clear();
                if (frozen != null && Animations.enabled()) {
                    from = frame = new Frame(panel, density, corner, choice.x(), choice.y(), 0);
                    oldStroke = stroke;
                    oldColor = color;
                    waitingSince = System.nanoTime();
                    previous = frozen;
                    frozen = null;
                }
            } finally {
                if (frozen != null) frozen.close();
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    private static Image freeze(Picture picture, Surface target, UiLayout.Rect panel, float density) {
        int width = Math.max(1, Math.round(panel.w() * density));
        int height = Math.max(1, Math.round(panel.h() * density));
        // An immutable snapshot retains the private layer, not the bridge surface. Do not drain
        // the GPU queue for a readback only to upload the same pixels again next frame.
        try (Surface layer = target.makeSurface(ImageInfo.makeN32Premul(width, height))) {
            if (layer == null) {
                throw new IllegalStateException("Cannot allocate outgoing theme layer");
            }
            Canvas offscreen = layer.getCanvas();
            offscreen.clear(0);
            offscreen.translate(-panel.x() * density, -panel.y() * density);
            picture.playback(offscreen);
            return layer.makeImageSnapshot();
        } catch (RuntimeException | LinkageError failure) {
            AtomChat.LOGGER.warn(AtomChatLog.message("render", "Could not capture theme transition, applying directly"), failure);
            return null;
        }
    }

    private static void drawFrozen(Canvas canvas, UiLayout.Rect panel, Image image) {
        canvas.drawImageRect(image, Rect.makeWH(image.getWidth(), image.getHeight()),
                bounds(panel), SamplingMode.LINEAR, null, true);
    }

    private void composite(Canvas canvas, UiLayout.Rect panel, float corner, Consumer<Canvas> live) {
        if (previous == null) {
            live.accept(canvas);
            return;
        }
        float r = frame.radius();
        RRect circle = RRect.makeXYWH(frame.cx() - r, frame.cy() - r, r * 2, r * 2, r);
        int save = canvas.save();
        try {
            if (r > 0) canvas.clipRRect(circle, ClipMode.DIFFERENCE, true);
            drawFrozen(canvas, panel, previous);
            bezel(canvas, panel, corner, oldStroke, oldColor);
        } finally {
            canvas.restoreToCount(save);
        }
        // While the new wallpaper is in flight the old snapshot covers every pixel.
        if (r <= 0) return;
        save = canvas.save();
        try {
            canvas.clipRRect(circle, true);
            live.accept(canvas);
            bezel(canvas, panel, corner, PanelBackground.renderOutlineInset(), AtomChatConfig.get().panelOutlineColor);
        } finally {
            canvas.restoreToCount(save);
        }
    }

    // Same gradient as PanelBackground, but the moving contour is independent of the saved radius.
    private static void bezel(Canvas canvas, UiLayout.Rect panel, float radius, float width, int color) {
        if (width <= 0 || panel.w() <= width || panel.h() <= width) return;
        float half = width / 2;
        int alpha = color & 0xFF000000;
        try (var shader = Shader.makeLinearGradient(panel.x(), panel.y(), panel.x(), panel.bottom(),
                new int[]{SkiaDraw.lerpColor(color, alpha | 0x00FFFFFF, .045F),
                        SkiaDraw.lerpColor(color, alpha | 0x00FFFFFF, .015F), color,
                        SkiaDraw.lerpColor(color, alpha, .06F)}, new float[]{0, .16F, .48F, 1});
             var paint = new Paint().setAntiAlias(true).setShader(shader)
                     .setMode(PaintMode.STROKE).setStrokeWidth(width)) {
            canvas.drawRRect(RRect.makeXYWH(panel.x() + half, panel.y() + half,
                    panel.w() - width, panel.h() - width, Math.max(0, radius - half)), paint);
        }
    }

    /** Retain an accepted but unpainted selection if the graphics context changes. */
    public void resetContext() { clear(); }

    private void clear() {
        if (previous != null) previous.close();
        previous = null;
        from = frame = null;
        running = false;
    }

    /** A release already accepted by the UI must still commit if the screen leaves before painting. */
    @Override public void close() {
        Selection choice = pending;
        pending = null;
        clear();
        if (choice == null) return;
        if (choice.ready()) choice.apply().getAsBoolean();
        else choice.preparation().onReady(choice.apply()::getAsBoolean, choice.client());
    }
}
