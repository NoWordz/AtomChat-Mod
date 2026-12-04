package com.atom.chat.ui;

import com.atom.chat.net.AccountFormClient;
import com.atom.chat.render.SkiaGraphics;
import com.atom.chat.screen.ScreenMetrics;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.lwjgl.glfw.GLFW;

/** Native event and render bridge for the shared account form. */
public final class AccountFormScreen extends Screen {
    private final AccountFormPanel form;
    private EditBox usernameIme;
    private final SkiaGraphics graphics = new SkiaGraphics();

    public AccountFormScreen(AccountFormClient.Session session) {
        super(Component.translatable("atomchat.account_form." + session.mode().name().toLowerCase(java.util.Locale.ROOT)));
        form = new AccountFormPanel(session, key -> Component.translatable(key).getString());
    }

    @Override protected void init() {
        usernameIme = new EditBox(font, 0, 0, 1, 10, Component.translatable("atomchat.account_form.username"));
        addWidget(usernameIme);
        syncIme();
    }

    private void syncIme() {
        if (usernameIme == null) return;
        if (form.usernameActive()) {
            var caret = form.usernameCaret(x(width), y(height));
            usernameIme.setX(Math.round(caret.x() / x(1D)));
            usernameIme.setY(Math.round(caret.y() / y(1D)));
            setFocused(usernameIme);
            usernameIme.setFocused(true);
        } else if (getFocused() == usernameIme) {
            usernameIme.setFocused(false);
            setFocused(null);
        }
    }

    private float x(double x) { return ScreenMetrics.toVirtualX(minecraft.getWindow(), x); }
    private float y(double y) { return ScreenMetrics.toVirtualY(minecraft.getWindow(), y); }

    @Override public void extractRenderState(GuiGraphicsExtractor gui, int mx, int my, float delta) {
        syncIme();
        graphics.checkFrameBufferId();
        com.atom.chat.render.FrameTail.enqueue(gui, () -> graphics.draw(null, ScreenMetrics.uiDensity(minecraft.getWindow()),
                (canvas, image) -> form.render(canvas, x(width), y(height), x(mx), y(my), System.nanoTime())));
        if (form.finished()) minecraft.gui.setScreen(null);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        form.click(x(event.x()), y(event.y()), x(width), y(height), event.button());
        return true;
    }

    @Override public boolean charTyped(CharacterEvent event) {
        form.type(event.codepoint());
        return true;
    }

    @Override public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        int modifiers = event.modifiers();
        return key(key, modifiers);
    }

    private boolean key(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) onClose();
        else if (key == GLFW.GLFW_KEY_TAB) form.switchField();
        else if (key == GLFW.GLFW_KEY_BACKSPACE) form.backspace();
        else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) form.submit();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_A) form.selectAll();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_V) form.paste(minecraft.keyboardHandler.getClipboard());
        return true;
    }

    @Override public void onClose() { form.close(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        form.close();
        graphics.close();
        super.removed();
    }
}
