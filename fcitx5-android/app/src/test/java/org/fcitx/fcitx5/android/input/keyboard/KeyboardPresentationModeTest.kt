package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPresentationModeTest {
    @Test
    fun `both alphabet layouts enter the horizontal panel directly`() {
        for (layout in listOf(TextKeyboard.Layout, TextKeyboard.FloatingLayout)) {
            val key = layout.last().filterIsInstance<LayoutSwitchKey>().single()
            assertEquals("123", (key.appearance as KeyDef.Appearance.Text).displayText)
            assertEquals("NumericPanel", key.to)
        }
    }

    @Test
    fun `editor class chooses system number layout independently of the manual panel`() {
        for (floating in listOf(true, false)) {
            for (type in listOf(2, 3, 8194)) {
                assertEquals(NumberKeyboard.Name, KeyboardPresentationMode.editorLayout(type, floating))
            }
        }
        assertEquals(TextKeyboard.Name, KeyboardPresentationMode.editorLayout(1, false))
        assertEquals(TextKeyboard.FloatingName, KeyboardPresentationMode.editorLayout(1, true))
    }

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
    fun `first boot and reboot start with floating keyboard regardless of last mode`() {
        assertEquals(KeyboardPresentationMode.Floating, KeyboardPresentationMode.startupMode("normal", -1, 0))
        for (previous in listOf("normal", "minimal", "floating", "desktop")) {
            assertEquals(KeyboardPresentationMode.Floating, KeyboardPresentationMode.startupMode(previous, 5, 6))
        }
    }

    @Test
    fun `same boot or unavailable boot count preserves docking and manual mode changes`() {
        assertEquals(KeyboardPresentationMode.Normal, KeyboardPresentationMode.startupMode("normal", 6, 6))
        assertEquals(KeyboardPresentationMode.Normal, KeyboardPresentationMode.startupMode("normal", 6, -1))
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
