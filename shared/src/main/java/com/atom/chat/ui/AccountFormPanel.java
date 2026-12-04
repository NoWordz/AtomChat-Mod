package com.atom.chat.ui;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.font.FontManager;
import com.atom.chat.net.AccountFormClient;
import com.atom.chat.net.AccountFormClient.State;
import com.atom.chat.net.AccountFormWire;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Paint;

import java.util.Arrays;
import java.util.Locale;
import java.util.function.Function;

/** The login, registration and binding preset. Platform screens forward raw input only. */
public final class AccountFormPanel {
    private final AccountFormClient.Session session;
    private final Function<String, String> translate;
    private final StringBuilder username = new StringBuilder();
    private final char[] password = new char[AccountFormWire.MAX_PASSWORD];
    private final ConfirmationSurface.Button cancel = new ConfirmationSurface.Button();
    private final ConfirmationSurface.Button submit = new ConfirmationSurface.Button();
    private int passwordLength;
    private boolean passwordFocused;
    private boolean selectedAll;
    private float progress;
    private long lastFrame;

    record Layout(UiLayout.Rect box, UiLayout.Rect username, UiLayout.Rect password,
                  UiLayout.Rect cancel, UiLayout.Rect submit, float scale, float titleY, float serverY,
                  float usernameLabelY, float passwordLabelY, float statusY) {}

    public AccountFormPanel(AccountFormClient.Session session, Function<String, String> translate) {
        this.session = session;
        this.translate = translate;
    }

    public boolean finished() { return session.state() == State.CLOSED && progress == 0F; }
    public boolean usernameActive() { return !passwordFocused && editing(); }

    public UiLayout.Rect usernameCaret(float width, float height) {
        var layout = layout(width, height);
        var field = layout.username();
        float inset = LayoutTokens.AUTH_FORM_PADDING * .7F * layout.scale();
        var font = FontManager.font(UiTokens.FONT_BUTTON * layout.scale());
        float end = field.x() + inset + SkiaFontRenderer.getStringWidth(font, username.toString());
        return new UiLayout.Rect(Math.min(field.right() - inset, end), field.y(), 1F, field.h());
    }

    public void close() {
        clearPassword();
        session.cancel();
    }

    public void render(Canvas canvas, float width, float height, float x, float y, long now) {
        session.tick(now);
        boolean closed = session.state() == State.CLOSED;
        if (closed) clearPassword();
        float dt = lastFrame == 0L ? 16F : Math.max(0F, Math.min(50F, (now - lastFrame) / 1_000_000F));
        lastFrame = now;
        progress = UiMotion.approach(progress, closed ? 0F : 1F, dt, Animations.ms(UiMotion.POPUP_MS));
        if (progress <= 0F) return;
        var layout = layout(width, height);
        var box = layout.box();
        var title = FontManager.font(UiTokens.SETTINGS_TILE_TITLE * layout.scale());
        var body = FontManager.font(UiTokens.FONT_BUTTON * layout.scale());
        int alpha = Math.round(progress * 255F);
        float center = box.x() + box.w() / 2F;
        float inset = LayoutTokens.AUTH_FORM_PADDING * layout.scale();
        PickerModalPaint.backdrop(canvas, new UiLayout.Rect(0F, 0F, width, height), progress);
        ConfirmationSurface.surface(canvas, box, progress);
        String mode = session.mode().name().toLowerCase(Locale.ROOT);
        centered(canvas, title, text(mode), center, layout.titleY(), box.w() - 2 * inset, ink(alpha, 0xFFFFFF));
        centered(canvas, body, session.serverName(), center, layout.serverY(), box.w() - 2 * inset, ink(alpha, 0xC9D0DC));
        field(canvas, layout.username(), layout.usernameLabelY(), body, text("username"),
                username.toString(), !passwordFocused, alpha, inset, now);
        field(canvas, layout.password(), layout.passwordLabelY(), body, text("password"),
                "•".repeat(passwordLength), passwordFocused, alpha, inset, now);
        String status = switch (session.state()) {
            case REJECTED -> text("rejected");
            case TIMED_OUT -> text("timeout");
            case WAITING -> text("waiting");
            default -> "";
        };
        centered(canvas, body, status, center, layout.statusY(), box.w() - 2 * inset, ink(alpha, 0xFFFFFF));
        cancel.drawModal(canvas, layout.cancel(), text("cancel"), false, false, false,
                layout.cancel().contains(x, y) && !closed, dt, progress);
        boolean enabled = canSubmit();
        submit.drawModal(canvas, layout.submit(), text(mode), true, false, false,
                enabled && layout.submit().contains(x, y), dt, progress * (enabled ? 1F : .5F));
    }

