package com.atom.chat.chat;

import com.atom.chat.chat.MessagePresentation.PlayerLine;
import com.atom.chat.text.RichText;
import java.util.*;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.HoverEvent.EntityTooltipInfo;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.world.entity.EntityTypes;

/** Extracts identity only from a bounded sender region, never from body buttons. */
public final class ComponentIdentity {
    private ComponentIdentity() {}
    private record Span(int start, int end, String account, UUID uuid) {}
    public record Inspection(SenderMeta meta, boolean conflict, int senderStart, int senderEnd, boolean authorOnly) {
        public Inspection(SenderMeta meta, boolean conflict) { this(meta, conflict, -1, -1, false); }
    }
    public record Identity(UUID uuid, String account, boolean conflict, IdentityEvidence evidence) {}
    public static SenderMeta detect(Component message) { return inspect(message).meta(); }
    private static final Inspection NONE = new Inspection(null, false);


    /** Client-added heads may come from heuristics, so keep them out of all role slots. */
    public static Component withoutDecorativeHeads(Component component) {
        return withoutDecorativeHeads(component, 0);
    }

    private static Component withoutDecorativeHeads(Component component, int depth) {
        if (depth >= 32) return component;
        MutableComponent replacement = null;
        if (component.getContents() instanceof ObjectContents object && object.contents() instanceof PlayerSprite) {
            replacement = Component.empty().setStyle(component.getStyle());
        } else if (component.getContents() instanceof TranslatableContents translation) {
            Object[] original = translation.getArgs();
            Object[] changed = null;
            for (int i = 0; i < original.length; i++) {
                if (!(original[i] instanceof Component argument)) continue;
                Component cleaned = withoutDecorativeHeads(argument, depth + 1);
                if (cleaned == argument) continue;
                if (changed == null) changed = original.clone();
                changed[i] = cleaned;
            }
            if (changed != null) {
                replacement = Component.translatableWithFallback(translation.getKey(), translation.getFallback(), changed)
                        .setStyle(component.getStyle());
            }
        }
        var children = component.getSiblings();
        for (int i = 0; i < children.size(); i++) {
            Component child = children.get(i);
            Component cleaned = withoutDecorativeHeads(child, depth + 1);
            if (replacement == null && cleaned != child) {
                replacement = component.plainCopy().setStyle(component.getStyle());
                children.subList(0, i).forEach(replacement::append);
            }
            if (replacement != null) replacement.append(cleaned);
        }
        return replacement == null ? component : replacement;
    }

    public static com.atom.chat.api.ui.EntityChat.Line entityAuthor(Component message) {
        String text = message.getString();
        if (text.length() > 32768) return null;
        var explicit = com.atom.chat.api.ui.EntityChat.resolve(message, text);
        if (explicit != null) return explicit;
        if (ChatClassifier.classifyByKey(message) == ChatClassifier.Route.SYSTEM) return null;
        int[] offset = {0};
        var result = message.visit((style, part) -> {
            int start = offset[0];
            offset[0] += part.length();
            var hover = style.getHoverEvent();
            var entity = hover instanceof HoverEvent.ShowEntity show ? show.entity() : null;
            if (entity != null && entity.type != EntityTypes.PLAYER && !part.isBlank() && part.length() <= 64
                    && text.substring(0, start).codePoints().allMatch(ComponentIdentity::isDecoration)) {
                var parsed = MessagePresentation.parseDecoratedPlayerLine(text, List.of(part));
                if (parsed.isPresent() && parsed.get().nameStart() == start
                        && parsed.get().nameEnd() == offset[0] && parsed.get().contentStart() > offset[0]) {
                    var speaker = new com.atom.chat.api.ui.EntityChat.Speaker(entity.uuid, entity.type.toString(), part);
                    return Optional.of(new com.atom.chat.api.ui.EntityChat.Line(speaker, text.substring(parsed.get().contentStart())));
                }
            }
            return Optional.<com.atom.chat.api.ui.EntityChat.Line>empty();
        }, Style.EMPTY);
        return result.orElse(null);
    }

