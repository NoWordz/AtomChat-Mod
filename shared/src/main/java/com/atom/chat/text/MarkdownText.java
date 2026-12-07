package com.atom.chat.text;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Chat Markdown emits source slices and display-only decorations in source order. */
final class MarkdownText {
    static final int BOLD = 1, ITALIC = 2, MONO = 4, CODE = 8;
    private static final Pattern FENCE = Pattern.compile(" {0,3}(`{3,}|~{3,})[^\\r\\n]*");
    private static final Pattern HEADING = Pattern.compile(" {0,3}#{1,6}[ \\t]+");
    private static final Pattern LIST = Pattern.compile("([ \\t]*)([-+*]|[0-9]{1,9}[.)])([ \\t]+)");
    private static final Pattern DIVIDER = Pattern.compile(":?-{3,}:?");
    private static final String ESCAPABLE = "\\`*_{}[]()#+-.!>|~";

    private sealed interface Token permits Piece, InlineLink, Marker {}

    record Piece(int from, int to, String replacement, int style, URI link) implements Token {
        String text(String source) { return replacement == null ? source.substring(from, to) : replacement; }
    }

    private record Line(int from, int to) {}
    private record Table(List<Line> cells, int line) {}
    private record Link(int labelEnd, int end, URI url) {}

    @FunctionalInterface
    interface LinkPolicy {
        boolean accepts(int from, int to);
    }

    private MarkdownText() {}

    static List<Piece> parse(String source) {
        return parse(source, (from, to) -> true);
    }

    /** Null means the renderer can reuse the original native text verbatim. */
    static List<Piece> parse(String source, LinkPolicy links) {
        if (source.chars().noneMatch(ch -> "#*_~`|>[-+\\.)".indexOf(ch) >= 0)) return null;
        var document = new Document(source, links);
        document.parse();
        return document.changed ? List.copyOf(document.pieces) : null;
    }

    private static final class Document {
        final String source;
        final LinkPolicy links;
        final List<Line> lines = new ArrayList<>();
        final List<Piece> pieces = new ArrayList<>();
        boolean changed;
        boolean firstLine = true;

        Document(String source, LinkPolicy links) {
            this.source = source;
            this.links = links;
            int at = 0;
            for (;;) {
                int end = source.indexOf('\n', at);
                if (end < 0) end = source.length();
                int contentEnd = end > at && source.charAt(end - 1) == '\r' ? end - 1 : end;
                lines.add(new Line(at, contentEnd));
                if (end == source.length()) break;
                at = end + 1;
            }
        }

        void parse() {
            for (int index = 0; index < lines.size();) {
                Line line = lines.get(index);
                var fence = FENCE.matcher(source).region(line.from(), line.to());
                if (fence.matches() && validFenceInfo(fence.group(1), fence.end(1), line.to())) {
                    changed = true;
                    String delimiter = fence.group(1);
                    index++;
                    while (index < lines.size() && !closes(lines.get(index), delimiter)) {
                        Line code = lines.get(index++);
                        beginLine(code.from());
                        add(code.from(), code.to(), MONO | CODE, null);
                    }
                    if (index < lines.size()) index++;
                    continue;
                }
                List<Line> cells = cells(line);
                if (cells.size() >= 2 && index + 1 < lines.size() && divider(lines.get(index + 1), cells.size())) {
                    index = table(index, cells);
                    continue;
                }
                beginLine(line.from());
                int start = line.from(), style = 0;
                int quote = start;
                while (quote < line.to() && quote - start < 3 && source.charAt(quote) == ' ') quote++;
                while (quote < line.to() && source.charAt(quote) == '>') {
                    insert(quote, "│ ", 0);
                    start = ++quote;
                    if (quote < line.to() && source.charAt(quote) == ' ') start = ++quote;
                }
                var heading = HEADING.matcher(source).region(start, line.to());
                if (heading.lookingAt()) {
                    changed = true;
                    start = heading.end();
                    style |= BOLD;
                    int end = line.to();
                    while (end > start && Character.isWhitespace(source.charAt(end - 1))) end--;
                    int hashes = end;
                    while (hashes > start && source.charAt(hashes - 1) == '#') hashes--;
                    if (hashes < end && hashes > start && Character.isWhitespace(source.charAt(hashes - 1))) {
                        while (hashes > start && Character.isWhitespace(source.charAt(hashes - 1))) hashes--;
                        end = hashes;
                    }
                    inline(pieces, start, end, style, null, true);
                } else {
                    var list = LIST.matcher(source).region(start, line.to());
                    if (list.lookingAt()) {
                        String indent = list.group(1).replace(' ', '\u00A0').replace("\t", "\u00A0\u00A0\u00A0\u00A0");
                        String marker = list.group(2);
                        insert(start, indent + (marker.length() == 1 ? "•" : marker) + " ", 0);
                        start = list.end();
                    }
                    inline(pieces, start, line.to(), style, null, true);
                }
                index++;
            }
        }

