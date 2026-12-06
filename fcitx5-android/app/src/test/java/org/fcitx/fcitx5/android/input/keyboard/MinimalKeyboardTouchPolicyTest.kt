package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalKeyboardTouchPolicyTest {
    private val controls = listOf(MinimalKeyboardTouchPolicy.Area(20f, 20f, 80f, 80f))

    @Test fun `blank edge and key gap accept drag`() {
        assertTrue(MinimalKeyboardTouchPolicy.canStartDrag(10f, 50f, 100f, 100f, controls))
        assertTrue(MinimalKeyboardTouchPolicy.canStartDrag(50f, 90f, 100f, 100f, controls))
    }

    @Test fun `keycap and control boundary do not start drag`() {
        assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(50f, 50f, 100f, 100f, controls))
        assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(20f, 20f, 100f, 100f, controls))
    }

    @Test fun `outside panel is never a drag origin`() {
        listOf(-1f to 50f, 100f to 50f, 50f to -1f, 50f to 100f).forEach { (x, y) ->
            assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(x, y, 100f, 100f, controls))
        }
    }
}
