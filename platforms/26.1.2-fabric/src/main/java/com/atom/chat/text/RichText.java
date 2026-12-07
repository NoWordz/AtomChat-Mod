package com.atom.chat.text;

import com.atom.chat.chat.ImageCode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.objects.PlayerSprite;

/**
 * Immutable flat representation of a Minecraft {@link Component} tree.
 *
 * <p>The tree is flattened into runs of plain text plus their effective styles. A
 * separate root style is kept because it can be useful when rebuilding/rendering a
 * sliced piece whose selected content has no runs of its own.
 */
public final class RichText {
    public record RichRun(String text, Style style, boolean autoLink) {
        public RichRun(String text, Style style) {
            this(text, style, false);
        }

        RichRun withText(String text) {
            return new RichRun(text, style, autoLink);
        }

        RichRun restyled(String text, Style next) {
            return new RichRun(text, next, autoLink && style.getClickEvent() == next.getClickEvent());
        }

        public boolean hasItemHover() {
            return style.getHoverEvent() != null
                    && style.getHoverEvent().action() == HoverEvent.Action.SHOW_ITEM;
        }

        private boolean isPlayerSprite() {
            return style.getFont() instanceof FontDescription.PlayerSprite;
        }
    }

    private static final Pattern URL_PATTERN = Pattern.compile("(?i)\\bhttps?://[^\\s<>\"']+");

    private final List<RichRun> runs;
    private final Style rootStyle;

    private RichText(List<RichRun> runs, Style rootStyle) {
        this.runs = List.copyOf(runs);
        this.rootStyle = rootStyle;
    }

    public static RichText of(Component text) {
        List<RichRun> out = new ArrayList<>();
        // getWithStyle visits effective-style string segments, including the root
        // style on every child; literal section-sign codes inside a segment are
        // parsed separately below, which is what keeps an unrecognised or a
        // trailing one instead of swallowing it.
        for (Component part : text.toFlatList(Style.EMPTY)) {
            Style style = part.getStyle();
            appendLegacyParsed(out, nativeRunText(style, part.getString()), style, style);
        }
        return new RichText(mergeRuns(out), text.getStyle());
    }

    /** Keep slicing offsets consistent with Component.getString() while retaining the sprite's style tag. */
    public static String nativeRunText(Style style, String text) {
        if ("\uFFFC".equals(text) && style.getFont() instanceof FontDescription.PlayerSprite sprite) {
            return new PlayerSprite(sprite.profile(), sprite.hat()).defaultFallback();
        }
        return text;
    }

