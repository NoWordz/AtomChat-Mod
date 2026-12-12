package com.atom.chat.config;

import com.atom.chat.AtomChat;
import com.atom.chat.config.AtomChatConfig.ConfigSnapshot;
import com.atom.chat.diagnostics.AtomChatLog;
import com.atom.chat.platform.Platform;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Executor;

/** The disk reader builds candidates off-thread. Only the client installs them or commits edits. */
final class ClientConfigSync {
    private static final Gson JSON = new Gson();
    private record Revision(String settings, String personal, JsonObject values) {
        boolean matches(ConfigSnapshot main, ConfigSnapshot data) {
            return Objects.equals(settings, main.text()) && Objects.equals(personal, data.text());
        }
    }

    private static volatile Revision current;
    private static final java.util.concurrent.atomic.AtomicLong publication = new java.util.concurrent.atomic.AtomicLong();
    private static final JsonObject DEFAULTS = values(AtomChatConfig.DEFAULT);
    private static volatile boolean running;
    private static final Set<String> editedExternally = new HashSet<>();
    private static boolean editing;
    private record Draft(JsonObject values, java.util.function.BooleanSupplier retry) {}
    private static Draft pending;
    private static boolean prompt;
    private static AtomChatConfig afterPreview;
    private static Revision afterPreviewRevision;

    private ClientConfigSync() {}

    static void start() {
        AtomChatConfig config = AtomChatConfig.get();
        running = true;
        try {
            var main = settings();
            var personal = PersonalDataStore.snapshot();
            current = new Revision(main.text(), personal.text(), values(config));
        } catch (IOException | RuntimeException failure) {
            current = new Revision(null, null, values(config));
            report(failure);
        }
    }

    static void stop() {
        publication.incrementAndGet();
        running = false;
        current = null;
        editing = prompt = false;
        pending = null;
        afterPreview = null;
        afterPreviewRevision = null;
        editedExternally.clear();
    }

    static boolean active() { return running; }

    private static ConfigSnapshot settings() throws IOException {
        return ConfigSnapshot.read(Platform.configDir().resolve("atomchat/atomchat-client.json"));
    }

    private static JsonObject values(AtomChatConfig config) {
        return JSON.toJsonTree(config).getAsJsonObject();
    }

    private static void report(Exception failure) {
        AtomChat.LOGGER.warn(AtomChatLog.message("config",
                "External configuration is not ready, keeping the last valid settings"), failure);
    }

    static void refresh(Executor client) {
        long ticket = publication.get();
        Revision before = current;
        if (before == null) return;
        try {
            ConfigSnapshot main = settings();
            ConfigSnapshot data = PersonalDataStore.snapshot();
            if (before.matches(main, data)) {
                // An editor may undo an edit before the main thread installs it.
                publication.compareAndSet(ticket, ticket + 1);
                return;
            }
            AtomChatConfig next = AtomChatConfig.readExternal(main, data);
            Revision revision = new Revision(main.text(), data.text(), values(next));
            if (!publication.compareAndSet(ticket, ticket + 1)) return;
            client.execute(() -> {
                if (ticket + 1 != publication.get()) return;
                if (ConfigPreviewTransaction.active()) {
                    afterPreview = next;
                    afterPreviewRevision = revision;
                } else install(next, revision);
            });
        } catch (IOException | RuntimeException failure) {
            report(failure);
        }
    }