    private void field(Canvas canvas, UiLayout.Rect rect, float labelY, Font font, String label, String value,
                       boolean focused, int alpha, float inset, long now) {
        boolean editable = session.state() != State.WAITING && session.state() != State.CLOSED;
        int accent = AtomChatConfig.get().accentColor;
        PickerModalPaint.inputField(canvas, rect, alpha, accent, focused && editable);
        float x = rect.x() + inset * .7F;
        float y = rect.y() + rect.h() / 2F;
        float available = rect.right() - x - inset * .7F;
        SkiaFontRenderer.drawText(canvas, font, label, x,
                SkiaFontRenderer.baselineY(font, labelY), ink(alpha, 0xFFFFFF));
        String visible = value;
        while (!visible.isEmpty() && SkiaFontRenderer.getStringWidth(font, visible) > available) {
            visible = visible.substring(Character.charCount(visible.codePointAt(0)));
        }
        float advance = SkiaFontRenderer.getStringWidth(font, visible);
        if (focused && selectedAll && editable && advance > 0F) {
            CornerGeometry.drawRoundedRect(canvas, x, y - rect.h() * .30F, advance, rect.h() * .60F,
                    LayoutTokens.AUTH_CARET_GAP, UiTokens.withAlpha(accent, alpha * .45F));
        }
        SkiaFontRenderer.drawText(canvas, font, visible, x, SkiaFontRenderer.centerBaselineY(font, y), ink(alpha, 0xFFFFFF));
        if (focused && editable && Animations.caretVisible(now / 1_000_000L)) {
            try (var caret = new Paint().setColor(ink(alpha, 0xFFFFFF)).setStrokeWidth(LayoutTokens.FORM_FIELD_RING)) {
                float cursor = Math.min(rect.right() - inset * .5F, x + advance + LayoutTokens.AUTH_CARET_GAP);
                canvas.drawLine(cursor, y - rect.h() * .27F, cursor, y + rect.h() * .27F, caret);
            }
        }
    }

    private static void centered(Canvas canvas, Font font, String value, float x, float y, float width, int ink) {
        if (!value.isEmpty()) SkiaFontRenderer.drawTextCentered(canvas, font,
                SkiaFontRenderer.truncate(font, value, Math.max(0F, width)), x, y, ink);
    }

    private static int ink(int alpha, int rgb) { return (alpha << 24) | rgb; }

    private static Layout layout(float width, float height) {
        float titleHeight = SkiaFontRenderer.textHeight(FontManager.font(UiTokens.SETTINGS_TILE_TITLE));
        float bodyHeight = SkiaFontRenderer.textHeight(FontManager.font(UiTokens.FONT_BUTTON));
        return layout(width, height, titleHeight, bodyHeight);
    }