    private static void appendLegacyParsed(List<RichRun> out, String raw, Style baseStyle, Style style) {
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (ch == '§' && i + 1 < raw.length()) {
                char code = raw.charAt(i + 1);
                if (current.length() > 0) {
                    out.add(new RichRun(current.toString(), style));
                    current.setLength(0);
                }
                ChatFormatting cf = ChatFormatting.getByCode(code);
                if (cf == null) {
                    // Unknown code: preserve it literally instead of swallowing it.
                    current.append(ch).append(code);
                } else {
                    style = applySectionCode(style, baseStyle, cf);
                }
                i++;
            } else {
                current.append(ch);
            }
        }
        if (current.length() > 0) {
            out.add(new RichRun(current.toString(), style));
        }
    }

    private static Style applySectionCode(Style style, Style baseStyle, ChatFormatting cf) {
        return switch (cf) {
            case RESET -> baseStyle;
            case BOLD -> style.withBold(true);
            case ITALIC -> style.withItalic(true);
            case UNDERLINE -> style.withUnderlined(true);
            case STRIKETHROUGH -> style.withStrikethrough(true);
            case OBFUSCATED -> style.withObfuscated(true);
            default -> style.withColor(cf);
        };
    }

    /**
     * Joins neighbours that carry the same effective style. Flattening a tree and
     * re-reading its section codes both cut a run wherever a code appears, so
     * without this the run list would describe how the text was assembled instead
     * of how it looks.
     */
    private static List<RichRun> mergeRuns(List<RichRun> runs) {
        if (runs.size() <= 1) {
            return runs;
        }
        List<RichRun> merged = new ArrayList<>();
        for (RichRun run : runs) {
            if (!merged.isEmpty() && merged.get(merged.size() - 1).style().equals(run.style())
                    && merged.get(merged.size() - 1).autoLink() == run.autoLink()) {
                RichRun last = merged.remove(merged.size() - 1);
                merged.add(last.withText(last.text() + run.text()));
            } else {
                merged.add(run);
            }
        }
        return merged;
    }

    public static RichText literal(String text) {
        return of(Component.literal(text));
    }

    RichText withPresentationRuns(List<RichRun> visible) {
        return new RichText(visible, rootStyle);
    }

    private static final FontDescription.Resource MARKDOWN_MONOSPACE =
            new FontDescription.Resource(net.minecraft.resources.Identifier.tryParse("atomchat:markdown_monospace"));

    static Style markdownMonospace(Style style) {
        return style.withFont(MARKDOWN_MONOSPACE);
    }

    public static boolean isMarkdownMonospace(Style style) {
        return MARKDOWN_MONOSPACE.equals(style.getFont());
    }

    static Style markdownLink(Style style, java.net.URI uri) {
        return style.withClickEvent(new ClickEvent.OpenUrl(uri)).withUnderlined(true);
    }

    public static RichText empty() {
        return new RichText(List.of(), Style.EMPTY);
    }

    public String getString() {
        StringBuilder sb = new StringBuilder();
        for (RichRun run : runs) {
            sb.append(run.text());
        }
        return sb.toString();
    }

    public List<RichRun> runs() {
        return runs;
    }

    public boolean isEmpty() {
        return runs.isEmpty();
    }

    /**
     * Rebuilds a Minecraft {@link Component} from this flat run list, preserving each
     * run's effective style. Useful when a rewrite has to splice original styled
     * slices back together with new placeholder runs.
     */
    public Component toText() {
        MutableComponent out = Component.literal("").setStyle(rootStyle);
        for (RichRun run : runs) {
            out.append(Component.literal(run.text()).setStyle(run.style()));
        }
        return out;
    }

    public RichText slice(int from, int to) {
        String full = getString();
        int start = Math.max(0, Math.min(from, full.length()));
        int end = Math.max(0, Math.min(to, full.length()));
        if (start > end) {
            return new RichText(List.of(), rootStyle);
        }
        start = adjustStartBoundary(full, start);
        end = adjustEndBoundary(full, end);
        if (start >= end) {
            return new RichText(List.of(), rootStyle);
        }

        List<RichRun> out = new ArrayList<>();
        int pos = 0;
        for (RichRun run : runs) {
            int runEnd = pos + run.text().length();
            if (runEnd > start && pos < end) {
                int s = Math.max(0, start - pos);
                int e = Math.min(run.text().length(), end - pos);
                if (s < e) {
                    out.add(run.withText(run.text().substring(s, e)));
                }
            }
            pos = runEnd;
            if (pos >= end) {
                break;
            }
        }
        return new RichText(out, rootStyle);
    }

    /**
     * Returns a copy with {@code [from, to)} replaced by {@code replacement}.
     * Indices are clamped and adjusted off surrogate pairs exactly like
     * {@link #slice}. The root style of this text is kept.
     */
    public RichText splice(int from, int to, RichText replacement) {
        String full = getString();
        int start = Math.max(0, Math.min(from, full.length()));
        int end = Math.max(0, Math.min(to, full.length()));
        start = adjustStartBoundary(full, start);
        end = adjustEndBoundary(full, end);
        if (start > end) {
            int swap = start;
            start = end;
            end = swap;
        }
        List<RichRun> out = new ArrayList<>(slice(0, start).runs());
        if (replacement != null) {
            out.addAll(replacement.runs());
        }
        out.addAll(slice(end, full.length()).runs());
        return new RichText(mergeRuns(out), rootStyle);
    }

    /**
     * Returns a copy with click/hover interactions and underlines removed, while
     * keeping colours and other visible styling. Used for private-chat sender
     * names, where vanilla /msg click actions would otherwise turn the name into
     * a misleading link.
     */
    public RichText stripInteractions() {
        List<RichRun> out = new ArrayList<>();
        for (RichRun run : runs) {
            Style style = run.style();
            Style clean = style;
            if (style.getClickEvent() != null) {
                clean = clean.withClickEvent(null);
            }
            if (style.getHoverEvent() != null) {
                clean = clean.withHoverEvent(null);
            }
            if (style.isUnderlined()) {
                clean = clean.withUnderlined(false);
            }
            out.add(new RichRun(run.text(), clean));
        }
        return new RichText(out, rootStyle);
    }

    /** Remove actions from a display-only name without changing any visible wire styling. */
    public RichText withoutEvents() {
        boolean events = rootStyle.getClickEvent() != null || rootStyle.getHoverEvent() != null;
        for (RichRun run : runs) events |= run.style().getClickEvent() != null || run.style().getHoverEvent() != null;
        if (!events) return this;
        List<RichRun> out = new ArrayList<>(runs.size());
        for (RichRun run : runs) {
            out.add(new RichRun(run.text(), run.style().withClickEvent(null).withHoverEvent(null)));
        }
        return new RichText(out, rootStyle.withClickEvent(null).withHoverEvent(null));
    }

    /** Omit native player-head objects from text-only chat presentation. */
    public RichText withoutPlayerSprites() {
        if (runs.stream().noneMatch(RichRun::isPlayerSprite)) return this;
        var visible = runs.stream().filter(run -> !run.isPlayerSprite()).toList();
        return new RichText(mergeRuns(visible), rootStyle);
    }

    /** Save the original click actions. Bare URLs are linked again when history is loaded. */
    public RichText withoutAutoLinks() {
        if (runs.stream().noneMatch(RichRun::autoLink)) return this;
        List<RichRun> out = new ArrayList<>(runs.size());
        for (RichRun run : runs) {
            out.add(run.autoLink() ? new RichRun(run.text(), run.style().withClickEvent(null)) : run);
        }
        return new RichText(out, rootStyle);
    }

    public RichText linkifyUrls() {
        List<RichRun> out = new ArrayList<>();
        for (RichRun run : runs) {
            if (run.style().getClickEvent() != null) {
                out.add(run);
                continue;
            }

            // An image code's tail looks exactly like the rest of a URL
            // (",name=…,w=…,h=…]]"), so linking it produced a bogus OPEN_URL that
            // threw URISyntaxException when clicked. Stay off the code's own range.
            List<int[]> codes = ImageCode.ranges(run.text());
            Matcher matcher = URL_PATTERN.matcher(run.text());
            int last = 0;
            while (matcher.find()) {
                if (ImageCode.covers(codes, matcher.start())) {
                    continue;
                }
                String url = matcher.group();
                java.net.URI uri;
                try {
                    uri = java.net.URI.create(url);
                } catch (IllegalArgumentException malformed) {
                    // Keep the original text and consider any later URL on this run.
                    continue;
                }
                if (matcher.start() > last) {
                    out.add(new RichRun(run.text().substring(last, matcher.start()), run.style()));
                }
                Style urlStyle = run.style().withClickEvent(new ClickEvent.OpenUrl(uri));
                out.add(new RichRun(url, urlStyle, true));
                last = matcher.end();
            }
            if (last < run.text().length()) {
                out.add(new RichRun(run.text().substring(last), run.style()));
            }
        }
        return new RichText(out, rootStyle);
    }

    /** True when any run (or the root style) carries an explicit colour. */
    public boolean hasColor() {
        if (rootStyle.getColor() != null) {
            return true;
        }
        for (RichRun run : runs) {
            if (run.style().getColor() != null) {
                return true;
            }
        }
        return false;
    }

    /** Returns a copy with every run's style passed through {@code mapper}. */
    public RichText mapStyles(java.util.function.UnaryOperator<Style> mapper) {
        List<RichRun> out = new ArrayList<>();
        for (RichRun run : runs) {
            out.add(run.restyled(run.text(), mapper.apply(run.style())));
        }
        return new RichText(out, rootStyle);
    }

    /** Run-wise concatenation; the root style comes from {@code first}. */
    public static RichText concat(RichText first, RichText second) {
        List<RichRun> out = new ArrayList<>(first.runs);
        out.addAll(second.runs);
        return new RichText(out, first.rootStyle);
    }

    public Style rootStyle() {
        return rootStyle;
    }

    /**
     * Moves a start index left so it never points between the two UTF-16 code
     * units of a surrogate pair.
     */
    private static int adjustStartBoundary(String text, int index) {
        if (index > 0 && index < text.length()
                && Character.isHighSurrogate(text.charAt(index - 1))
                && Character.isLowSurrogate(text.charAt(index))) {
            return index - 1;
        }
        return index;
    }

    /**
     * Moves an end index right so it never points between the two UTF-16 code
     * units of a surrogate pair.
     */
    private static int adjustEndBoundary(String text, int index) {
        if (index > 0 && index < text.length()
                && Character.isHighSurrogate(text.charAt(index - 1))
                && Character.isLowSurrogate(text.charAt(index))) {
            return index + 1;
        }
        return index;
    }
}
