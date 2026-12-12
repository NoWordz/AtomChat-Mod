package com.atom.chat.ui;

import com.atom.chat.render.CornerGeometry;
import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.config.ClientHotReload;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Paint;
import io.github.humbleui.skija.PaintMode;
import io.github.humbleui.types.Rect;
import java.util.List;
import java.util.function.Function;

/** Edits the real panel rectangle; content zoom remains a separate setting. */
public final class PanelEditor {
    public enum Result { PASS, CONSUMED, SAVE }

    private AtomChatConfig config;
    private final boolean live;
    private final Function<String, String> translate;
    private Geometry original;
    private Geometry preview;

    private record Geometry(float width, float height, float x, float y, boolean custom, boolean half,
                            boolean autoWidth, boolean autoHeight) {
        static Geometry of(AtomChatConfig cfg) {
            return new Geometry(cfg.panelWidth, cfg.panelHeight, cfg.panelPositionX, cfg.panelPositionY,
                    cfg.panelPositionCustom, cfg.halfScreenMode, cfg.panelWidthAutomatic, cfg.panelHeightAutomatic);
        }

        // Do not roll back changes made through other controls while the overlay was open.
        void restore(AtomChatConfig cfg, Geometry last, Geometry before) {
            if (last.width != before.width && cfg.panelWidth == last.width) cfg.panelWidth = width;
            if (last.height != before.height && cfg.panelHeight == last.height) cfg.panelHeight = height;
            if (last.x != before.x && cfg.panelPositionX == last.x) cfg.panelPositionX = x;
            if (last.y != before.y && cfg.panelPositionY == last.y) cfg.panelPositionY = y;
            if (last.custom != before.custom && cfg.panelPositionCustom == last.custom) cfg.panelPositionCustom = custom;
            if (last.half != before.half && cfg.halfScreenMode == last.half) cfg.halfScreenMode = half;
            if (last.autoWidth != before.autoWidth && cfg.panelWidthAutomatic == last.autoWidth) cfg.panelWidthAutomatic = autoWidth;
            if (last.autoHeight != before.autoHeight && cfg.panelHeightAutomatic == last.autoHeight) cfg.panelHeightAutomatic = autoHeight;
        }
    }
    private UiLayout.Rect initial;
    private boolean rebaseOnNextFrame;
    private final ConfirmationSurface.Button[] buttons = new ConfirmationSurface.Button[2];
    private PanelEditorModel model;
    private final PressScale movePress = PressScale.bounce();
    private final PressScale[] gripPress = new PressScale[8];
    private float moveHover;
    private float progress;
    private boolean closing, committed;
    private boolean movingToolbar, toolbarCustom;
    private float toolbarX, toolbarY, pointerStartX, pointerStartY, toolbarStartX, toolbarStartY;

    public PanelEditor(AtomChatConfig config, Function<String, String> translate,
                       float x, float y, float w, float h, float vw, float vh) {
        this.config = config;
        live = com.atom.chat.platform.Platform.isInstalled() && config == AtomChatConfig.get();
        this.translate = translate;
        original = Geometry.of(config);
        float zoom = zoom();
        initial = new UiLayout.Rect(x * zoom, y * zoom, w * zoom, h * zoom);
        model = new PanelEditorModel(initial.x(), initial.y(), initial.w(), initial.h(), vw * zoom, vh * zoom);
        for (int i = 0; i < buttons.length; i++) buttons[i] = new ConfirmationSurface.Button();
        for (int i = 0; i < gripPress.length; i++) gripPress[i] = PressScale.bounce();
        if (live) ClientHotReload.editing(true);
        // A live phone already supplies the painted geometry. Merely opening the editor
        // must not pin an automatic size or replace the saved anchor with snapped pixels.
        // A detached preview or a docked panel needs an initial phone rectangle.
        if (!live || config.halfScreenMode) sync(vw * zoom, vh * zoom, null);
        else preview = original;
    }

    private Runnable hidePreview(AtomChatConfig persisted) {
        var target = config;
        var shown = Geometry.of(target);
        Geometry.of(persisted).restore(target, preview, original);
        var masked = Geometry.of(target);
        return () -> shown.restore(target, masked, shown);
    }