    // Gson's normal migration reader accepts coercions such as "bad" -> false.
    // A running instance must not silently replace valid settings with those values.
    static void validate(ConfigSnapshot snapshot) throws IOException {
        var reader = new com.google.gson.stream.JsonReader(new java.io.StringReader(snapshot.text()));
        JSON.getAdapter(com.google.gson.JsonElement.class).read(reader);
        if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT)
            throw new IOException("Trailing data in " + snapshot.path());
        for (var entry : snapshot.original().entrySet()) {
            var expected = DEFAULTS.get(entry.getKey());
            if (expected == null) continue; // optional legacy settings and fields added by newer versions
            var value = entry.getValue();
            boolean valid;
            if (expected.isJsonArray()) {
                valid = value.isJsonArray();
                if (valid) for (var item : value.getAsJsonArray()) {
                    if (!item.isJsonPrimitive() || !item.getAsJsonPrimitive().isString()) {
                        valid = false;
                        break;
                    }
                }
            } else if (expected.isJsonPrimitive() && value.isJsonPrimitive()) {
                var type = expected.getAsJsonPrimitive();
                var actual = value.getAsJsonPrimitive();
                valid = type.isString() ? actual.isString() : type.isBoolean() ? actual.isBoolean()
                        : actual.isNumber() && Float.isFinite(actual.getAsFloat());
            } else valid = expected.isJsonObject() && value.isJsonObject();
            if (!valid) throw new IOException("Invalid field " + entry.getKey() + " in " + snapshot.path());
        }
    }

    static void editing(boolean active) {
        editing = active;
        if (!editing) editedExternally.clear();
        if (afterPreview != null && !ConfigPreviewTransaction.active()) {
            install(afterPreview, afterPreviewRevision);
            afterPreview = null;
            afterPreviewRevision = null;
        }
    }

    private static JsonObject changes(JsonObject original, JsonObject next) {
        JsonObject delta = new JsonObject();
        var keys = new HashSet<>(original.keySet());
        keys.addAll(next.keySet());
        for (String key : keys) {
            if (!Objects.equals(original.get(key), next.get(key))) delta.add(key, next.get(key));
        }
        return delta;
    }

    private static AtomChatConfig overlay(JsonObject base, JsonObject delta) {
        JsonObject result = base.deepCopy();
        delta.entrySet().forEach(entry -> result.add(entry.getKey(), entry.getValue()));
        return JSON.fromJson(result, AtomChatConfig.class);
    }

    private static void install(AtomChatConfig next, Revision revision) {
        JsonObject previous = current.values();
        JsonObject local = changes(previous, values(AtomChatConfig.get()));
        JsonObject external = changes(previous, revision.values());
        if (editing) editedExternally.addAll(external.keySet());
        // Never persist the contents of an unrelated editor when another field changes.
        if (editing && local.size() != 0) next = overlay(revision.values(), local);
        current = revision;
        // Editors keep a reference to the live instance for their entire lifetime.
        copyValues(next, AtomChatConfig.get());
        if (pending != null) prompt = true;
    }

    static boolean allowSave(AtomChatConfig config, ConfigSnapshot main, ConfigSnapshot data,
                             java.util.function.BooleanSupplier retry) {
        Revision base = current;
        if (base == null) return false;
        boolean stale = !base.matches(main, data) || main.text() == null || data.text() == null;
        if (!stale && editedExternally.isEmpty()) return true;
        JsonObject draft = changes(base.values(), values(config));
        if (stale) {
            try {
                var next = AtomChatConfig.readExternal(main, data);
                var revision = new Revision(main.text(), data.text(), values(next));
                var external = changes(base.values(), revision.values());
                editedExternally.addAll(external.keySet());
                current = revision;
                if (draft.keySet().stream().noneMatch(editedExternally::contains)) {
                    copyValues(overlay(revision.values(), draft), config);
                    return true;
                }
            } catch (IOException | RuntimeException failure) {
                report(failure);
                if (draft.size() != 0) pending = new Draft(draft, retry);
                return false;
            }
        }
        if (draft.keySet().stream().noneMatch(editedExternally::contains)) return true;
        pending = new Draft(draft, retry);
        prompt = true;
        AtomChatConfig.publishExternal(JSON.fromJson(current.values(), AtomChatConfig.class));
        return false;
    }

    static void copyValues(AtomChatConfig from, AtomChatConfig to) {
        for (var field : AtomChatConfig.class.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
            try { field.set(to, field.get(from)); }
            catch (IllegalAccessException failure) { throw new IllegalStateException(failure); }
        }
    }

    static void saved(AtomChatConfig config, String main, String data) {
        if (!running) return;
        current = new Revision(main, data, values(config));
        publication.incrementAndGet();
        afterPreview = null;
        afterPreviewRevision = null;
    }

    static boolean handlePhraseEdit(List<String> original, int index, String draft) {
        if (!running || original == null || index < 0 || index >= original.size()) return false;
        var phrases = AtomChatConfig.get().quickPhrases;
        if (original.equals(phrases)) {
            // Even before a watch event arrives, the save can discover an external edit.
            // Carry the row-level retry through that path too.
            savePhrase(original, index, draft);
        } else {
            pending = new Draft(null, () -> savePhrase(original, index, draft));
            prompt = true;
        }
        return true;
    }

    private static boolean savePhrase(List<String> original, int index, String draft) {
        var replacement = new java.util.ArrayList<>(AtomChatConfig.get().quickPhrases);
        String previous = original.get(index);
        int moved = replacement.indexOf(previous);
        boolean unique = moved >= 0 && replacement.lastIndexOf(previous) == moved
                && original.indexOf(previous) == index && original.lastIndexOf(previous) == index;
        if (unique || original.equals(replacement)) {
            replacement.set(unique ? moved : index, draft);
        } else {
            // An ambiguous or removed row must not overwrite a neighbour at its former index.
            if (replacement.size() >= AtomChatConfig.MAX_QUICK_PHRASES) return false;
            replacement.add(Math.min(index, replacement.size()), draft);
        }
        var candidate = JSON.fromJson(current.values(), AtomChatConfig.class);
        candidate.quickPhrases = replacement;
        if (!AtomChatConfig.saveWithConflictRetry(candidate, () -> savePhrase(original, index, draft))) return false;
        copyValues(candidate, AtomChatConfig.get());
        return true;
    }

    /** A preview may have been displayed over a more recent change to the same field. */
    static void cancelPreview(AtomChatConfig config) {
        if (!running || current == null || editedExternally.isEmpty()) return;
        JsonObject restore = new JsonObject();
        for (String key : editedExternally) restore.add(key, current.values().get(key));
        copyValues(overlay(values(config), restore), config);
        editedExternally.clear();
    }

    static boolean takePrompt() {
        if (!prompt) return false;
        prompt = false;
        return true;
    }

    static void discardDraft() {
        pending = null;
        prompt = false;
        editedExternally.clear();
    }

    static boolean overwrite() {
        if (pending == null) return false;
        var choice = pending;
        editedExternally.clear();
        if (choice.retry() != null) {
            if (!choice.retry().getAsBoolean()) return false;
        } else {
            AtomChatConfig candidate = overlay(current.values(), choice.values());
            if (!AtomChatConfig.saveChecked(candidate)) return false;
            copyValues(candidate, AtomChatConfig.get());
        }
        discardDraft();
        return true;
    }
}