        private boolean validFenceInfo(String delimiter, int offset, int end) {
            int tick = source.indexOf('`', offset);
            return delimiter.charAt(0) == '~' || tick < 0 || tick >= end;
        }

        private boolean closes(Line line, String fence) {
            int i = line.from();
            while (i < line.to() && i - line.from() < 3 && source.charAt(i) == ' ') i++;
            int start = i;
            while (i < line.to() && source.charAt(i) == fence.charAt(0)) i++;
            if (i - start < fence.length()) return false;
            while (i < line.to() && Character.isWhitespace(source.charAt(i))) i++;
            return i == line.to();
        }

        private boolean divider(Line line, int columns) {
            var cells = cells(line);
            if (cells.size() != columns) return false;
            for (var cell : cells) if (!DIVIDER.matcher(source).region(cell.from(), cell.to()).matches()) return false;
            return true;
        }

        private List<Line> cells(Line line) {
            var result = new ArrayList<Line>();
            Line trimmed = trim(line.from(), line.to());
            int start = trimmed.from();
            int ticks = 0, pipes = 0;
            for (int i = start; i < trimmed.to(); i++) {
                char c = source.charAt(i);
                if (c == '\\' && i + 1 < trimmed.to() && ESCAPABLE.indexOf(source.charAt(i + 1)) >= 0) {
                    i++;
                } else if (c == '`') {
                    int run = runEnd(i, trimmed.to(), c) - i;
                    if (ticks == 0) ticks = run;
                    else if (ticks == run) ticks = 0;
                    i += run - 1;
                } else if (c == '|' && ticks == 0) {
                    if (i != trimmed.from()) result.add(trim(start, i));
                    start = i + 1;
                    pipes++;
                }
            }
            if (pipes == 0) return List.of();
            if (start < trimmed.to()) result.add(trim(start, trimmed.to()));
            return result;
        }

        private Line trim(int start, int end) {
            while (start < end && Character.isWhitespace(source.charAt(start))) start++;
            while (end > start && Character.isWhitespace(source.charAt(end - 1))) end--;
            return new Line(start, end);
        }

        private int table(int first, List<Line> header) {
            changed = true;
            var rows = new ArrayList<Table>();
            rows.add(new Table(header, first));
            int next = first + 2, cols = header.size();
            while (next < lines.size()) {
                var row = cells(lines.get(next));
                if (row.size() != cols) break;
                rows.add(new Table(row, next++));
            }
            var cellPieces = new ArrayList<List<List<Piece>>>(rows.size());
            int[] widths = new int[cols];
            for (var row : rows) {
                var columns = new ArrayList<List<Piece>>(cols);
                for (int col = 0; col < cols; col++) {
                    var cell = row.cells().get(col);
                    var parts = new ArrayList<Piece>();
                    inline(parts, cell.from(), cell.to(), MONO, null, true);
                    widths[col] = Math.max(widths[col], columns(parts));
                    columns.add(parts);
                }
                cellPieces.add(columns);
            }
            // Extremely uneven cells would expand quadratically if padded to the widest row.
            long sourceLength = lines.get(next - 1).to() - lines.get(first).from();
            long gridWidth = java.util.Arrays.stream(widths).asLongStream().sum();
            boolean align = gridWidth * rows.size() <= 4 * sourceLength;
            for (int i = 0; i < rows.size(); i++) {
                var row = rows.get(i);
                beginLine(lines.get(row.line()).from());
                insert(lines.get(row.line()).from(), "│ ", MONO);
                for (int col = 0; col < cols; col++) {
                    var cell = row.cells().get(col);
                    var parts = cellPieces.get(i).get(col);
                    pieces.addAll(parts);
                    String padding = align ? " ".repeat(widths[col] - columns(parts)) : "";
                    insert(cell.to(), padding + (col + 1 == cols ? " │" : " │ "), MONO);
                }
                if (i == 0) {
                    int divider = lines.get(first + 1).from();
                    beginLine(divider);
                    insert(divider, "├", MONO);
                    for (int col = 0; col < cols; col++) {
                        insert(divider, "─".repeat(align ? widths[col] + 2 : 3) + (col + 1 == cols ? "┤" : "┼"), MONO);
                    }
                }
            }
            return next;
        }

