package com.atom.chat.chat;

import java.util.ArrayList;
import java.util.List;

public final class ChatStore {
    private static final ChatStore INSTANCE = new ChatStore();
    private final List<ChatMessage> messages = new ArrayList<>();
    /**
     * Immutable display projection of {@link #messages}, rebuilt on the first read after a
     * mutation. The list view asks for a snapshot every frame (twice, for the
     * conversation-list preview), and copying up to 500 references each time was
     * pure churn; a published snapshot makes the steady state allocation-free.
     */
    private List<ChatMessage> published;
    private List<ChatMessage> originals;
    private boolean publishedAntiSpam;
    /**
     * Bumped on every mutation. The message list keys its cached content height
     * on this, so a new or folded message re-measures while a plain repaint of
     * the same rows does not.
     */
    private static volatile long generation;
    private static volatile boolean publicActive;
    private static volatile int publicUnread;
    private static volatile int mentionUnread;

    public static ChatStore get() {
        return INSTANCE;
    }

    /**
     * Adds an original public/feed message. Returns true when its display folds into
     * the previous identical one by anti-spam (no new row, no new unread).
     */
    public synchronized boolean add(ChatMessage message) {
        if (message == null) {
            return false;
        }
        if(message.isDeleted()) return true;
        com.atom.chat.reaction.ReactionClient.bind(message);
        boolean folded = MessageMerge.antiSpamEnabled() && !messages.isEmpty()
                && MessageMerge.canMerge(messages.get(messages.size() - 1), message);
        messages.add(message);
        if (messages.size() > 500) messages.remove(0);
        changed();
        com.atom.chat.history.ChatHistory.markDirty();
        if (!folded) com.atom.chat.fun.ChatEffectEvents.publish(message);
        if (!folded && !message.isOwn() && !publicActive) {
            publicUnread++;
        }
        return folded;
    }

    /**
     * Bulk insert used when a world's saved history is loaded. Deliberately
     * never bumps the unread counters: yesterday's messages are not unread.
     */
    public synchronized void addLoaded(List<ChatMessage> loaded) {
        if (loaded == null || loaded.isEmpty()) {
            return;
        }
        messages.addAll(loaded);
        while (messages.size() > 500) {
            messages.remove(0);
        }
        changed();
    }

    /** Late disk history precedes live rows without clearing unread, active-page state, or effects. */
    public synchronized void prependLoaded(List<ChatMessage> loaded) {
        if (loaded == null || loaded.isEmpty()) return;
        int room = 500 - messages.size();
        if (room <= 0) return;
        messages.addAll(0, loaded.subList(Math.max(0, loaded.size() - room), loaded.size()));
        changed();
    }

    /** Reconcile late disk and server snapshots without invoking live delivery effects. */
    public synchronized void mergeHistory(List<ChatMessage> loaded) {
        var seen = new java.util.HashSet<java.util.UUID>();
        for (var row : messages) if (row.broadcastId() != null) seen.add(row.broadcastId());
        var incoming = new ArrayList<ChatMessage>();
        for (var row : loaded) {
            if (row.broadcastId() == null || seen.add(row.broadcastId())) incoming.add(row);
        }
        if (incoming.isEmpty()) return;
        messages.addAll(0, incoming);
        messages.sort(java.util.Comparator.comparingLong(ChatMessage::getTimestamp));
        if (messages.size() > 500) messages.subList(0, messages.size() - 500).clear();
        changed();
    }

    /** Whether any message is currently held (used by the clear-history action). */
    public synchronized boolean isEmpty() {
        return messages.isEmpty();
    }

    /** Counts an @-mention of the local player (badge on the Public card). */
    public static synchronized void noteMention() {
        mentionUnread++;
    }

    public static synchronized int mentionUnread() {
        return mentionUnread;
    }

    public synchronized int deleteSignature(String signature, com.atom.chat.text.RichText marker) {
        int changed=0;
        for(int i=0;i<messages.size();i++) {
            ChatMessage message=messages.get(i);
            if(!message.isDeleted() && signature.equals(message.nativeMeta().signature())) {
                messages.set(i,message.asDeleted(marker));changed++;
            }
        }
        if(changed>0)changed();
        return changed;
    }

    // Only a retained, confirmed local send can establish a replay. Do not use
    // the folded projection: distinct signed sends may share a visible row.
    synchronized ChatMessage confirmedPublicEcho(String signature, java.util.UUID sender) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            ChatMessage row = messages.get(i);
            if (row.deliveryState() == OutgoingMessages.State.CONFIRMED && row.isOwn()
                    && !row.isSystem() && !row.isDeleted() && sender.equals(row.getSenderUuid())
                    && row.nativeMeta().session() == NativeMessageSync.session()
                    && signature.equals(row.nativeMeta().signature())) return row;
        }
        return null;
    }

    public synchronized boolean replace(long id, ChatMessage corrected) {
        for (int i = 0; i < messages.size(); i++) if (messages.get(i).getId() == id) {
            messages.set(i, corrected);
            changed();
            com.atom.chat.history.ChatHistory.markDirty();
            return true;
        }
        return false;
    }

    public synchronized List<ChatMessage> snapshot() {
        boolean antiSpam = MessageMerge.antiSpamEnabled();
        List<ChatMessage> current = published;
        if (current == null || publishedAntiSpam != antiSpam) {
            current = MessageMerge.project(rawSnapshot(), antiSpam);
            published = current;
            publishedAntiSpam = antiSpam;
        }
        return current;
    }

    /** Original deliveries, used for exact replacement and bounded disk history. */
    public synchronized List<ChatMessage> rawSnapshot() {
        if (originals == null) originals = List.copyOf(messages);
        return originals;
    }

    /** Mutation counter for readers that cache derived geometry. */
    public static long generation() {
        return generation;
    }

    /** Invalidates the published snapshot and bumps the generation. Caller holds the monitor. */
    private void changed() {
        published = null;
        originals = null;
        generation++;
    }

    /** Marks the public channel as the currently viewed page. */
    public static synchronized void setPublicActive(boolean active) {
        publicActive = active;
        if (active) {
            publicUnread = 0;
            mentionUnread = 0;
        }
    }

    public static synchronized int publicUnread() {
        return publicUnread;
    }

    public static synchronized void markPublicRead() {
        publicUnread = 0;
        mentionUnread = 0;
    }

    public static synchronized void resetUnread() {
        publicUnread = 0;
        mentionUnread = 0;
    }

    /** Clears all public history and unread when leaving a server/world. */
    public static synchronized void reset() {
        INSTANCE.messages.clear();
        INSTANCE.changed();
        publicActive = false;
        publicUnread = 0;
        mentionUnread = 0;
    }
}
