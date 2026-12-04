package com.atom.chat.ui;

import com.atom.chat.net.AccountFormClient;
import com.atom.chat.render.SkiaGraphics;
import com.atom.chat.screen.ScreenMetrics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import net.minecraft.client.gui.screen.ComposerIme;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.screen.SdlScreenInput;

/** Native event and render bridge for the shared account form. */
public final class AccountFormScreen extends Screen {
    private final ComposerIme ime = new ComposerIme();
    private final AccountFormPanel form;
    private final SkiaGraphics graphics = new SkiaGraphics();

    public AccountFormScreen(AccountFormClient.Session session) {
        super(Component.translatable("atomchat.account_form." + session.mode().name().toLowerCase(java.util.Locale.ROOT)));
        form = new AccountFormPanel(session, key -> Component.translatable(key).getString());
    }

    private float x(double x) { return ScreenMetrics.toVirtualX(minecraft.getWindow(), x); }
    private float y(double y) { return ScreenMetrics.toVirtualY(minecraft.getWindow(), y); }

    @Override public void extractRenderState(GuiGraphicsExtractor gui, int mx, int my, float delta) {
        ime.updateFocus(minecraft, form.usernameActive() ? this : null);
        if (form.usernameActive()) {
            var caret = form.usernameCaret(x(width), y(height));
            int left = Math.round(caret.x() / x(1D));
            ime.extract(minecraft, gui, left, Math.round(caret.y() / y(1D)),
                    left + 1, Math.round(caret.bottom() / y(1D)));
        }
        graphics.checkFrameBufferId();
        com.atom.chat.render.FrameTail.enqueue(gui, () -> graphics.draw(null, ScreenMetrics.uiDensity(minecraft.getWindow()),
                (canvas, image) -> form.render(canvas, x(width), y(height), x(mx), y(my), System.nanoTime())));
        if (form.finished()) minecraft.gui.setScreen(null);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        form.click(x(event.x()), y(event.y()), x(width), y(height), SdlScreenInput.pointerButton(event.button()));
        return true;
    }

    @Override public boolean preeditUpdated(PreeditEvent event) {
        return form.usernameActive() && ime.update(event, font);
    }

    @Override public boolean charTyped(CharacterEvent event) {
        form.type(event.codepoint());
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (ime.handlesCompositionKey(minecraft, event)) return true;
        int key = SdlScreenInput.logicalKey(event);
        int modifiers = SdlScreenInput.modifiers(event);
        return key(key, modifiers);
    }

    private boolean key(int key, int modifiers) {
        if (key == 256) onClose();
        else if (key == 258) form.switchField();
        else if (key == 259) form.backspace();
        else if (key == 257 || key == 335) form.submit();
        else if ((modifiers & 2) != 0 && key == 65) form.selectAll();
        else if ((modifiers & 2) != 0 && key == 86) form.paste(minecraft.keyboardHandler.getClipboard());
        return true;
    }

    @Override public void onClose() { form.close(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        ime.updateFocus(minecraft, null);
        form.close();
        graphics.close();
        super.removed();
    }
}
