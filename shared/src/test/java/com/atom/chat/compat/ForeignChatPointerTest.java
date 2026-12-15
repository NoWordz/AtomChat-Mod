package com.atom.chat.compat;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ForeignChatPointerTest {
    @Test void closingASuggestionCannotExposeItsHeldPressToQuark() {
        var pointer = new ForeignChatPointer();
        assertTrue(pointer.press(0, true, true));
        assertTrue(pointer.hoverMasked(false));
        pointer.release(0);
        assertFalse(pointer.hoverMasked(false));
    }

    @Test void closingAModalOrFinishingAnimationDoesNotReplayThePress() {
        var pointer = new ForeignChatPointer();
        assertTrue(pointer.press(0, false, false));
        assertTrue(pointer.hoverMasked(false));
        pointer.release(0);
        assertFalse(pointer.press(0, true, false));
        assertFalse(pointer.hoverMasked(false));
    }

    @Test void aSecondaryPressAndReleaseCannotUnmaskAHeldPrimaryPress() {
        var pointer = new ForeignChatPointer();
        pointer.press(0, false, false);
        assertFalse(pointer.press(1, true, false));
        pointer.release(1);
        assertTrue(pointer.hoverMasked(false));
        pointer.release(0);
        assertFalse(pointer.hoverMasked(false));
    }

    @Test void recreatingQuarkButtonsOnResizeCannotRepeatAnAlreadyHandledPress() {
        var pointer = new ForeignChatPointer();
        assertFalse(pointer.press(0, true, false));
        pointer.cancelForReinit();
        assertTrue(pointer.hoverMasked(false));
        pointer.release(0);
        pointer.cancelForReinit();
        assertFalse(pointer.hoverMasked(false));
    }

    @Test void merelyHoveringACoveringPopupDoesNotLatchTheMask() {
        var pointer = new ForeignChatPointer();
        assertTrue(pointer.hoverMasked(true));
        assertFalse(pointer.hoverMasked(false));
    }

    @Test void dragAndReleaseBelongOnlyToTheChildThatAcceptedEachButton() {
        var pointer = new ForeignChatPointer();
        var a = new Object();
        var b = new Object();
        var children = java.util.List.of(b, a);
        pointer.capture(0, a);
        pointer.capture(1, b);
        assertSame(a, pointer.target(0, children, true));
        assertSame(b, pointer.target(1, children, true));
        assertSame(a, pointer.finish(0, children, true));
        assertFalse(pointer.owns(0));
        assertTrue(pointer.owns(1));
        assertSame(b, pointer.finish(1, children, true));
    }

    @Test void replacingAChildOrCoveringItConsumesTheRemainingGesture() {
        var pointer = new ForeignChatPointer();
        var a = new String("same");
        pointer.capture(0, a);
        assertNull(pointer.target(0, java.util.List.of(new String("same")), true));
        assertTrue(pointer.owns(0));
        assertNull(pointer.finish(0, java.util.List.of(a), true));
        pointer.capture(0, a);
        assertNull(pointer.target(0, java.util.List.of(a), false));
        assertNull(pointer.finish(0, java.util.List.of(a), true));
        pointer.capture(0, a);
        pointer.cancelForReinit();
        assertTrue(pointer.owns(0));
        assertNull(pointer.finish(0, java.util.List.of(a), true));
        assertFalse(pointer.owns(0));
    }

    @Test void rawControlCannotSendTheReleaseToAnUnrelatedChild() {
        var pointer = new ForeignChatPointer();
        pointer.press(0, true, false);
        pointer.captureRaw(0);
        assertTrue(pointer.owns(0));
        assertNull(pointer.finish(0, java.util.List.of(new Object()), true));
        assertFalse(pointer.owns(0));
        pointer.capture(2, new Object());
        pointer.cancel(2);
        assertTrue(pointer.owns(2));
        pointer.press(2, true, false);
        assertFalse(pointer.owns(2));
    }
}
