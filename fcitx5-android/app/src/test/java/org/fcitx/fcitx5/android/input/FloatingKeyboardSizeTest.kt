package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class FloatingKeyboardSizeTest {
    @Test fun initialWidthMatchesMaximumInNormalAndOverlayLayouts() {
        for (endSpace in listOf(48, 156)) {
            val range = floatingWidthRange(1920, 224, endSpace, 8)
            assertEquals(1248, floatingWidthPx(1920, range, 0))
        }
    }

    @Test fun initialHeightIncludesTheSameHandleAsResizing() {
        // 1280px landscape screen, 44% base height, 48dp handle at 2x density.
        assertEquals(619, floatingContentHeightPx(563, 96, 0) + 96)
        assertEquals(660, floatingContentHeightPx(600, 48, 0) + 48)
    }

    @Test fun savedSizesKeepTheirOriginalContentBasedPercentages() {
        assertEquals(806, floatingWidthPx(1920, 41..65, 42))
        assertEquals(517, floatingContentHeightPx(563, 96, 92))
        assertEquals(787, floatingWidthPx(1920, 41..65, 40))
    }
}
