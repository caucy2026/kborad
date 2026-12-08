package org.fcitx.fcitx5.android.input

import org.junit.Assert.*
import org.junit.Test

class KeyboardBlankDragSessionTest {
    @Test fun blankDownOwnsTheWholeStream() {
        val session = KeyboardBlankDragSession()
        assertTrue(session.begin(true, 1))
        assertTrue(session.active)
        assertTrue(session.ownsStream)
        session.finish()
        assertFalse(session.active)
        assertFalse(session.ownsStream)
    }

    @Test fun keyDownAndMultiPointerDownCannotStartDragging() {
        val session = KeyboardBlankDragSession()
        assertFalse(session.begin(false, 1))
        assertFalse(session.active)
        assertFalse(session.ownsStream)
        assertFalse(session.begin(true, 2))
        assertFalse(session.ownsStream)
    }

    @Test fun extraPointerCancelsMotionButDoesNotLeakTheRemainingStreamToKeys() {
        val session = KeyboardBlankDragSession()
        session.begin(true, 1)
        assertTrue(session.cancelForAdditionalPointer())
        assertFalse(session.active)
        assertTrue(session.ownsStream)
        assertFalse(session.cancelForAdditionalPointer())
        session.finish()
        assertFalse(session.ownsStream)
        assertTrue(session.begin(true, 1))
    }

    @Test fun newDownClearsAnInterruptedStream() {
        val session = KeyboardBlankDragSession()
        session.begin(true, 1)
        assertFalse(session.begin(false, 1))
        assertFalse(session.active)
        assertFalse(session.ownsStream)
    }
}
