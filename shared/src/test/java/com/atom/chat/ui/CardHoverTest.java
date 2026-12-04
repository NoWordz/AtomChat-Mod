package com.atom.chat.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardHoverTest {
    @Test void sweepingBetweenCardsCrossfadesWithoutJumpingToFullOpacity() {
        var hover = new CardHover<String>();
        hover.beginFrame();
        assertEquals(1F, hover.sample("public", true, UiMotion.HOVER_MS, true));
        assertEquals(0F, hover.sample("player", false, 16F, true));
        hover.endFrame();

        hover.beginFrame();
        float oldCard = hover.sample("public", false, 16F, true);
        float newCard = hover.sample("player", true, 16F, true);
        assertTrue(oldCard > 0F && oldCard < 1F);
        assertTrue(newCard > 0F && newCard < oldCard);
        hover.endFrame();

        hover.beginFrame();
        assertTrue(hover.sample("player", true, 16F, true) > newCard);
        hover.endFrame();
        hover.beginFrame();
        assertEquals(newCard, hover.sample("public", true, 16F, true));
    }

    @Test void disabledAnimationAndPageResetLeaveNoOldWash() {
        var hover = new CardHover<String>();
        hover.beginFrame();
        assertEquals(1F, hover.sample("public", true, 0F, false));
        assertEquals(0F, hover.sample("public", false, 0F, false));
        hover.sample("player", true, UiMotion.HOVER_MS, true);
        hover.clear();
        assertEquals(0F, hover.sample("player", false, 16F, true));
    }
}
