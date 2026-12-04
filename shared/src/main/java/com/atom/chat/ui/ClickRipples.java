package com.atom.chat.ui;


import com.atom.chat.render.ScrollEdgeFade;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import java.util.ArrayList;
import java.util.List;

/** Per-screen feedback. Existing controls publish their painted geometry during the frame. */
public final class ClickRipples {
    private static final ThreadLocal<ClickRipples> DRAWING = new ThreadLocal<>();
    private record Region(UiLayout.Rect bounds, float radius, int color, ScrollEdgeFade.Window clip, boolean circular) { }
    private record Active(Region region, Ripple ripple) { }
    private static final int MAX_ACTIVE = 12;
    private final List<Region> regions = new ArrayList<>();
    private final List<Active> active = new ArrayList<>();
    private Object owner;

    public void begin(Object owner) {
        if (this.owner != owner) active.clear();
        this.owner = owner;
        regions.clear();
        DRAWING.set(this);
    }
    public static void region(float x, float y, float w, float h, float radius, int surface) {
        ClickRipples drawing = DRAWING.get();
        if (drawing == null || w <= 0 || h <= 0 || drawing.regions.size() >= 512) return;
        drawing.register(new UiLayout.Rect(x, y, w, h), radius, surface, false);
    }
    static void region(UiLayout.Rect bounds, float radius, int surface, boolean circular) {
        ClickRipples drawing = DRAWING.get();
        if (drawing == null || bounds.w() <= 0 || bounds.h() <= 0 || drawing.regions.size() >= 512) return;
        drawing.register(bounds, radius, surface, circular);
    }
    private void register(UiLayout.Rect bounds, float radius, int surface, boolean circular) {
        regions.add(new Region(bounds, radius, UiTokens.onAccent(surface), ScrollEdgeFade.currentWindow(), circular));
    }
    public static void block(UiLayout.Rect bounds) {
        ClickRipples drawing = DRAWING.get();
        if (drawing != null) drawing.regions.add(new Region(bounds, 0, 0, ScrollEdgeFade.currentWindow(), false));
    }
    public void click(float x, float y) {
        if (!Animations.enabled()) { active.clear(); return; }
        for (int i = regions.size() - 1; i >= 0; i--) {
            Region region = regions.get(i);
            if (!region.bounds().contains(x, y) || region.clip() != null && !region.clip().bounds().contains(x, y)) {
                continue;
            }
            if (region.color() == 0) return;
            if (active.size() == MAX_ACTIVE) active.remove(0);
            Ripple ripple = new Ripple(); ripple.start(x, y, true);
            active.add(new Active(region, ripple));
            return;
        }
    }
    public void end(Canvas canvas, float dt) {
        try {
            active.removeIf(wave -> !regions.contains(wave.region()));
            for (Active wave : active) {
                wave.ripple().update(dt, Animations.enabled());
                Region region = wave.region();
                if (region.clip() == null) {
                    wave.ripple().draw(canvas, region.bounds(), region.radius(), region.color(), region.circular());
                } else {
                    region.clip().drawFeedback(canvas, region.bounds(),
                            () -> wave.ripple().draw(canvas, region.bounds(), region.radius(), region.color(), region.circular()));
                }
            }
            active.removeIf(wave -> wave.ripple().size() == 0);
        } finally { DRAWING.remove(); }
    }
    public void clear() { active.clear(); regions.clear(); DRAWING.remove(); }
}
