package com.atom.chat.text;

import com.atom.chat.chat.ImageCode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * Rewrites vanilla ChatHud messages into compact placeholders.
 *
 * <p>Two rewrites exist:
 * <ul>
 *   <li>Image codes become a localized green {@code [图片]}/{@code [Image]} so
 *       the vanilla chat does not show a long raw URL. The grammar comes from
 *       {@link ImageCode}, the same one the panel uses — the two used to
 *       disagree, and a message the panel could not recognise as an image was
 *       still an image here (and printed its raw code in the panel).</li>
 *   <li>Quote replies whose visible text starts with {@code 「引用...」} become
 *       {@code [引用]}/{@code [Quote]} after the sender prefix, matching the
 *       e33chat banner convention.</li>
 * </ul>
 *
 * <p>Both rewrites splice original styled runs back together, so sender colors,
 * decorations and the surrounding text style survive.
 */
public final class ChatTextRewriter {
    private static final Style IMAGE_GREEN = Style.EMPTY.withColor(0x55FF55);
    private static final Style QUOTE_BLUE = Style.EMPTY.withColor(0x4A90E2);

    private record Replacement(int start, int end, String langKey, Style style) {
    }

    private ChatTextRewriter() {
    }

    /**
     * Returns a rewritten copy of {@code message}, or {@code null} when no image
     * code or quote prefix is present.
     */
    public static Component rewrite(Component message) {
        if (message == null) {
            return null;
        }
        RichText rich = RichText.of(message);
        String full = rich.getString();
        List<Replacement> replacements = findReplacements(full);
        if (replacements.isEmpty()) {
            return null;
        }
        replacements.sort(Comparator.comparingInt(Replacement::start));

        MutableComponent out = Component.literal("");
        int pos = 0;
        for (Replacement replacement : replacements) {
            if (replacement.start() < pos) {
                continue; // overlapping (e.g. image code inside a removed quote)
            }
            if (replacement.start() > pos) {
                out.append(rich.slice(pos, replacement.start()).toText());
            }
            out.append(Component.translatable(replacement.langKey()).setStyle(replacement.style()));
            pos = replacement.end();
        }
        if (pos < full.length()) {
            out.append(rich.slice(pos, full.length()).toText());
        }
        return out;
    }

    /**
     * Rewrites vanilla private-message system lines to the e33chat-style
     * {@code <sender>[私聊] body} format. Returns null when the message is not a
     * vanilla /msg line.
     *
     * @param ownName real profile name used as the sender for outgoing echoes
     */
    public static Component rewritePrivate(Component message, String ownName) {
        if (!(message.getContents() instanceof TranslatableContents tc)) {
            return null;
        }
        String key = tc.getKey();
        Object[] args = tc.getArgs();
        Component name;
        Component content;
        if (key.equals("commands.message.display.incoming") && args.length >= 2) {
            name = asText(args[0]);
            content = asText(args[1]);
        } else if (key.equals("commands.message.display.outgoing") && args.length >= 2) {
            name = ownName == null || ownName.isBlank() ? Component.literal("") : Component.literal(ownName);
            content = asText(args[1]);
        } else {
            return null;
        }
        MutableComponent out = Component.literal("<");
        out.append(name);
        out.append(">");
        out.append(Component.translatable("atomchat.banner.whisper")
                .setStyle(Style.EMPTY.withColor(0xFF55FF)));
        out.append(" ");
        out.append(content);
        return out;
    }

    private static Component asText(Object arg) {
        return arg instanceof Component text ? text : Component.literal(String.valueOf(arg));
    }

    private static List<Replacement> findReplacements(String full) {
        List<Replacement> out = new ArrayList<>();
        for (int[] range : ImageCode.ranges(full)) {
            out.add(new Replacement(range[0], range[1], "atomchat.hud.image", IMAGE_GREEN));
        }
        Replacement quote = quoteReplacement(full);
        if (quote != null) {
            out.add(quote);
        }
        return out;
    }

    private static Replacement quoteReplacement(String full) {
        int quote = full.indexOf("「引用");
        while (quote >= 0) {
            if (isQuotePrefix(full, quote)) {
                int close = full.indexOf('」', quote);
                if (close > quote) {
                    return new Replacement(quote, close + 1,
                            "atomchat.hud.quote", QUOTE_BLUE);
                }
            }
            quote = full.indexOf("「引用", quote + 1);
        }
        return null;
    }

    /**
     * Only the first visible content marker counts as a quote reply. A message
     * body that merely mentions {@code 「引用} mid-sentence is not rewritten.
     */
    private static boolean isQuotePrefix(String full, int quote) {
        if (quote == 0) {
            return true;
        }
        String before = full.substring(0, quote);
        // Public vanilla lines start "<name> 「引用..."; private rewrites start
        // "<name>[Whisper] 「引用..." — both should become [Quote]/[引用].
        return before.endsWith("> ") || before.endsWith(">")
                || before.endsWith("] ") || before.endsWith("]");
    }
}