        private int columns(List<Piece> parts) {
            int result = 0;
            for (var part : parts) {
                String text = part.text(source);
                for (int at = 0; at < text.length();) {
                    int cp = text.codePointAt(at);
                    var script = Character.UnicodeScript.of(cp);
                    result += switch (script) {
                        case HAN, HANGUL, HIRAGANA, KATAKANA -> 2;
                        default -> Character.getType(cp) == Character.NON_SPACING_MARK ? 0 : 1;
                    };
                    at += Character.charCount(cp);
                }
            }
            return result;
        }

        private void beginLine(int index) {
            if (!firstLine) pieces.add(new Piece(index, index, "\n", 0, null));
            firstLine = false;
        }

        private void add(int from, int to, int style, URI url) {
            if (from < to) pieces.add(new Piece(from, to, null, style, url));
        }

        private void insert(int at, String value, int style) {
            if (value.isEmpty()) return;
            changed = true;
            pieces.add(new Piece(at, at, value, style, null));
        }

        private void inline(List<Piece> out, int start, int end, int style, URI url, boolean allowLinks) {
            var tokens = new ArrayList<Token>();
            java.util.Map<Integer, Integer> tickClosers = null;
            var stack = new ArrayList<Marker>();
            int plain = start;
            for (int i = start; i < end;) {
                char ch = source.charAt(i);
                if (ch == '\\' && i + 1 < end && ESCAPABLE.indexOf(source.charAt(i + 1)) >= 0) {
                    emit(tokens, plain, i);
                    emit(tokens, i + 1, i + 2);
                    changed = true;
                    plain = i += 2;
                } else if (ch == '`') {
                    int openEnd = runEnd(i, end, ch);
                    if (tickClosers == null) tickClosers = closingTicks(start, end);
                    int close = tickClosers.getOrDefault(i, -1);
                    if (close >= 0) {
                        emit(tokens, plain, i);
                        tokens.add(new Piece(openEnd, close, null, MONO | CODE, null));
                        changed = true;
                        int markerLength = openEnd - i;
                        plain = i = close + markerLength;
                    } else {
                        i = openEnd;
                    }
                } else if (ch == '[' && allowLinks) {
                    var link = link(i, end);
                    if (link != null && link.url() != null && links.accepts(i, link.end())) {
                        emit(tokens, plain, i);
                        tokens.add(new InlineLink(i + 1, link.labelEnd(), link.url()));
                        changed = true;
                        plain = i = link.end();
                    } else {
                        i = link == null ? i + 1 : link.end();
                    }
                } else if (ch == '*' || ch == '_') {
                    int run = runEnd(i, end, ch);
                    boolean opens = run < end && !Character.isWhitespace(source.charAt(run));
                    boolean closes = i > start && !Character.isWhitespace(source.charAt(i - 1));
                    if (ch == '_' && opens && closes && Character.isLetterOrDigit(source.charAt(i - 1))
                            && Character.isLetterOrDigit(source.charAt(run))) opens = closes = false;
                    emit(tokens, plain, i);
                    var marker = new Marker(i, run, ch);
                    if (closes) pair(stack, marker);
                    if (opens && marker.remaining() > 0) stack.add(marker);
                    tokens.add(marker);
                    plain = i = run;
                } else {
                    i++;
                }
            }
            emit(tokens, plain, end);
            int bold = 0, italic = 0;
            for (var token : tokens) {
                if (token instanceof Marker m) {
                    bold -= m.closeBold;
                    italic -= m.closeItalic;
                    int active = style | (bold > 0 ? BOLD : 0) | (italic > 0 ? ITALIC : 0);
                    if (m.remaining() > 0) out.add(new Piece(m.start + m.closed, m.end - m.opened, null, active, url));
                    bold += m.openBold;
                    italic += m.openItalic;
                } else {
                    int active = style | (bold > 0 ? BOLD : 0) | (italic > 0 ? ITALIC : 0);
                    if (token instanceof InlineLink link) {
                        inline(out, link.start(), link.end(), active, link.uri(), false);
                    } else {
                        var piece = (Piece) token;
                        out.add(new Piece(piece.from(), piece.to(), null, active | piece.style(), url));
                    }
                }
            }
        }

