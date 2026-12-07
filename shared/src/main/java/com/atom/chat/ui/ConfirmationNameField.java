package com.atom.chat.ui;

import com.atom.chat.config.AtomChatConfig;
import com.atom.chat.font.FontManager;
import com.atom.chat.render.CornerGeometry;
import com.atom.chat.render.SkiaFontRenderer;
import com.atom.lib.design.atomchat.UiTokens;
import io.github.humbleui.skija.Canvas;
import io.github.humbleui.skija.Font;
import io.github.humbleui.skija.Paint;

import java.util.function.Consumer;
import java.util.function.Supplier;

final class ConfirmationNameField {
    private final String placeholder;
    private String value = "";
    private int caret;
    private int anchor;
    private float scroll;

    ConfirmationNameField(String placeholder) {
        this.placeholder = placeholder;
    }

    String value() { return value; }

    void type(int character) {
        if (!Character.isValidCodePoint(character) || Character.isISOControl(character)) return;
        insert(new String(Character.toChars(character)));
    }

    private void insert(String replacement) {
        if (replacement == null) return;
        int start = Math.min(caret, anchor);
        int end = Math.max(caret, anchor);
        StringBuilder text = new StringBuilder();
        replacement.codePoints().filter(cp -> !Character.isISOControl(cp)).forEach(text::appendCodePoint);
        value = value.substring(0, start) + text + value.substring(end);
        caret = anchor = start + text.length();
    }

    void key(int key, int modifiers, Supplier<String> clipboard, Consumer<String> copy) {
        boolean select = (modifiers & 1) != 0;
        boolean command = (modifiers & (2 | 8)) != 0;
        if (command) {
            switch (key) {
                case 65 -> { anchor = 0; caret = value.length(); }
                case 67, 88 -> {
                    if (caret == anchor) return;
                    copy.accept(value.substring(Math.min(caret, anchor), Math.max(caret, anchor)));
                    if (key == 88) insert("");
                }
                case 86 -> insert(clipboard.get());
            }
            return;
        }
        switch (key) {
            case 263 -> move(caret != anchor && !select ? Math.min(caret, anchor) : step(-1), select);
            case 262 -> move(caret != anchor && !select ? Math.max(caret, anchor) : step(1), select);
            case 268 -> move(0, select);
            case 269 -> move(value.length(), select);
            case 259, 261 -> {
                if (caret == anchor) anchor = step(key == 259 ? -1 : 1);
                insert("");
            }
        }
    }

    private int step(int amount) {
        if ((caret == 0 && amount < 0) || (caret == value.length() && amount > 0)) return caret;
        return value.offsetByCodePoints(caret, amount);
    }

    private void move(int index, boolean select) {
        caret = index;
        if (!select) anchor = caret;
    }

    void placeCaret(UiLayout.Rect field, float x) {
        Font font = font();
        float target = x - field.x() - padding() + scroll;
        int index = 0;
        float previous = 0;
        while (index < value.length()) {
            int next = value.offsetByCodePoints(index, 1);
            float advance = width(font, next);
            if (target < (advance + previous) / 2) break;
            index = next;
            previous = advance;
        }
        move(index, false);
    }

    UiLayout.Rect caretBounds(UiLayout.Rect field) {
        float x = field.x() + padding() + width(font(), caret) - scroll;
        x = Math.max(field.x(), Math.min(field.right() - 1, x));
        return new UiLayout.Rect(x, field.y(), 1, field.h());
    }

    private static float padding() { return UiTokens.INPUT_ROW_PAD * .6F; }

    private static Font font() { return FontManager.font(UiTokens.FONT_BUTTON); }

    private float width(Font font, int length) {
        return length == 0 ? 0 : SkiaFontRenderer.getStringWidth(font, value.substring(0, length));
    }

    void draw(Canvas canvas, UiLayout.Rect field, boolean focused) {
        int accent = AtomChatConfig.get().accentColor;
        PickerModalPaint.inputField(canvas, field, 255, accent, focused);
        float inset = padding();
        float available = Math.max(1, field.w() - inset * 2);
        float midY = field.y() + field.h() / 2;
        Font font = font();
        float advance = width(font, caret);
        scroll = Math.max(0, Math.min(scroll, advance));
        scroll = Math.max(scroll, advance - available + 1);
        float x = field.x() + inset;
        canvas.save();
        try {
            CornerGeometry.clip(canvas, x, field.y(), available, field.h(), 0);
            if (focused && caret != anchor) {
                float first = width(font, Math.min(caret, anchor));
                float last = width(font, Math.max(caret, anchor));
                CornerGeometry.drawRoundedRect(canvas, x + first - scroll, midY - field.h() * .29F, last - first,
                        field.h() * .58F, UiTokens.EDGE_CONTROL_INSET, UiTokens.withAlpha(accent, 110));
            }
            SkiaFontRenderer.drawText(canvas, font, value.isEmpty() ? placeholder : value, x - scroll,
                    SkiaFontRenderer.centerBaselineY(font, midY), value.isEmpty() ? 0xFFB9C3D2 : 0xFFFFFFFF);
            if (focused && Animations.caretVisible(System.currentTimeMillis())) {
                try (var paint = new Paint().setColor(0xFFFFFFFF).setStrokeWidth(UiTokens.SCALE)) {
                    float cursor = x + advance - scroll;
                    canvas.drawLine(cursor, midY - field.h() * .28F, cursor, midY + field.h() * .28F, paint);
                }
            }
        } finally {
            canvas.restore();
        }
    }
}
