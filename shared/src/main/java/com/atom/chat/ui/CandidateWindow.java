package com.atom.chat.ui;

import com.mojang.brigadier.suggestion.Suggestion;
import java.util.List;

/** Mapping-neutral view of the vanilla completion window. Vanilla still applies the selected suggestion. */
public interface CandidateWindow {
    List<Suggestion> atomchat$getCandidates();
    int atomchat$getOffset();
    void atomchat$setOffset(int offset);
    int atomchat$getSelected();
    void atomchat$select(int index);
    void atomchat$complete();

    // Only follow keyboard input: wheel scrolling may intentionally hide the selection.
    default void revealSelection(int rows) {
        int selected = atomchat$getSelected();
        int count = atomchat$getCandidates().size();
        if (selected < 0 || selected >= count) return;
        int offset = Math.max(0, Math.min(atomchat$getOffset(), count - rows));
        atomchat$setOffset(Math.max(selected - rows + 1, Math.min(offset, selected)));
    }
}
