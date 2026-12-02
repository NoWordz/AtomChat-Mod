package com.atom.chat.api.ui;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Ordered text contributions to page titles and tutorial copy. */
public final class TextUi {
    public static final String ORIGINAL = "atomchat:text/original";
    public enum Surface { HEADER, TUTORIAL_TITLE, TUTORIAL_BODY }
    public sealed interface Part permits Original, Localized {}
    public enum Original implements Part { KEEP }
    public record Localized(String key) implements Part {
        public Localized { Objects.requireNonNull(key); }
    }

    private record Scope(Surface surface, String route) {}
    private static final Map<Scope, UiContributions<Part>> SLOTS = new ConcurrentHashMap<>();
    private static final List<UiContributions.Entry<Part>> DEFAULTS =
            List.of(new UiContributions.Entry<>(ORIGINAL, Original.KEEP));

    private TextUi() {}

    public static UiContributions<Part> parts(Surface surface, String route) {
        new UiContributions.Entry<>(route, Original.KEEP);
        return SLOTS.computeIfAbsent(new Scope(Objects.requireNonNull(surface), route),
                ignored -> new UiContributions<>());
    }

    public static String resolve(Surface surface, String route, String original,
                                 Function<String, String> translate) {
        if (SLOTS.isEmpty()) return original;
        var edits = SLOTS.get(new Scope(surface, route));
        if (edits == null || !edits.hasEdits()) return original;
        return edits.resolve(DEFAULTS).stream().map(entry -> {
            if (entry.value() instanceof Localized localized) return translate.apply(localized.key());
            return entry.id().equals(ORIGINAL) ? original : "";
        }).filter(text -> text != null && !text.isBlank())
                .collect(Collectors.joining(surface == Surface.TUTORIAL_BODY ? "\n" : " "));
    }
}
