package com.atom.chat.ui;

import com.atom.chat.net.AccountFormClient;
import com.atom.chat.render.SkiaGraphics;
import com.atom.chat.screen.ScreenMetrics;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Native event and render bridge for the shared account form. */
public final class AccountFormScreen extends Screen {
    private final AccountFormPanel form;
    private TextFieldWidget usernameIme;
    private final SkiaGraphics graphics = new SkiaGraphics();

    public AccountFormScreen(AccountFormClient.Session session) {
        super(Text.translatable("atomchat.account_form." + session.mode().name().toLowerCase(java.util.Locale.ROOT)));
        form = new AccountFormPanel(session, key -> Text.translatable(key).getString());
    }

    @Override protected void init() {
        usernameIme = new TextFieldWidget(textRenderer, 0, 0, 1, 10, Text.translatable("atomchat.account_form.username"));
        addSelectableChild(usernameIme);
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

    private float x(double x) { return ScreenMetrics.toVirtualX(client.getWindow(), x); }
    private float y(double y) { return ScreenMetrics.toVirtualY(client.getWindow(), y); }

    @Override public void render(DrawContext gui, int mx, int my, float delta) {
        gui.draw();
        syncIme();
        graphics.checkFrameBufferId();
        graphics.draw(null, ScreenMetrics.uiDensity(client.getWindow()),
                (canvas, image) -> form.render(canvas, x(width), y(height), x(mx), y(my), System.nanoTime()));
        if (form.finished()) client.setScreen(null);
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        form.click(x(mx), y(my), x(width), y(height), button);
        return true;
    }

    @Override public boolean charTyped(char character, int modifiers) {
        form.type(character);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        return key(key, modifiers);
    }

    private boolean key(int key, int modifiers) {
        if (key == GLFW.GLFW_KEY_ESCAPE) close();
        else if (key == GLFW.GLFW_KEY_TAB) form.switchField();
        else if (key == GLFW.GLFW_KEY_BACKSPACE) form.backspace();
        else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) form.submit();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_A) form.selectAll();
        else if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && key == GLFW.GLFW_KEY_V) form.paste(client.keyboard.getClipboard());
        return true;
    }

    @Override public void close() { form.close(); }
    @Override public boolean shouldPause() { return false; }
    @Override public void removed() {
        form.close();
        graphics.close();
        super.removed();
    }
}