    private float zoom() { return Math.max(.8F, Math.min(1.5F, config.contentScale)); }
    private UiLayout.Rect box() { return new UiLayout.Rect(model.x(), model.y(), model.width(), model.height()); }
    public boolean closing() { return closing; }
    public boolean closed() { return closing && progress <= .001F; }

    public boolean resizing() { return model.dragging() && !model.moving(); }

    /** The screen reports its real painted rectangle after settings or viewport changes. */
    public void followPanel(float x, float y, float width, float height, float vw, float vh) {
        if (closing || model.dragging()) return;
        float zoom = zoom();
        model = new PanelEditorModel(x * zoom, y * zoom, width * zoom, height * zoom, vw * zoom, vh * zoom);
        if (rebaseOnNextFrame) {
            original = preview = Geometry.of(config);
            initial = box();
            rebaseOnNextFrame = false;
        }
    }

    private PanelEditorLayout layout(float width, float height) {
        var layout = PanelEditorLayout.of(width, height, box());
        if (!toolbarCustom) return layout;
        float x = Math.max(0, Math.min(toolbarX, width - layout.toolbar().w()));
        float y = Math.max(0, Math.min(toolbarY, height - layout.toolbar().h()));
        return layout.at(x, y);
    }

    private void sync(float width, float height, UiLayout.Rect before) {
        model.viewport(width, height);
        boolean resizeX = before == null || before.w() != model.width();
        boolean resizeY = before == null || before.h() != model.height();
        boolean moveX = resizeX || before.x() != model.x();
        boolean moveY = resizeY || before.y() != model.y();
        if (!moveX && !moveY) return;
        config.halfScreenMode = false;
        if (resizeX) {
            config.panelWidth = model.width() / UiTokens.SCALE;
            config.panelWidthAutomatic = false;
        }
        if (resizeY) {
            config.panelHeight = model.height() / UiTokens.SCALE;
            config.panelHeightAutomatic = false;
        }
        if (moveX || !config.panelPositionCustom)
            config.panelPositionX = width > model.width() ? model.x() / (width - model.width()) : 0;
        if (moveY || !config.panelPositionCustom)
            config.panelPositionY = height > model.height() ? model.y() / (height - model.height()) : 0;
        config.panelPositionCustom = true;
        preview = Geometry.of(config);
        if (live) config.panelPreview(this::hidePreview);
    }

    public void cancel() {
        if (committed) return;
        if (live) config.panelPreview(null);
        original.restore(config, preview, original);
        if (live) ClientHotReload.cancelPreview(AtomChatConfig.get());
        committed = true;
        model.end();
        movingToolbar = false;
    }

    public boolean save() {
        if (live) config.panelPreview(null);
        committed = AtomChatConfig.saveChecked(config);
        if (!committed && live && config != AtomChatConfig.get()) {
            // Conflict resolution publishes the external geometry while the overlay is
            // still open. A second drag must edit that instance, not the rejected draft.
            config = AtomChatConfig.get();
            original = preview = Geometry.of(config);
            model.end();
            movingToolbar = false;
            rebaseOnNextFrame = true;
        }
        if (!committed && live) config.panelPreview(this::hidePreview);
        return committed;
    }

    /** Persistence already succeeded; finish without another save or an old-snapshot rollback. */
    public void finishAfterSettingsReset() {
        if (live) config.panelPreview(null);
        committed = true;
        model.end(); movingToolbar = false; closing = true;
    }

    public boolean requestClose(boolean save) {
        if (closing) return true;
        if (save && !save()) return false;
        model.end();
        closing = true;
        return true;
    }

    private List<PanelEditorGeometry.Grip> grips() { return PanelEditorGeometry.grips(box()); }

    private PanelEditorModel.Handle borderAt(float x, float y) {
        for (var grip : grips()) if (grip.bounds().contains(x, y)) return grip.handle();
        var b = box();
        float band = UiTokens.EDGE_CONTROL_INSET * 2;
        boolean alongWidth = x >= b.x() && x <= b.right();
        boolean alongHeight = y >= b.y() && y <= b.bottom();
        if (alongWidth && Math.abs(y - b.y()) <= band) return PanelEditorModel.Handle.NORTH;
        if (alongHeight && Math.abs(x - b.x()) <= band) return PanelEditorModel.Handle.WEST;
        if (alongHeight && Math.abs(x - b.right()) <= band) return PanelEditorModel.Handle.EAST;
        if (alongWidth && Math.abs(y - b.bottom()) <= band) return PanelEditorModel.Handle.SOUTH;
        return null;
    }

