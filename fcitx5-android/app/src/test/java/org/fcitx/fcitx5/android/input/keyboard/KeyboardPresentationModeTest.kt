package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPresentationModeTest {
    @Test
    fun `old and invalid modes fall back to floating keyboard`() {
        listOf(null, "legacy", "normal", "desktop").forEach {
            assertEquals(KeyboardPresentationMode.Floating, KeyboardPresentationMode.decode(it))
        }
    }

    @Test
    fun `each explicit mode survives persistence round trip`() {
        listOf(
            KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.Minimal
        ).forEach { mode ->
            assertEquals(mode, KeyboardPresentationMode.decode(mode.persistedValue))
        }
    }

    @Test
    fun `mode selects the matching first keyboard layout`() {
        assertEquals(TextKeyboard.Name, KeyboardPresentationMode.Normal.layoutName)
        assertEquals(TextKeyboard.FloatingName, KeyboardPresentationMode.Floating.layoutName)
        assertEquals(MinimalKeyboard.Name, KeyboardPresentationMode.Minimal.layoutName)
        assertEquals(DesktopKeyboard.Name, KeyboardPresentationMode.Desktop.layoutName)
    }

    @Test
    fun `minimal cannot recursively return to itself`() {
        assertEquals(
            KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.decodePrevious(KeyboardPresentationMode.Minimal.persistedValue)
        )
        assertEquals(
            KeyboardPresentationMode.Floating,
            KeyboardPresentationMode.decodePrevious(KeyboardPresentationMode.Desktop.persistedValue)
        )
    }

    @Test
    fun `new boot resets minimal but same boot preserves user choice`() {
        assertEquals(KeyboardPresentationMode.Floating, KeyboardPresentationMode.startupMode("minimal", 5, 6))
        assertEquals(KeyboardPresentationMode.Minimal, KeyboardPresentationMode.startupMode("minimal", 6, 6))
        assertEquals(KeyboardPresentationMode.Minimal, KeyboardPresentationMode.startupMode("minimal", 6, -1))
    }
}
