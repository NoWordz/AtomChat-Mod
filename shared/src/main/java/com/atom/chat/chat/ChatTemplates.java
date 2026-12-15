package com.atom.chat.chat;

import com.atom.chat.diagnostics.AtomChatLog;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.regex.Pattern;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/** Client configuration adapter. Canonical and legacy forms share the literal matcher. */
public final class ChatTemplates {
    private ChatTemplates() {}

    private static final Logger LOG = Logger.getLogger(ChatTemplates.class.getName());
    private static final Set<String> warned = ConcurrentHashMap.newKeySet();

    public record TemplateMatch(String playerName, String displayLabel, String content) {}

    public static final List<String> PRESET_EXAMPLES = List.of(
            "<{name}> {content}",
            "<{display_name}> {content}",
            "[{prefix}] {name} » {content}",
            "{display_name} >> {content}",
            "{prefix}{name}{suffix}: {content}",
            "{content} < {name}");

    public static TemplateParser.Preview matchConfigured(String visible, List<MessageTemplate> server,
                                                          List<String> publicFormats, List<String> privateFormats,
                                                          Collection<String> knownNames) {
        return matchConfigured(visible, server, publicFormats, privateFormats, knownNames, Set.of());
    }

    static TemplateParser.Preview matchConfigured(String visible, List<MessageTemplate> server,
                                                   List<String> publicFormats, List<String> privateFormats,
                                                   Collection<String> knownNames, Set<TemplateParser.Span> standaloneSegments) {
        return matchConfigured(visible, server, publicFormats, privateFormats, List.of(), knownNames, standaloneSegments, false);
    }

    public static TemplateParser.Preview matchConfigured(String visible, List<MessageTemplate> server,
                                                          List<String> publicFormats, List<String> privateFormats,
                                                          List<String> outgoingFormats, Collection<String> knownNames) {
        return matchConfigured(visible, server, publicFormats, privateFormats, outgoingFormats, knownNames, Set.of(), false);
    }

    static TemplateParser.Preview matchConfigured(String visible, List<MessageTemplate> server,
                                                   List<String> publicFormats, List<String> privateFormats,
                                                   List<String> outgoingFormats, Collection<String> knownNames,
                                                   Set<TemplateParser.Span> standaloneSegments,
                                                   boolean hasPrivateRoleValidation) {
        var found = TemplateParser.match(server, visible, standaloneSegments, hasPrivateRoleValidation);
        found = TemplateParser.combine(found, matchRules(visible, publicFormats, knownNames, MessageTemplate.Kind.PUBLIC,
                standaloneSegments, false));
        found = TemplateParser.combine(found, matchRules(visible, privateFormats, knownNames, MessageTemplate.Kind.INCOMING,
                standaloneSegments, hasPrivateRoleValidation));
        return TemplateParser.combine(found, matchRules(visible, outgoingFormats, knownNames, MessageTemplate.Kind.OUTGOING,
                standaloneSegments, hasPrivateRoleValidation));
    }

    // Only balanced decorations may precede the verified recipient. In particular
    // "Bob] for " followed by a mention of the local player is not a recipient.
    private static final Pattern TARGET_DECORATION = Pattern.compile(
            "\\s*(?:\\[[\\p{L}\\p{N} _%.-]{1,32}]|「[\\p{L}\\p{N} _%.-]{1,32}」|《[\\p{L}\\p{N} _%.-]{1,32}》)\\s*");

    static int targetNameStart(String target) {
        var decoration = TARGET_DECORATION.matcher(target);
        int offset = 0;
        while (decoration.region(offset, target.length()).lookingAt()) offset = decoration.end();
        return offset;
    }