        private void pair(List<Marker> stack, Marker closing) {
            while (!stack.isEmpty() && closing.remaining() > 0) {
                Marker opening = stack.get(stack.size() - 1);
                if (opening.mark != closing.mark) break;
                if (opening.remaining() >= 2 && closing.remaining() >= 2) {
                    opening.openBold++;
                    closing.closeBold++;
                    opening.opened += 2;
                    closing.closed += 2;
                } else {
                    opening.openItalic++;
                    closing.closeItalic++;
                    opening.opened++;
                    closing.closed++;
                }
                changed = true;
                if (opening.remaining() == 0) stack.remove(stack.size() - 1);
            }
        }

        private int runEnd(int from, int end, char marker) {
            int i = from;
            while (i < end && source.charAt(i) == marker) i++;
            return i;
        }

        private java.util.Map<Integer, Integer> closingTicks(int start, int end) {
            var nextByLength = new java.util.HashMap<Integer, Integer>();
            var closers = new java.util.HashMap<Integer, Integer>();
            for (int i = end - 1; i >= start;) {
                if (source.charAt(i) != '`') {
                    i--;
                    continue;
                }
                int runEnd = i + 1;
                while (i >= start && source.charAt(i) == '`') i--;
                int runStart = i + 1;
                var next = nextByLength.put(runEnd - runStart, runStart);
                if (next != null) closers.put(runStart, next);
            }
            return closers;
        }

        private Link link(int start, int end) {
            int label = start + 1;
            while (label < end && source.charAt(label) != ']' && source.charAt(label) != '[') {
                if (source.charAt(label) == '\\' && label + 1 < end) label++;
                label++;
            }
            if (label == start + 1 || label + 2 >= end || source.charAt(label) != ']' || source.charAt(label + 1) != '(') return null;
            int uriStart = label + 2, depth = 0;
            for (int i = uriStart; i < end; i++) {
                char c = source.charAt(i);
                if (Character.isWhitespace(c) || c == '[') return null;
                if (c == '(') depth++;
                if (c == ')' && depth-- == 0) {
                    return new Link(label, i + 1, safeUrl(source.substring(uriStart, i)));
                }
            }
            return null;
        }
    }

    private record InlineLink(int start, int end, URI uri) implements Token {}

    private static void emit(List<Token> tokens, int start, int end) {
        if (start < end) tokens.add(new Piece(start, end, null, 0, null));
    }

    private static final class Marker implements Token {
        final int start, end;
        final char mark;
        int opened, closed, openBold, openItalic, closeBold, closeItalic;

        Marker(int start, int end, char mark) {
            this.start = start;
            this.end = end;
            this.mark = mark;
        }

        int remaining() { return end - start - opened - closed; }
    }

    private static URI safeUrl(String value) {
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if (("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && uri.getRawUserInfo() == null) return uri;
        } catch (IllegalArgumentException invalid) {
            // Invalid Markdown destinations stay literal.
        }
        return null;
    }
}
