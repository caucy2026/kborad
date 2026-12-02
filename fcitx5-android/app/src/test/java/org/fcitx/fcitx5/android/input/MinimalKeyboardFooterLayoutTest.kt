package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class MinimalKeyboardFooterLayoutTest {
    @Test
    fun `ordinary H730 reuses existing padding but stops above system navigation`() {
        val layout = MinimalKeyboardFooterLayout.calculate(224, 96, 96, false)
        assertEquals(320, layout.panelHeight)
        assertEquals(0, layout.handleBottomMargin)
        assertEquals(-96f, layout.safeMaxTranslationY)
    }

    @Test
    fun `overlay reserves separate footer above its navigation controls`() {
        val layout = MinimalKeyboardFooterLayout.calculate(224, 96, 96, true)
        assertEquals(416, layout.panelHeight)
        assertEquals(96, layout.handleBottomMargin)
        assertEquals(0f, layout.safeMaxTranslationY)
        assertEquals(224, layout.panelHeight - layout.handleBottomMargin - 96)
    }

    @Test
    fun `zero navigation inset still leaves a full drag footer without shrinking keys`() {
        val layout = MinimalKeyboardFooterLayout.calculate(224, 96, 0, false)
        assertEquals(320, layout.panelHeight)
        assertEquals(224, layout.panelHeight - layout.handleBottomMargin - 96)
        assertEquals(0f, layout.safeMaxTranslationY)
    }

    @Test
    fun `larger navigation inset does not stretch key rows`() {
        val layout = MinimalKeyboardFooterLayout.calculate(224, 96, 120, false)
        assertEquals(344, layout.panelHeight)
        assertEquals(24, layout.handleBottomMargin)
        assertEquals(224, layout.panelHeight - layout.handleBottomMargin - 96)
        assertEquals(-120f, layout.safeMaxTranslationY)
    }
}
