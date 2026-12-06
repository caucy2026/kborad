package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class MinimalKeyboardFooterLayoutTest {
    @Test fun `raised ordinary panel moves icon into unused bottom strip`() {
        assertEquals(96, MinimalKeyboardFooterLayout.handleTranslation(96, 0, 0))
    }

    @Test fun `docked and partially docked panels keep icon above real navigation`() {
        assertEquals(0, MinimalKeyboardFooterLayout.handleTranslation(96, 96, 0))
        assertEquals(56, MinimalKeyboardFooterLayout.handleTranslation(96, 40, 0))
    }

    @Test fun `remote icon sits at bottom without covering its gesture pill`() {
        assertEquals(68, MinimalKeyboardFooterLayout.handleTranslation(96, 0, 28))
        assertEquals(0, MinimalKeyboardFooterLayout.handleTranslation(24, 0, 28))
        assertEquals(0, MinimalKeyboardFooterLayout.handleTranslation(0, 0, 0))
    }

    @Test fun `ordinary layout reuses existing footer without growing original panel`() {
        val footer = MinimalKeyboardFooterLayout.calculate(224, 48, 96)
        assertEquals(320, footer.panelHeight)
        assertEquals(48, footer.handleHeight)
        assertEquals(224, footer.panelHeight - 96)
    }

    @Test fun `zero inset does not shrink keys or enlarge icon band`() {
        val footer = MinimalKeyboardFooterLayout.calculate(224, 48, 0)
        assertEquals(224, footer.panelHeight)
        assertEquals(48, footer.handleHeight)
    }

    @Test fun `overlay footer does not add height for decoration or navigation buttons`() {
        listOf(0, 24, 48, 75, 96).forEach { nav ->
            val footer = MinimalKeyboardFooterLayout.calculate(224, 48, nav)
            assertEquals(48, footer.handleHeight)
            assertEquals(224 + nav, footer.panelHeight)
            assertEquals(224, footer.panelHeight - nav)
        }
    }
}
