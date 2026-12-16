package com.atom.chat.ui;



import com.atom.chat.render.CornerGeometry;
import com.atom.lib.design.atomchat.UiTokens;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.chat.ui.input.ClickTarget;
import io.github.humbleui.skija.Canvas;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Panel-centred picker-family modal. Input is routed by ConfirmationInput, business stays with the caller. */
public final class ConfirmationDialog {
    private static final float NAMED_BODY_HEIGHT = 158;
    private static final float NAME_LABEL_HEIGHT = 19;
    private static final float NAME_PREVIEW_GAP = 6;
    private enum Action { REMEMBER, CANCEL, CONFIRM, DISMISS, FIELD }
    private record PointerId(Object prompt, Action action) {}

    private final ConfirmationState state = new ConfirmationState();
    private Object prompt = new Object();
    private String title = "", message = "", cancelLabel = "", confirmLabel = "";
    private ConfirmationLayout geometry;
    private boolean visible;
    private boolean tutorial;
    private boolean dangerous;
    private final ConfirmationSurface.Button[] buttons={new ConfirmationSurface.Button(),new ConfirmationSurface.Button()};
    private Runnable dismissAction, secondaryAction;
    private float progress, pulse;
    private final ScrollController bodyScroll = new ScrollController(false);
    private float bodyLineHeight;
    private int pressed = -1;
    private NamedPrompt named;
    private UiLayout.Rect nameBounds;
    private int nameFocus;

    private record NamedPrompt(ConfirmationNameField input, String label, BiConsumer<Canvas, UiLayout.Rect> preview,
                               Predicate<String> save) {}
    public boolean isActive() { return visible; }
    public boolean hasPendingAction() { return state.active(); }
    ConfirmationLayout geometry() { return geometry; }
    public void open(String title, String message, String cancelLabel, String confirmLabel, Runnable action) {
        if(consentDismiss!=null) cancel();
        rememberRect=null;rememberAction=null;
        tutorial = false; dangerous = true; dismissAction = secondaryAction = null;
        named = null;
        nameBounds = null;
        this.title = title; this.message = message; this.cancelLabel = cancelLabel; this.confirmLabel = confirmLabel;
        geometry = null; visible = true; prompt = new Object(); state.open(action);
        pressed = -1; pulse = 0; bodyScroll.reset();
    }
    public void openNamed(String title, String label, String placeholder, String cancelLabel, String saveLabel,
                          BiConsumer<Canvas, UiLayout.Rect> preview, Predicate<String> save) {
        open(title, "", cancelLabel, saveLabel, () -> {});
        dangerous = false;
        named = new NamedPrompt(new ConfirmationNameField(placeholder), label, preview, save);
        nameFocus = 0;
    }

    public UiLayout.Rect focusedTextBounds() {
        return state.active() && named != null && nameFocus == 0 && nameBounds != null
                ? named.input().caretBounds(nameBounds) : null;
    }

    public boolean namedActive() { return state.active() && named != null; }

    public boolean type(int codePoint) {
        if (namedActive() && nameFocus == 0) named.input().type(codePoint);
        return visible;
    }

    public void key(int key, int modifiers, Supplier<String> clipboard, Consumer<String> copy) {
        if (!namedActive()) {
            key(key);
            return;
        }
        switch (key) {
            case 256 -> cancel();
            case 258 -> nameFocus = (nameFocus + ((modifiers & 1) == 0 ? 1 : 2)) % 3;
            case 257, 335 -> {
                if (progress >= 1) {
                    if (nameFocus == 1) { press(0); cancel(); }
                    else { press(1); submitName(); }
                }
            }
            default -> {
                if (nameFocus == 0) named.input().key(key, modifiers, clipboard, copy);
                else if (key == 32 && progress >= 1) {
                    if (nameFocus == 1) { press(0); cancel(); }
                    else { press(1); submitName(); }
                }
            }
        }
    }

    private void submitName() {
        if (namedActive() && named.save().test(named.input().value())) state.cancel();
    }