    static Layout layout(float width, float height, float titleHeight, float bodyHeight) {
        float padding = LayoutTokens.AUTH_FORM_PADDING;
        float lineGap = LayoutTokens.AUTH_FORM_LINE_GAP;
        float sectionGap = LayoutTokens.AUTH_FORM_SECTION_GAP;
        float controlHeight = UiTokens.BUTTON_H;
        float fullHeight = 2F * padding + titleHeight + 4F * bodyHeight + 3F * controlHeight
                + 4F * lineGap + 3F * sectionGap;
        float scale = Math.min(1F, Math.min(width / LayoutTokens.AUTH_FORM_SAFE_W,
                height / (fullHeight + 2F * sectionGap)));
        float w = LayoutTokens.AUTH_FORM_WIDTH * scale;
        float h = fullHeight * scale;
        var box = new UiLayout.Rect((width - w) / 2F, (height - h) / 2F, w, h);
        float pad = padding * scale;
        float gap = lineGap * scale;
        float groupGap = sectionGap * scale;
        float titleLine = titleHeight * scale;
        float bodyLine = bodyHeight * scale;
        float control = controlHeight * scale;
        float left = box.x() + pad;
        float inner = w - 2F * pad;
        float titleTop = box.y() + pad;
        float serverTop = titleTop + titleLine + gap;
        float usernameLabelTop = serverTop + bodyLine + groupGap;
        var user = new UiLayout.Rect(left, usernameLabelTop + bodyLine + gap, inner, control);
        float passwordLabelTop = user.bottom() + groupGap;
        var password = new UiLayout.Rect(left, passwordLabelTop + bodyLine + gap, inner, control);
        float statusTop = password.bottom() + gap;
        float actionWidth = (inner - pad) / 2F;
        float buttonY = statusTop + bodyLine + groupGap;
        return new Layout(box, user, password, new UiLayout.Rect(left, buttonY, actionWidth, control),
                new UiLayout.Rect(left + actionWidth + pad, buttonY, actionWidth, control), scale,
                titleTop + titleLine / 2F, serverTop + bodyLine / 2F, usernameLabelTop + bodyLine / 2F,
                passwordLabelTop + bodyLine / 2F, statusTop + bodyLine / 2F);
    }

    public void click(float x, float y, float width, float height, int button) {
        if (button != 0 || session.state() == State.CLOSED) return;
        var layout = layout(width, height);
        if (layout.cancel().contains(x, y)) {
            cancel.press();
            close();
        } else if (layout.submit().contains(x, y)) {
            submit();
        } else if (layout.username().contains(x, y) || layout.password().contains(x, y)) {
            passwordFocused = layout.password().contains(x, y);
            selectedAll = false;
        }
    }

    public void switchField() {
        passwordFocused = !passwordFocused;
        selectedAll = false;
    }

    public void selectAll() { selectedAll = true; }

    public void backspace() {
        if (!editing()) return;
        if (selectedAll) clearField();
        else if (passwordFocused && passwordLength > 0) {
            if (passwordLength >= 2 && Character.isSurrogatePair(password[passwordLength - 2], password[passwordLength - 1])) {
                password[--passwordLength] = '\0';
            }
            password[--passwordLength] = '\0';
        } else if (!passwordFocused && !username.isEmpty()) {
            username.setLength(username.offsetByCodePoints(username.length(), -1));
        }
        selectedAll = false;
    }

    public void type(int codePoint) {
        if (!editing() || !Character.isValidCodePoint(codePoint) || Character.isISOControl(codePoint)) return;
        if (selectedAll) clearField();
        selectedAll = false;
        if (passwordFocused) {
            if (passwordLength + Character.charCount(codePoint) <= password.length) {
                passwordLength += Character.toChars(codePoint, password, passwordLength);
            }
        } else if (username.length() + Character.charCount(codePoint) <= AccountFormWire.MAX_USERNAME) {
            username.appendCodePoint(codePoint);
        }
    }

    public void paste(String value) { if (value != null) value.codePoints().limit(128).forEach(this::type); }

    private boolean editing() {
        return session.state() != State.WAITING && session.state() != State.CLOSED;
    }

    private boolean canSubmit() { return editing() && !username.toString().isBlank() && passwordLength > 0; }

    public void submit() {
        if (!canSubmit()) return;
        char[] value = Arrays.copyOf(password, passwordLength);
        try {
            if (session.submit(username.toString(), value, System.nanoTime())) {
                submit.press();
                clearPassword();
                passwordFocused = true;
                selectedAll = false;
            }
        } finally {
            Arrays.fill(value, '\0');
        }
    }

    private void clearField() {
        if (passwordFocused) clearPassword();
        else username.setLength(0);
    }

    private void clearPassword() {
        Arrays.fill(password, '\0');
        passwordLength = 0;
    }

    private String text(String name) { return translate.apply("atomchat.account_form." + name); }
}