    public void render(Canvas canvas, float vw, float vh) { render(canvas, vw, vh, -1, -1, 16); }

    public void render(Canvas canvas, float vw, float vh, float mx, float my, float dt) {
        float zoom = zoom();
        model.viewport(vw * zoom, vh * zoom);
        progress = UiMotion.approach(progress, closing ? 0 : 1, dt, Animations.ms(UiMotion.POPUP_MS));
        int saved = canvas.save();
        try (var opacity = new Paint().setAlphaf(progress)) {
            canvas.scale(1 / zoom, 1 / zoom);
            canvas.saveLayer(Rect.makeWH(vw * zoom, vh * zoom), opacity);
            draw(canvas, vw * zoom, vh * zoom, mx * zoom, my * zoom, dt);
        } finally { canvas.restoreToCount(saved); }
    }

    private void draw(Canvas canvas, float width, float height, float mx, float my, float dt) {
        var b = box();
        try (var guide = new Paint().setAntiAlias(true).setColor(config.accentColor)
                .setStrokeWidth(UiTokens.SCALE).setMode(PaintMode.STROKE)) {
            canvas.drawRect(Rect.makeXYWH(b.x(), b.y(), b.w(), b.h()), guide);
            guide.setColor(0x667AC8FF);
            canvas.drawLine(width/2, 0, width/2, height, guide);
            canvas.drawLine(0, height/2, width, height/2, guide);
            var anchors = PanelEditorGeometry.anchors(width, height);
            int nearest = model.nearestAnchor(width, height, UiTokens.PANEL_TOP_GAP);
            for (int i = 0; i < anchors.size(); i++) {
                guide.setColor(model.moving() && i == nearest ? config.accentColor : 0x667AC8FF);
                var anchor = anchors.get(i);
                canvas.drawCircle(anchor.x(), anchor.y(), UiTokens.EDGE_CONTROL_INSET, guide);
            }
        }
        var hovered = borderAt(mx, my);
        var grips = grips();
        for (int i = 0; i < grips.size(); i++) {
            var grip = grips.get(i);
            var r = grip.bounds();
            gripPress[i].update(hovered == grip.handle(), model.activeHandle() == grip.handle(), dt, Animations.enabled(), r.w());
            gripPress[i].begin(canvas, grip.x(), grip.y());
            try { CornerGeometry.drawRoundedRect(canvas, r.x(), r.y(), r.w(), r.h(), UiTokens.EDGE_CONTROL_INSET, config.accentColor); }
            finally { canvas.restore(); }
        }
        var move = PanelEditorGeometry.moveHandle(b, width);
        moveHover = UiMotion.approach(moveHover, move.contains(mx, my) ? 1 : 0, dt, UiMotion.HOVER_MS);
        movePress.update(move.contains(mx, my), model.moving(), dt, Animations.enabled(), move.w());
        movePress.begin(canvas, move.x() + move.w()/2, move.y() + move.h()/2);
        try {
            CornerGeometry.drawRoundedRect(canvas, move.x(), move.y(), move.w(), move.h(), move.h()/2, config.accentColor);
            if (moveHover > 0) CornerGeometry.drawRoundedRect(canvas, move.x(), move.y(), move.w(), move.h(), move.h()/2,
                    io.github.humbleui.skija.Color.makeARGB((int)(60 * moveHover), 255, 255, 255));
            com.atom.chat.render.DrawPrimitives.drawIconCentered(canvas, EditorActionIcons.MOVE,
                    move.x() + move.w()/2, move.y() + move.h()/2, move.h()*.6F, UiTokens.onAccent(config.accentColor));
        } finally { canvas.restore(); }
        var layout = layout(width, height);
        var toolbar = layout.toolbar();
        ConfirmationSurface.surface(canvas, toolbar, 1);
        var font = FontManager.font(UiTokens.FONT_BUTTON);
        SkiaFontRenderer.drawTextCentered(canvas, font,
                SkiaFontRenderer.truncate(font, text("hint"), layout.title().w()),
                layout.title().x() + layout.title().w() / 2, layout.title().y() + layout.title().h() / 2, 0xFFFFFFFF);
        drawButton(canvas, 0, layout.reset(), "reset", false, mx, my, dt);
        drawButton(canvas, 1, layout.save(), "save", true, mx, my, dt);
    }

