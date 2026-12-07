package com.atom.chat.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScrollControllerTest {
    private static final float EPS = 0.001F;

    @Test
    void initialStateIsZeroed() {
        ScrollController scroll = new ScrollController();
        assertEquals(0.0F, scroll.getScrollY(), EPS);
        assertEquals(0.0F, scroll.getMaxScroll(), EPS);
        assertEquals(0.0F, scroll.getTarget(), EPS);
        assertFalse(scroll.isDragging());
    }

    @Test
    void setContentClampsScrollToMaxScroll() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.scrollToBottom(false);
        assertEquals(800.0F, scroll.getScrollY(), EPS);

        // Shrinking content must clamp an old bottom position to the new max.
        scroll.setContent(300.0F, 200.0F);
        assertEquals(100.0F, scroll.getScrollY(), EPS);
        assertEquals(100.0F, scroll.getTarget(), EPS);
        assertEquals(100.0F, scroll.getMaxScroll(), EPS);
    }

    @Test
    void wheelClampsAndUpdatesTarget() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        assertEquals(800.0F, scroll.getMaxScroll(), EPS);

        // Positive wheel scrolls up and is clamped at zero.
        scroll.wheel(10.0F);
        assertEquals(0.0F, scroll.getTarget(), EPS);

        // Negative wheel scrolls down by the standard wheel step.
        scroll.wheel(-1.0F);
        assertEquals(45.0F, scroll.getTarget(), EPS);

        // A huge negative wheel is clamped to the content bottom.
        scroll.wheel(-1000.0F);
        assertEquals(800.0F, scroll.getTarget(), EPS);
    }

    @Test
    void localWheelStepUsesChatCurveAndRetargetsFromThePaintedOffset() {
        ScrollController scroll = new ScrollController(false);
        scroll.setContent(300, 100);
        scroll.wheelBy(32, 1_000);
        assertEquals(0, scroll.getScrollY(), EPS);
        assertEquals(32, scroll.getTarget(), EPS);
        scroll.updateAnimation(1_090);
        assertEquals(28, scroll.getScrollY(), EPS);

        scroll.wheelBy(-12, 1_090);
        assertEquals(28, scroll.getScrollY(), EPS);
        scroll.updateAnimation(1_180);
        assertEquals(17.5F, scroll.getScrollY(), EPS);
        scroll.updateAnimation(1_270);
        assertEquals(16, scroll.getScrollY(), EPS);
    }

    @Test
    void reversingAQueuedWheelSequenceMovesBackOnTheNextFrame() {
        ScrollController scroll = new ScrollController(false);
        scroll.setContent(500, 100);
        scroll.wheelBy(45, 1_000);
        scroll.wheelBy(45, 1_002);
        scroll.wheelBy(45, 1_004);
        scroll.updateAnimation(1_014);
        float shown = scroll.getScrollY();
        assertTrue(shown > 0 && shown < 45);
        scroll.wheelBy(-45, 1_014);
        assertEquals(0, scroll.getTarget(), EPS);
        scroll.updateAnimation(1_034);
        assertTrue(scroll.getScrollY() < shown);
    }

    @Test
    void shrinkingContentDoesNotAnimatePastTheNewEnd() {
        ScrollController scroll = new ScrollController(false);
        scroll.setContent(300, 100);
        scroll.wheelBy(140, 1_000);
        scroll.updateAnimation(1_045);
        scroll.setContent(150, 100);
        scroll.updateAnimation(1_090);
        assertTrue(scroll.getScrollY() <= 50);
        assertEquals(50, scroll.getTarget(), EPS);
        scroll.updateAnimation(1_180);
        assertEquals(50, scroll.getScrollY(), EPS);
    }

    @Test
    void beginDragDragToEndDragClamps() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.beginDrag(10.0F);
        assertTrue(scroll.isDragging());

        scroll.dragTo(1000.0F, 200.0F);
        assertEquals(800.0F, scroll.getScrollY(), EPS);
        assertEquals(800.0F, scroll.getTarget(), EPS);

        scroll.dragTo(-1000.0F, 200.0F);
        assertEquals(0.0F, scroll.getScrollY(), EPS);

        scroll.endDrag();
        assertFalse(scroll.isDragging());
    }

    @Test
    void resetRestoresZero() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.scrollToBottom(false);
        scroll.wheel(-1.0F);
        scroll.beginDrag(1.0F);
        scroll.updateAnimation(System.currentTimeMillis());

        scroll.reset();

        assertEquals(0.0F, scroll.getScrollY(), EPS);
        assertEquals(0.0F, scroll.getMaxScroll(), EPS);
        assertEquals(0.0F, scroll.getTarget(), EPS);
        assertFalse(scroll.isDragging());
    }

    @Test
    void scrollToBottomPinsToMaxScrollAndNoContentIsNoOp() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.scrollToBottom(false);
        assertEquals(800.0F, scroll.getScrollY(), EPS);
        assertEquals(800.0F, scroll.getTarget(), EPS);

        scroll.reset();
        scroll.scrollToBottom(false);
        assertEquals(0.0F, scroll.getScrollY(), EPS);
        assertEquals(0.0F, scroll.getTarget(), EPS);
        assertEquals(0.0F, scroll.getMaxScroll(), EPS);
    }

    @Test
    void defaultControllerSnapsToBottomOnFirstFrame() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.updateAnimation(System.currentTimeMillis());
        assertEquals(800.0F, scroll.getScrollY(), EPS);
        assertEquals(800.0F, scroll.getTarget(), EPS);
    }

    @Test
    void topAnchoredControllerStaysAtTopOnFirstFrame() {
        ScrollController scroll = new ScrollController(false);
        scroll.setContent(1000.0F, 200.0F);
        scroll.updateAnimation(System.currentTimeMillis());
        assertEquals(0.0F, scroll.getScrollY(), EPS);
        assertEquals(0.0F, scroll.getTarget(), EPS);
    }

    @Test
    void topAnchoredResetKeepsTopAnchor() {
        ScrollController scroll = new ScrollController(false);
        scroll.setContent(1000.0F, 200.0F);
        scroll.scrollToBottom(false);
        assertEquals(800.0F, scroll.getScrollY(), EPS);

        scroll.reset();
        scroll.setContent(1000.0F, 200.0F);
        scroll.updateAnimation(System.currentTimeMillis());
        assertEquals(0.0F, scroll.getScrollY(), EPS);
        assertEquals(0.0F, scroll.getTarget(), EPS);
    }

    @Test
    void chatResetRearmsFirstFrameBottomSnap() {
        ScrollController scroll = new ScrollController();
        scroll.setContent(1000.0F, 200.0F);
        scroll.updateAnimation(System.currentTimeMillis());
        scroll.wheel(100.0F);
        scroll.updateAnimation(System.currentTimeMillis() + 10_000L);
        assertEquals(0.0F, scroll.getScrollY(), EPS);

        scroll.reset();
        scroll.setContent(1000.0F, 200.0F);
        scroll.updateAnimation(System.currentTimeMillis() + 20_000L);
        assertEquals(800.0F, scroll.getScrollY(), EPS);
    }
}