    public void openDangerous(String title,String message,String cancel,String confirm,Runnable action) {
        open(title,message,cancel,confirm,action);dangerous=true;
    }
    private String rememberLabel;
    private Runnable rememberAction;
    private UiLayout.Rect rememberRect;
    public void openConsent(String title,String message,String remember,String cancel,String confirm,java.util.function.Consumer<Boolean> accept,Runnable dismiss) {
        openDangerous(title,message,cancel,confirm,()->{ consentDismiss=null;accept.accept(false); });
        consentDismiss=dismiss;
        rememberLabel=remember;
        rememberAction=()->{consentDismiss=null;cancel();accept.accept(true);};
    }
    private Runnable consentDismiss;
    public void openConflict(String title, String message, String reloadLabel, String overwriteLabel,
                             Runnable reload, Runnable overwrite) {
        openDangerous(title, message, reloadLabel, overwriteLabel, () -> {
            secondaryAction = null;
            overwrite.run();
        });
        secondaryAction = reload;
    }
    private void secondary() {
        Runnable action = state.active() ? secondaryAction : null;
        cancel();
        if (action != null) action.run();
    }
    public void openTutorial(String title, String message, String cancelLabel, String confirmLabel,
                             Runnable dismiss, Runnable watch) {
        open(title, message, cancelLabel, confirmLabel, watch);
        tutorial = true; dangerous = false; dismissAction = dismiss;
        state.key(258); // Watching is the primary tutorial action; destructive dialogs still focus Cancel.
    }
    public void cancel() {
        if(consentDismiss!=null){var close=consentDismiss;consentDismiss=null;close.run();}
        secondaryAction = null;
        boolean run = tutorial && state.active();
        state.cancel();
        if (run && dismissAction != null) dismissAction.run();
    }
    public void reset() {
        if(consentDismiss!=null)cancel();
        secondaryAction = null; state.cancel(); visible = false; progress = 0; geometry = null; named = null; nameBounds = null;
    }
    public boolean scroll(float x,float y,double amount) {
        if(!tutorial||geometry==null||!geometry.surface().contains(x,y))return false;
        bodyScroll.wheelBy(-(float)amount*bodyLineHeight);
        return true;
    }
    public void key(int key) {
        if (!state.active()) return;
        if (tutorial && key == 256) return;
        if ((consentDismiss != null || secondaryAction != null) && key == 256) { cancel(); return; }
        if (progress < 1 && (key == 257 || key == 335 || key == 32)) return;
        if (key == 257 || key == 335 || key == 32) press(state.confirmFocused() ? 1 : 0);
        if ((tutorial || consentDismiss != null || secondaryAction != null) && (key == 257 || key == 335 || key == 32)) {
            if (state.confirmFocused()) state.confirm(); else secondary();
        } else state.key(key);
    }
    private void press(int button) { pressed = button; pulse = UiMotion.POPUP_MS; buttons[button].press(); }
    public ClickTarget clickTarget(float x, float y, int button) {
        if (!visible) return null;
        if (button != 0 || geometry == null || !state.active() || progress < 1) return ClickTarget.blocked();
        if (consentDismiss!=null && rememberRect!=null && rememberRect.contains(x,y))
            return ClickTarget.action(new PointerId(prompt,Action.REMEMBER),rememberAction);
        if (geometry.cancel().contains(x, y)) return buttonTarget(Action.CANCEL, 0, this::secondary);
        if (geometry.confirm().contains(x, y)) {
            return buttonTarget(Action.CONFIRM, 1, named == null ? state::confirm : this::submitName);
        }
        if (named != null && nameBounds != null && nameBounds.contains(x, y)) {
            return ClickTarget.action(new PointerId(prompt, Action.FIELD), () -> {
                nameFocus = 0;
                named.input().placeCaret(nameBounds, x);
            });
        }
        if (!geometry.surface().contains(x, y) && !tutorial && named == null) {
            return ClickTarget.action(new PointerId(prompt, Action.DISMISS), this::cancel);
        }
        return ClickTarget.blocked();
    }

    private ClickTarget buttonTarget(Action action, int index, Runnable activate) {
        return new ClickTarget(new PointerId(prompt, action),
                () -> buttons[index].hold(true),
                () -> buttons[index].hold(false),
                () -> { press(index); activate.run(); });
    }

