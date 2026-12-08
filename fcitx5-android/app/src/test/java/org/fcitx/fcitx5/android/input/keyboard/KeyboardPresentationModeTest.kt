package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPresentationModeTest {
    @Test
    fun `old fullscreen and invalid modes fall back to half screen keyboard`() {
        listOf(null, "legacy", "normal", "desktop").forEach {
            assertEquals(KeyboardPresentationMode.Normal, KeyboardPresentationMode.decode(it))
        }
    }

    @Test
    fun `each explicit mode survives persistence round trip`() {
        listOf(
            KeyboardPresentationMode.Normal,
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
            KeyboardPresentationMode.Normal,
            KeyboardPresentationMode.decodePrevious(KeyboardPresentationMode.Minimal.persistedValue)
        )
        assertEquals(
            KeyboardPresentationMode.Normal,
            KeyboardPresentationMode.decodePrevious(KeyboardPresentationMode.Desktop.persistedValue)
        )
    }

    @Test
    fun `new boot resets minimal but same boot preserves user choice`() {
        assertEquals(KeyboardPresentationMode.Normal, KeyboardPresentationMode.startupMode("minimal", 5, 6))
        assertEquals(KeyboardPresentationMode.Normal, KeyboardPresentationMode.startupMode("floating", 5, 6))
        assertEquals(KeyboardPresentationMode.Floating, KeyboardPresentationMode.startupMode("floating", 6, 6))
        assertEquals(KeyboardPresentationMode.Minimal, KeyboardPresentationMode.startupMode("minimal", 6, 6))
        assertEquals(KeyboardPresentationMode.Minimal, KeyboardPresentationMode.startupMode("minimal", 6, -1))
    }

    @Test
    fun `direct fullscreen layout requests cannot resurrect fullscreen`() {
        assertEquals(TextKeyboard.Name, KeyboardPresentationMode.resolveLayout(DesktopKeyboard.Name, false))
        assertEquals(TextKeyboard.Name, KeyboardPresentationMode.resolveLayout(DesktopKeyboard.Name, true))
    }

    @Test
    fun `ordinary layout follows floating choice without changing numeric or voice input`() {
        assertEquals(TextKeyboard.Name, KeyboardPresentationMode.resolveLayout(TextKeyboard.Name, false))
        assertEquals(TextKeyboard.FloatingName, KeyboardPresentationMode.resolveLayout(TextKeyboard.Name, true))
        assertEquals(NumberKeyboard.Name, KeyboardPresentationMode.resolveLayout(NumberKeyboard.Name, false))
        assertEquals(MinimalKeyboard.Name, KeyboardPresentationMode.resolveLayout(MinimalKeyboard.Name, true))
    }
}