    private String text(String key) { return translate.apply("atomchat.panel_editor." + key); }
    private void drawButton(Canvas canvas, int index, UiLayout.Rect rect, String key,
                            boolean primary, float mx, float my, float dt) {
        buttons[index].draw(canvas, rect, text(key), primary, false, false, rect.contains(mx, my), dt, 1);
    }

    public com.atom.chat.ui.input.ClickTarget toolbarClickTarget(float x, float y, int button, float vw, float vh,
                                                                java.util.function.Consumer<Boolean> finish) {
        if (button != 0 || closing) return null;
        float scale = zoom();
        var controls = layout(vw * scale, vh * scale);
        int index = controls.save().contains(x * scale, y * scale) ? 1
                : controls.reset().contains(x * scale, y * scale) ? 0 : -1;
        if (index < 0) return null;
        return new com.atom.chat.ui.input.ClickTarget(java.util.List.of(this, index),
                () -> buttons[index].hold(true), () -> buttons[index].hold(false), () -> {
                    if (click(x, y, button, vw, vh) == Result.SAVE) finish.accept(true);
                });
    }

    public Result click(float x, float y, int button, float vw, float vh) {
        if (closing) return Result.CONSUMED;
        float zoom = zoom();
        x *= zoom; y *= zoom; vw *= zoom; vh *= zoom;
        var layout = layout(vw, vh);
        // The toolbar is painted last, so it owns any overlapping hit regions.
        if (layout.toolbar().contains(x, y)) {
            if (button != 0) return Result.CONSUMED;
            if (layout.save().contains(x, y)) { buttons[1].press(); return Result.SAVE; }
            if (layout.reset().contains(x, y)) {
                buttons[0].press();
                var before = box();
                model = new PanelEditorModel(initial.x(), initial.y(), initial.w(), initial.h(), vw, vh);
                sync(vw, vh, before);
            } else if (layout.title().contains(x, y)) {
                movingToolbar = true; toolbarCustom = true;
                toolbarX = layout.toolbar().x(); toolbarY = layout.toolbar().y();
                pointerStartX = x; pointerStartY = y;
                toolbarStartX = layout.toolbar().x(); toolbarStartY = layout.toolbar().y();
            }
            return Result.CONSUMED;
        }
        if (PanelEditorGeometry.moveHandle(box(), vw).contains(x, y)) {
            if (button == 0) model.begin(PanelEditorModel.Handle.MOVE, x, y);
            return Result.CONSUMED;
        }
        var border = borderAt(x, y);
        if (border != null) {
            if (button == 0) model.begin(border, x, y);
            return Result.CONSUMED;
        }
        return box().contains(x, y) ? Result.PASS : Result.CONSUMED;
    }

    public boolean drag(float x, float y, float vw, float vh) {
        if (closing) return false;
        float zoom = zoom();
        if (movingToolbar) {
            var toolbar = layout(vw * zoom, vh * zoom).toolbar();
            toolbarX = Math.max(0, Math.min(toolbarStartX + x * zoom - pointerStartX, vw * zoom - toolbar.w()));
            toolbarY = Math.max(0, Math.min(toolbarStartY + y * zoom - pointerStartY, vh * zoom - toolbar.h()));
            return true;
        }
        if (!model.dragging()) return false;
        var before = box();
        model.drag(x * zoom, y * zoom, vw * zoom, vh * zoom);
        if (model.moving()) model.snap(vw * zoom, vh * zoom, UiTokens.PANEL_TOP_GAP);
        sync(vw * zoom, vh * zoom, before);
        return true;
    }

    public boolean release(float vw, float vh) {
        if (movingToolbar) { movingToolbar = false; return true; }
        if (!model.dragging()) return false;
        float zoom = zoom();
        if (model.moving()) {
            var before = box();
            model.snap(vw * zoom, vh * zoom, UiTokens.PANEL_TOP_GAP);
            sync(vw * zoom, vh * zoom, before);
        }
        model.end();
        return true;
    }

    public boolean overToolbar(float x, float y, float vw, float vh) {
        float zoom = zoom();
        return closing || layout(vw * zoom, vh * zoom).toolbar().contains(x * zoom, y * zoom);
    }
}
