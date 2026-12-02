package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingKeyboardBoundsTest {
    @Test fun `footer stays above navigation bar`() {
        assertEquals(-666f to -96f, FloatingKeyboardBounds.verticalRange(1280, 614, 96, 0))
    }
    @Test fun `resize handles also stay outside navigation bar`() {
        assertEquals(-650f to -112f, FloatingKeyboardBounds.verticalRange(1280, 614, 96, 16))
    }
    @Test fun `secondary screen without navigation uses available height`() {
        assertEquals(-666f to 0f, FloatingKeyboardBounds.verticalRange(1280, 614, 0, 0))
    }
    @Test fun `transient short parent cannot produce an inverted range`() {
        val (min, max) = FloatingKeyboardBounds.verticalRange(400, 614, 96, 16)
        assertEquals(min, max)
    }
}