    public void click(float x, float y, int button) {
        ClickTarget target = clickTarget(x, y, button);
        if (target != null) target.activate().run();
    }
    public void render(Canvas canvas, UiLayout.Rect panel, float mx, float my) {
        render(canvas, panel, mx, my, 16);
    }
    public void render(Canvas canvas, UiLayout.Rect panel, float mx, float my, float dt) {
        if (!isActive()) return;
        progress = UiMotion.approach(progress, state.active() ? 1 : 0, dt, Animations.ms(UiMotion.POPUP_MS));
        if (!state.active() && progress <= .001F) { reset(); return; }
        ClickRipples.block(panel);
        if (named != null) {
            renderNamed(canvas, panel, mx, my, dt);
            return;
        }
        var provisional = ConfirmationLayout.of(panel, 1);
        float bodyWidth=Math.max(1,provisional.surface().w()-provisional.padding()*2);
        var text=tutorial ? ConfirmationText.wrap(message,bodyWidth,UiTokens.FONT_BUTTON)
                : ConfirmationText.fit(message,bodyWidth,UiTokens.SETTINGS_TILE_SUB);
        float bodySize=text.size(),lineHeight=text.lineHeight();
        bodyLineHeight=lineHeight;
        var bodyFont=FontManager.font(bodySize);
        List<String> lines=text.lines();
        geometry = ConfirmationLayout.of(panel, lines.size(), lineHeight);
        while (!tutorial && bodySize > UiTokens.DIALOG_MIN_TEXT_SIZE
                && lines.size() * lineHeight > geometry.cancel().y() - geometry.surface().y()
                - geometry.padding() * 1.5F - UiTokens.HEADER_HEIGHT) {
            text=ConfirmationText.fit(message,bodyWidth,bodySize*.9F);
            bodySize=text.size();
            bodyFont = FontManager.font(bodySize);
            lineHeight=text.lineHeight();
            lines=text.lines();
            geometry = ConfirmationLayout.of(panel, lines.size(), lineHeight);
        }
        var box = geometry.surface();
        int saved = canvas.getSaveCount();
        canvas.save();
        try (var opacity = new io.github.humbleui.skija.Paint().setAlphaf(progress)) {
        PanelBackground.clipInterior(canvas, panel);
        PickerModalPaint.backdrop(canvas,panel,progress);
        ConfirmationSurface.surface(canvas,box,progress);
        if (progress < 1) canvas.saveLayer(io.github.humbleui.types.Rect.makeXYWH(panel.x(), panel.y(), panel.w(), panel.h()), opacity);
        ClickRipples.block(box);
        canvas.save();
        try {
            CornerGeometry.clip(canvas, box.x(), box.y(), box.w(), box.h(), PickerModalPaint.radius());
            float pad = geometry.padding();
            float x = box.x() + pad;
            var titleFont = FontManager.font(UiTokens.SETTINGS_TILE_TITLE);
            com.atom.chat.render.DrawPrimitives.drawIconCentered(canvas,
                    tutorial ? com.atom.chat.onboarding.GuideIcon.PATH : TablerIcons.ALERT_TRIANGLE,
                    x+UiTokens.COMPOSER_ICON_SIZE/2,geometry.titleCenterY(),UiTokens.COMPOSER_ICON_SIZE,
                    dangerous ? UiTokens.dangerColor() : com.atom.chat.config.AtomChatConfig.get().accentColor);
            SkiaFontRenderer.drawText(canvas,titleFont,SkiaFontRenderer.truncate(titleFont,title,
                            Math.max(0,box.right()-pad-geometry.titleTextX())),geometry.titleTextX(),
                    SkiaFontRenderer.centerBaselineY(titleFont,geometry.titleCenterY()),0xFFFFFFFF);
            float y = box.y() + pad + UiTokens.HEADER_HEIGHT;
            canvas.save();
            try {
                CornerGeometry.clip(canvas, x, y, Math.max(0, box.w() - pad * 2),
                        Math.max(0, geometry.cancel().y() - y - pad / 2), 0);
                float bodyHeight=Math.max(0,geometry.cancel().y()-y-pad/2);
                bodyScroll.setContent(lines.size()*lineHeight,bodyHeight);
                bodyScroll.updateAnimation(UiStagger.frameTimeMillis());
                y-=bodyScroll.getScrollY();
                for (String line : lines) {
                    SkiaFontRenderer.drawText(canvas, bodyFont, line, x,
                            SkiaFontRenderer.centerBaselineY(bodyFont, y + lineHeight / 2), 0xFFB9C3D2);
                    y += lineHeight;
                }
            } finally { canvas.restore(); }
            if (consentDismiss!=null) {
                float gap=UiTokens.BUTTON_GAP;
                float third=Math.max(0,(box.w()-2*pad-2*gap)/3);
                float top=geometry.cancel().y();
                rememberRect=new UiLayout.Rect(x,top,third,UiTokens.BUTTON_H);
                geometry=new ConfirmationLayout(box,new UiLayout.Rect(x+third+gap,top,third,UiTokens.BUTTON_H),
                    new UiLayout.Rect(x+2*(third+gap),top,third,UiTokens.BUTTON_H),pad);
                var font=FontManager.font(UiTokens.SETTINGS_TILE_SUB);
                SkiaFontRenderer.drawText(canvas,font,SkiaFontRenderer.truncate(font,rememberLabel,third),x,
                    SkiaFontRenderer.centerBaselineY(font,top+UiTokens.BUTTON_H/2),
                    rememberRect.contains(mx,my)?com.atom.chat.config.AtomChatConfig.get().accentColor:0xFFB9C3D2);
            }
            pulse = Math.max(0, pulse - Math.max(0, dt));
            drawButton(canvas, 0, geometry.cancel(), cancelLabel, !state.confirmFocused(), state.active() && geometry.cancel().contains(mx, my), dt);
            drawButton(canvas, 1, geometry.confirm(), confirmLabel, state.confirmFocused(), state.active() && geometry.confirm().contains(mx, my), dt);
        } finally { canvas.restore(); }
        } finally { canvas.restoreToCount(saved); }
    }
    private void renderNamed(Canvas canvas, UiLayout.Rect panel, float mx, float my, float dt) {
        geometry = ConfirmationLayout.of(panel, 1, UiTokens.s(NAMED_BODY_HEIGHT));
        var box = geometry.surface();
        float pad = geometry.padding();
        float x = box.x() + pad;
        float w = Math.max(1, box.w() - 2 * pad);
        float top = box.y() + pad + UiTokens.HEADER_HEIGHT;
        float bottom = geometry.cancel().y() - pad / 2;
        float available = Math.max(0, bottom - top);
        float inputH = Math.min(UiTokens.BUTTON_H, available * .6F);
        float labelH = Math.min(UiTokens.s(NAME_LABEL_HEIGHT), Math.max(0, available - inputH));
        float previewH = Math.max(0, available - inputH - labelH - UiTokens.s(NAME_PREVIEW_GAP));
        nameBounds = new UiLayout.Rect(x, bottom - inputH, w, inputH);
        int saved = canvas.getSaveCount();
        canvas.save();
        try (var opacity = new io.github.humbleui.skija.Paint().setAlphaf(progress)) {
            PanelBackground.clipInterior(canvas, panel);
            PickerModalPaint.backdrop(canvas, panel, progress);
            ConfirmationSurface.surface(canvas, box, progress);
            if (progress < 1) {
                canvas.saveLayer(io.github.humbleui.types.Rect.makeXYWH(panel.x(), panel.y(), panel.w(), panel.h()), opacity);
            }
            ClickRipples.block(box);
            CornerGeometry.clip(canvas, box.x(), box.y(), box.w(), box.h(), PickerModalPaint.radius());
            var titleFont = FontManager.font(UiTokens.SETTINGS_TILE_TITLE);
            var labelFont = FontManager.font(UiTokens.SETTINGS_TILE_SUB);
            com.atom.chat.render.DrawPrimitives.drawIconCentered(canvas, TablerIcons.PLUS,
                    x + UiTokens.COMPOSER_ICON_SIZE / 2, geometry.titleCenterY(), UiTokens.COMPOSER_ICON_SIZE,
                    com.atom.chat.config.AtomChatConfig.get().accentColor);
            SkiaFontRenderer.drawText(canvas, titleFont, SkiaFontRenderer.truncate(titleFont, title,
                            Math.max(0, box.right() - pad - geometry.titleTextX())), geometry.titleTextX(),
                    SkiaFontRenderer.centerBaselineY(titleFont, geometry.titleCenterY()), 0xFFFFFFFF);
            if (previewH > 0) named.preview().accept(canvas, new UiLayout.Rect(x, top, w, previewH));
            if (labelH > 0) SkiaFontRenderer.drawText(canvas, labelFont, named.label(), x,
                    SkiaFontRenderer.centerBaselineY(labelFont, nameBounds.y() - labelH / 2), 0xFFB9C3D2);
            if (inputH > 0) named.input().draw(canvas, nameBounds, namedActive() && nameFocus == 0);
            drawButton(canvas, 0, geometry.cancel(), cancelLabel, nameFocus == 1,
                    namedActive() && geometry.cancel().contains(mx, my), dt);
            drawButton(canvas, 1, geometry.confirm(), confirmLabel, nameFocus == 2,
                    namedActive() && geometry.confirm().contains(mx, my), dt);
        } finally {
            canvas.restoreToCount(saved);
        }
    }

    private void drawButton(Canvas canvas, int index, UiLayout.Rect rect, String label, boolean focused, boolean hovered, float dt) {
        buttons[index].drawModal(canvas,rect,label,index==1,dangerous,focused,hovered,dt,1);
    }
}