    /** A text-only preview cannot distinguish two identical private layouts. Runtime
     * can do so if both actor slots have independently verified, distinct UUIDs. */
    static TemplateParser.Preview resolvePrivateDirection(TemplateParser.Preview ambiguous, String text,
            List<MessageTemplate> server, List<String> publicFormats, List<String> received, List<String> sent,
            Collection<String> names, Set<TemplateParser.Span> segments, UUID local,
            BiFunction<TemplateParser.Match, String, ComponentIdentity.Identity> identity) {
        if (local == null || !"rule_conflict".equals(ambiguous.error())) return ambiguous;
        var publicMatch = matchDirection(text, server, publicFormats, names, segments, MessageTemplate.Kind.PUBLIC);
        if (publicMatch.state() != TemplateParser.State.NO_MATCH) return ambiguous;
        var in = matchDirection(text, server, received, names, segments, MessageTemplate.Kind.INCOMING);
        var out = matchDirection(text, server, sent, names, segments, MessageTemplate.Kind.OUTGOING);
        if (in.state() != TemplateParser.State.MATCH || out.state() != TemplateParser.State.MATCH
                || !in.match().spans().equals(out.match().spans())
                || !in.match().fields().equals(out.match().fields())) return ambiguous;
        var match = in.match();
        var author = identity.apply(match, "sender");
        if (!verified(author)) author = identity.apply(match, "display");
        // The selected direction still goes through the normal checks for
        // contradictions between the account, display name and declared UUID.
        var target = identity.apply(match, "target");
        if (!verified(author) || !verified(target) || author.uuid().equals(target.uuid())) return ambiguous;
        if (local.equals(author.uuid())) return out;
        return local.equals(target.uuid()) ? in : ambiguous;
    }

    private static boolean verified(ComponentIdentity.Identity identity) {
        return identity != null && !identity.conflict() && identity.uuid() != null
                && identity.account() != null && identity.evidence().confirmsIdentity();
    }

    private static TemplateParser.Preview matchDirection(String text, List<MessageTemplate> server, List<String> formats,
            Collection<String> names, Set<TemplateParser.Span> segments, MessageTemplate.Kind kind) {
        boolean checkRecipient = kind != MessageTemplate.Kind.PUBLIC;
        var rules = server.stream().filter(rule -> rule.kind() == kind).toList();
        return TemplateParser.combine(TemplateParser.match(rules, text, segments, checkRecipient),
                matchRules(text, formats, names, kind, segments, checkRecipient));
    }

    static TemplateParser.Preview matchRules(String line, List<String> formats, Collection<String> knownNames,
                                             MessageTemplate.Kind kind) {
        return matchRules(line, formats, knownNames, kind, Set.of(), false);
    }

    private static TemplateParser.Preview matchRules(String line, List<String> formats, Collection<String> knownNames,
                                                      MessageTemplate.Kind kind, Set<TemplateParser.Span> standaloneSegments,
                                                      boolean hasPrivateRoleValidation) {
        var found = TemplateParser.result(TemplateParser.State.NO_MATCH, "");
        if (formats == null) return found;
        if (formats.size() > 64) {
            warn(kind + ": input_limit");
            return found;
        }
        var names = knownNames == null ? List.<String>of() : knownNames;
        for (int i = 0; i < formats.size(); i++) {
            var preview = TemplateParser.previewClient(formats.get(i), kind, line, names, standaloneSegments, hasPrivateRoleValidation);
            if (preview.state() == TemplateParser.State.INVALID) {
                warn(kind + "[" + i + "]: " + preview.error());
                continue;
            }
            found = TemplateParser.combine(found, preview);
            if (found.state() == TemplateParser.State.AMBIGUOUS) break;
        }
        return found;
    }

    private static void warn(String reason) {
        if (warned.add(reason)) {
            LOG.warning(AtomChatLog.message("capture", () -> "[atomchat] client template rejected (" + reason + ")"));
        }
    }

    public static Optional<TemplateMatch> match(String line, List<String> templates, Collection<String> knownNames) {
        return matchLine(line, templates, knownNames, MessageTemplate.Kind.PUBLIC);
    }

    public static Optional<TemplateMatch> matchWhisper(String line, List<String> templates, Collection<String> knownNames) {
        return matchLine(line, templates, knownNames, MessageTemplate.Kind.INCOMING);
    }

    private static Optional<TemplateMatch> matchLine(String line, List<String> templates, Collection<String> knownNames,
                                                     MessageTemplate.Kind kind) {
        if (line == null) return Optional.empty();
        var preview = matchRules(TemplateParser.visibleText(line), templates, knownNames, kind);
        if (preview.state() != TemplateParser.State.MATCH) return Optional.empty();
        var fields = preview.match().fields();
        String sender = fields.get("sender");
        String label = fields.get("display");
        if (label == null) {
            label = fields.getOrDefault("prefix", "").strip() + sender + fields.getOrDefault("suffix", "").strip();
        }
        return Optional.of(new TemplateMatch(sender, label, fields.get("message")));
    }
}
