package com.atom.chat.ui;

import io.github.humbleui.skija.Path;

/** Hand-written settings glyphs on the shell's 20-unit grid. Render only through DrawPrimitives. */
public final class SettingsGroupGlyphs {
    private SettingsGroupGlyphs() { }
    public static final Path HISTORY = Path.makeFromSVGString(
            "M3 4V9H8 M3 9C4 1 17 1 17 10C17 17 8 20 4 14 M10 6V10L13 12");
    public static final Path PACKAGE = Path.makeFromSVGString(
            "M3 6L10 2L17 6V14L10 18L3 14Z M3 6L10 10L17 6 M10 10V18 M6.5 4L13.5 8");
    public static final Path CAPACITY = Path.makeFromSVGString(
            "M3 12L5 4H15L17 12V16H3Z M3 12H17 M13 14H14");
    public static final Path CLOUD = Path.makeFromSVGString(
            "M6 16A4 4 0 0 1 5 8.13A5.2 5.2 0 0 1 15.3 9A3.5 3.5 0 0 1 14.5 16Z");
    public static final Path TRASH = Path.makeFromSVGString("M7 3H13 M3 5H17 M5 5L6 17H14L15 5 M8 8V14 M12 8V14");
    public static final Path BANNER = Path.makeFromSVGString(
            "M5 15A3 3 0 0 1 2 12V8A3 3 0 0 1 5 5H15A3 3 0 0 1 18 8V12A3 3 0 0 1 15 15H9 "
                    + "M7 8.5A1.5 1.5 0 1 0 7 11.5A1.5 1.5 0 1 0 7 8.5 M11 8.5H15 M11 11.5H14");
    public static final Path SPEAKER = Path.makeFromSVGString("M3 8H6L11 4V16L6 12H3Z M14 7C16 8.5 16 11.5 14 13 M16 4.5C20 7.5 20 12.5 16 15.5");
    public static final Path KEYBOARD = Path.makeFromSVGString("M3 5H17V15H3Z M6 8H6.2 M10 8H10.2 M14 8H14.2 M6 11H6.2 M9 11H14");
    public static final Path MESSAGE_LIST = Path.makeFromSVGString("M3 3H17V17H3Z M6 7H14 M6 10H14 M6 13H11");
    public static final Path TOUCH = Path.makeFromSVGString("M8 11V4A2 2 0 0 1 12 4V10 M12 7H14A3 3 0 0 1 17 10V14A4 4 0 0 1 13 18H9A3 3 0 0 1 6.6 16.8L3 12A1.8 1.8 0 0 1 5.7 9.7L8 12");
    public static final Path SPARKLES = Path.makeFromSVGString("M10 2L12.3 7.7L18 10L12.3 12.3L10 18L7.7 12.3L2 10L7.7 7.7Z M16 2V6 M14 4H18");
    public static final Path LAYOUT = Path.makeFromSVGString("M3 3H17V17H3Z M3 7H17 M8 7V17");
    public static final Path PRESETS = Path.makeFromSVGString(
            "M10 7H6A3 3 0 0 0 3 10V14A3 3 0 0 0 6 17H12A3 3 0 0 0 15 14V11 "
                    + "M8 4A3 3 0 0 1 10 3H15A3 3 0 0 1 18 6V11");
    public static final Path HIDDEN = Path.makeFromSVGString("M2 10C5 5 8 4 10 4C14 4 16 6 18 10C16 14 14 16 10 16C6 16 4 14 2 10Z M2 2L18 18 M8 8A3 3 0 0 0 12 12");
}
