package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingImeOutsideTouchPolicyTest {
    @Test fun outsideClosesOnlyCurrentVisibleSession() {
        val policy = FloatingImeOutsideTouchPolicy()
        assertFalse(policy.onTouch(4, 100, true))
        policy.start(100)
        assertFalse(policy.onTouch(4, 99, true))
        assertFalse(policy.onTouch(4, 100, true)) // same-ms old editor notification
        assertFalse(policy.onTouch(4, 101, false))
        assertTrue(policy.onTouch(4, 102, true))
        policy.stop()
        assertFalse(policy.onTouch(4, 103, true))
    }

    @Test fun insideDragAndSecondFingerCannotDismissKeyboard() {
        val policy = FloatingImeOutsideTouchPolicy()
        policy.start(100)
        assertFalse(policy.onTouch(0, 101, true)) // DOWN
        assertFalse(policy.onTouch(2, 102, true)) // MOVE, even beyond the panel
        assertFalse(policy.onTouch(5, 103, true)) // POINTER_DOWN
        assertFalse(policy.onTouch(4, 104, true))
        assertFalse(policy.onTouch(6, 105, true)) // POINTER_UP is not the end
        assertFalse(policy.onTouch(4, 106, true))
        assertFalse(policy.onTouch(1, 107, true))
        assertTrue(policy.onTouch(4, 108, true))
    }

    @Test fun cancelAndSessionReplacementResetGestureOwnership() {
        val policy = FloatingImeOutsideTouchPolicy()
        policy.start(100)
        policy.onTouch(0, 101, true)
        assertFalse(policy.onTouch(3, 102, true))
        assertTrue(policy.onTouch(4, 103, true))
        policy.onTouch(0, 104, true)
        policy.start(200)
        assertFalse(policy.onTouch(4, 150, true))
        assertTrue(policy.onTouch(4, 201, true))
    }
}
