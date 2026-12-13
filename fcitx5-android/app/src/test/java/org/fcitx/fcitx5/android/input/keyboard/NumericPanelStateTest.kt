package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NumericPanelStateTest {
    private val panel = NumericPanelState()

    @Test fun numberKeyFromSymbolsAlwaysReturnsToHorizontalDigits() {
        assertNull(panel.press("12/34"))
        assertEquals(NumericPanelState.Page.Pad, panel.page)
        assertEquals(KeyAction.CommitAction("5"), panel.press("5"))
        assertEquals(KeyAction.CommitAction("+"), panel.press("+"))
        assertEquals(NumericPanelState.Page.Pad, panel.page)
        assertNull(panel.press("symbols"))
        assertEquals(NumericPanelState.Page.Symbols, panel.page)
        assertNull(panel.press("123"))
        assertEquals(NumericPanelState.Page.Digits, panel.page)
        assertEquals("1234567890", panel.rows.first())
    }

    @Test fun onlySymbolPageReturnsToLettersAfterPunctuation() {
        assertTrue(panel.rows.last().contains("。"))
        assertEquals(KeyAction.CommitAction("。"), panel.press("。"))
        assertEquals(NumericPanelState.Page.Digits, panel.page)
        panel.press("symbols")
        assertEquals(KeyAction.CommitAction("。"), panel.press("。"))
        assertEquals(NumericPanelState.Page.Letters, panel.page)
    }

    @Test fun englishPunctuationAndCategoryReset() {
        val en = NumericPanelState(chinese = false)
        assertEquals(".,?!…'", en.rows.last())
        en.press("symbols")
        en.category = 2
        assertEquals(KeyAction.CommitAction("#"), en.press("#"))
        assertEquals(NumericPanelState.Page.Letters, en.page)
        en.press("123")
        en.press("symbols")
        assertEquals(0, en.category)
        assertTrue(en.rows.first().contains("["))
    }

    @Test fun opensBracketsWithCaretInsideButDoesNotDuplicateClosingBracket() {
        panel.press("symbols")
        panel.category = 3
        assertEquals(KeyAction.CommitAction("【】", 1), panel.press("【"))
        assertEquals(NumericPanelState.Page.Letters, panel.page)
        panel.press("symbols")
        assertEquals(KeyAction.CommitAction("】"), panel.press("】"))
    }

    @Test fun everyReturnArrowLeavesThePanelWithoutTyping() {
        for (start in listOf("123", "12/34", "symbols")) {
            panel.press(start)
            assertNull(panel.press("back"))
            assertEquals(NumericPanelState.Page.Letters, panel.page)
        }
    }
}
