package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardStartupModeTest {
    @Test
    fun `new boot opens floating instead of yesterday's minimal mode`() {
        assertEquals(KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.startupMode("minimal", 10, 11))
    }

    @Test
    fun `same boot retains minimal across service and process recreation`() {
        assertEquals(KeyboardPresentationMode.Minimal,
            KeyboardPresentationMode.startupMode("minimal", 11, 11))
    }

    @Test
    fun `first use and legacy values start floating`() {
        assertEquals(KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.startupMode(null, -1, 11))
        assertEquals(KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.startupMode("desktop", 11, 11))
    }

    @Test
    fun `unavailable boot counter does not reset current choice`() {
        assertEquals(KeyboardPresentationMode.Minimal,
            KeyboardPresentationMode.startupMode("minimal", 11, -1))
    }
}
