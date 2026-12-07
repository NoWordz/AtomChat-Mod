package com.atom.chat.text;

import com.atom.chat.chat.ImageCode;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.Map;

/** Shared, bounded presentation cache. Keys are the immutable native body, not message IDs. */
public final class MarkdownPresentation {
    private static final int CACHE_SIZE = 512;
    private static final Map<RichText, RichText> CACHE = new LinkedHashMap<>(128, .75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<RichText, RichText> entry) {
            return size() > CACHE_SIZE;
        }
    };

    private MarkdownPresentation() {}

    public static synchronized RichText project(RichText original) {
        return CACHE.computeIfAbsent(original, MarkdownPresentation::parse);
    }

    private static RichText parse(RichText original) {
        String source = original.getString();
        if (ImageCode.contains(source)) return original;
        var runs = original.runs();
        var reserved = new BitSet();
        int position = 0;
        for (var run : runs) {
            int end = position + run.text().length();
            var style = run.style();
            if (style.getInsertion() != null || (style.getClickEvent() != null && !run.autoLink())) {
                reserved.set(position, end);
            }
            position = end;
        }
        // Only links made by this client's bare-URL scanner may yield to Markdown.
        // A native action anywhere in the syntax keeps the entire occurrence intact.
        var presentation = MarkdownText.parse(source, (from, to) -> {
            int blocked = reserved.nextSetBit(from);
            return blocked < 0 || blocked >= to;
        });
        if (presentation == null) return original;

        var visible = new ArrayList<RichText.RichRun>(presentation.size());
        int index = 0, offset = 0;
        for (var piece : presentation) {
            int start = piece.from();
            if (piece.replacement() != null) {
                var style = original.rootStyle().withClickEvent(null).withHoverEvent(null).withInsertion(null);
                if ((piece.style() & MarkdownText.MONO) != 0) style = RichText.markdownMonospace(style);
                visible.add(new RichText.RichRun(piece.replacement(), style));
                continue;
            }
            while (start < piece.to()) {
                while (index < runs.size() && start >= offset + runs.get(index).text().length()) {
                    offset += runs.get(index++).text().length();
                }
                var run = runs.get(index);
                int end = Math.min(piece.to(), offset + run.text().length());
                var style = run.style();
                if ((piece.style() & MarkdownText.BOLD) != 0) style = style.withBold(true);
                if ((piece.style() & MarkdownText.ITALIC) != 0) style = style.withItalic(true);
                if ((piece.style() & MarkdownText.MONO) != 0) style = RichText.markdownMonospace(style);
                if ((piece.style() & MarkdownText.CODE) != 0) {
                    style = style.withClickEvent(null).withHoverEvent(null).withInsertion(null).withObfuscated(false);
                }
                if (piece.link() != null) {
                    style = RichText.markdownLink(style, piece.link());
                }
                visible.add(run.restyled(source.substring(start, end), style));
                start = end;
            }
        }
        // Appending many adjacent escape or emphasis pieces must not concatenate growing strings.
        var merged = new ArrayList<RichText.RichRun>(visible.size());
        for (int i = 0; i < visible.size();) {
            var first = visible.get(i++);
            if (i == visible.size() || !compatible(first, visible.get(i))) {
                merged.add(first);
                continue;
            }
            var text = new StringBuilder(first.text());
            while (i < visible.size() && compatible(first, visible.get(i))) {
                text.append(visible.get(i++).text());
            }
            merged.add(first.withText(text.toString()));
        }
        return original.withPresentationRuns(merged);
    }

    private static boolean compatible(RichText.RichRun a, RichText.RichRun b) {
        return a.autoLink() == b.autoLink() && a.style().equals(b.style());
    }
}