    public static Inspection inspect(Component message) {
        if (message == null || ChatClassifier.classifyByKey(message) == ChatClassifier.Route.SYSTEM) return NONE;
        String text = message.getString();
        if (text.length() > 32768) return NONE;
        List<Span> spans = new ArrayList<>();
        Map<Integer, Integer> separators = new HashMap<>();
        int[] offset = {0};
        message.visit((style, part) -> {
            int start = offset[0];
            offset[0] += RichText.nativeRunText(style, part).length();
            if (style.getFont() instanceof FontDescription.PlayerSprite) return Optional.<Object>empty();
            String account = null; UUID uuid = null;
            var click = style.getClickEvent();
            if (click != null && click.action() == ClickEvent.Action.SUGGEST_COMMAND)
                account = commandAccount(com.atom.chat.platform.VanillaClickValue.get(click));
            var hover = style.getHoverEvent();
            var entity = hover instanceof HoverEvent.ShowEntity show ? show.entity() : null;
            if (entity != null && entity.type == EntityTypes.PLAYER) {
                uuid = entity.uuid;

            }
            if ((account != null || uuid != null) && !part.isBlank()) {
                spans.add(new Span(start, offset[0], account, uuid));
            } else if (click == null && hover == null && part.length() <= 16 && !part.isBlank()
                    && part.codePoints().allMatch(ComponentIdentity::isDecoration)) {
                separators.put(start, offset[0]);
            }
            return Optional.<Object>empty();
        }, Style.EMPTY);
        if (spans.isEmpty()) return NONE;
        Span first = spans.get(0);
        int end = first.end();
        for (int i = 1; i < spans.size(); i++) {
            Span next = spans.get(i);
            if (next.start() != end) break;
            end = next.end();
        }
        String visible = MessagePresentation.senderSpanLabel(text.substring(first.start(), end));
        if (visible.isEmpty() || visible.length() > 64) return NONE;
        int nameEnd = first.start() + visible.length();
        Integer separatorEnd = separators.get(end);
        boolean authorOnly = separatorEnd != null && separatorEnd < text.length() && first.uuid() != null
                && text.substring(0, first.start()).codePoints().allMatch(ComponentIdentity::isDecoration)
                && spans.stream().noneMatch(span -> span.start() == separatorEnd);
        int labelStart;
        int labelEnd;
        int contentStart;
        if (authorOnly) {
            labelStart = first.start();
            labelEnd = nameEnd;
            contentStart = separatorEnd;
        } else {
            var parsed = MessagePresentation.parseDecoratedPlayerLine(text, List.of(visible));
            if (parsed.isEmpty()) return NONE;
            PlayerLine line = parsed.get();
            if (line.nameStart() != first.start() || line.nameEnd() != nameEnd
                    || end > line.contentStart()
                    || MessagePresentation.isWhitespaceOnlyGap(text, line.nameEnd(), line.contentStart())) return NONE;
            labelStart = 0;
            labelEnd = line.labelEnd();
            contentStart = line.contentStart();
        }
        UUID id = null;
        String account = null;
        for (Span span : spans) {
            if (span.start() >= nameEnd) break;
            if ((account != null && span.account() != null && !span.account().equalsIgnoreCase(account))
                    || (id != null && span.uuid() != null && !id.equals(span.uuid()))) {
                return new Inspection(null, true);
            }
            if (account == null) account = span.account();
            if (id == null) id = span.uuid();
        }
        Identity identity = resolve(id, account, false);
        if (identity.conflict()) return new Inspection(null, true);

        Component label = slice(message, labelStart, labelEnd);
        Component body = slice(message, contentStart, text.length());
        return new Inspection(new SenderMeta(identity.uuid(), label.getString(), identity.account(), body.getString(),
                false, label, body).withEvidence(identity.evidence()), false, first.start(), nameEnd, authorOnly);
    }

    private static boolean isDecoration(int codePoint) {
        if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) return true;
        return switch (Character.getType(codePoint)) {
            case Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
                 Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
                 Character.OTHER_PUNCTUATION, Character.MATH_SYMBOL, Character.CURRENCY_SYMBOL,
                 Character.MODIFIER_SYMBOL, Character.OTHER_SYMBOL, Character.NON_SPACING_MARK -> true;
            default -> false;
        };
    }

    public static Identity resolveSender(Component label) {
        UUID[] uuid = {null}; String[] account = {null}; boolean[] conflict = {false};
        label.visit((style, text) -> {
            var click = style.getClickEvent();
            String command = click != null && click.action() == ClickEvent.Action.SUGGEST_COMMAND ? commandAccount(com.atom.chat.platform.VanillaClickValue.get(click)) : null;
            if (command != null) {
                if (account[0] != null && !account[0].equalsIgnoreCase(command)) conflict[0] = true;
                account[0] = command;
            }
            var hover = style.getHoverEvent();
            var entity = hover instanceof HoverEvent.ShowEntity show ? show.entity() : null;
            if (entity != null && entity.type == EntityTypes.PLAYER) {
                if (uuid[0] != null && !uuid[0].equals(entity.uuid)) conflict[0] = true;
                uuid[0] = entity.uuid;
            }
            return Optional.<Object>empty();
        }, Style.EMPTY);
        return resolve(uuid[0], account[0], conflict[0]);
    }

    private static Identity resolve(UUID wireUuid, String account, boolean conflict) {
        if (conflict) return new Identity(null, null, true, IdentityEvidence.CONFLICT);
        UUID knownUuid = ChatClassifier.resolveAccountUuid(account);
        String knownAccount = ChatClassifier.observedProfileName(wireUuid);
        // An exact historical lookup confirms the UUID despite older aliases.
        // An observed profile still constrains the account attached to that UUID.
        if (knownAccount == null && wireUuid != null && knownUuid == null) {
            knownAccount = SeenPlayers.profileName(wireUuid);
        }
        if ((wireUuid != null && knownUuid != null && !wireUuid.equals(knownUuid))
                || (account != null && knownAccount != null && !account.equalsIgnoreCase(knownAccount))) {
            return new Identity(null, null, true, IdentityEvidence.CONFLICT);
        }
        return new Identity(wireUuid != null ? wireUuid : knownUuid, account != null ? account : knownAccount,
                false, wireUuid != null ? IdentityEvidence.ENTITY : IdentityEvidence.CLICK);
    }

    private static String commandAccount(String command) {
        if (command == null) return null;
        String[] pieces = command.trim().split("\\s+");
        if (pieces.length != 2) return null; // Do not treat embedded message commands as identity.
        String verb = pieces[0].toLowerCase(Locale.ROOT);
        if (!Set.of("/tell", "/msg", "/w", "/whisper").contains(verb)) return null;
        return validAccount(pieces[1]) ? pieces[1] : null;
    }

    private static boolean validAccount(String value) {
        return value != null && value.matches("[A-Za-z0-9_]{1,16}");
    }

    /** Visible offsets use the same styled visitor as RichText; inherited events survive slicing. */
    public static Component slice(Component source, int from, int to) {
        var result = Component.literal("");
        int[] offset = {0};
        source.visit((style, part) -> {
            String text = RichText.nativeRunText(style, part);
            int start = offset[0]; offset[0] += text.length();
            int a = Math.max(from, start), b = Math.min(to, offset[0]);
            if (a < b) result.append(Component.literal(text.substring(a - start, b - start)).setStyle(style));
            return Optional.<Object>empty();
        }, Style.EMPTY);
        return result;
    }
}
