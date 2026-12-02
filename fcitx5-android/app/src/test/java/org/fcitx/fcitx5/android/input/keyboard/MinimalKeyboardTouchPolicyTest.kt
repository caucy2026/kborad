package org.fcitx.fcitx5.android.input.keyboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalKeyboardTouchPolicyTest {
    private val keys = listOf(
        MinimalKeyboardTouchPolicy.Area(4f, 52f, 60f, 108f),
        MinimalKeyboardTouchPolicy.Area(68f, 52f, 124f, 108f),
        MinimalKeyboardTouchPolicy.Area(132f, 52f, 188f, 108f),
        MinimalKeyboardTouchPolicy.Area(196f, 52f, 252f, 108f),
        MinimalKeyboardTouchPolicy.Area(260f, 52f, 316f, 108f),
        MinimalKeyboardTouchPolicy.Area(220f, 0f, 268f, 48f)
    )

    @Test
    fun `header gaps side margins and bottom blank are draggable`() {
        // Break caught: routing only the old handle and losing other empty surfaces.
        listOf(10f to 20f, 64f to 70f, 1f to 75f, 319f to 75f, 160f to 111f).forEach { (x, y) ->
            assertTrue("Expected blank at $x,$y", canDrag(x, y))
        }
    }

    @Test
    fun `keycaps and hide button are never drag origins`() {
        listOf(32f to 80f, 96f to 80f, 160f to 80f, 224f to 80f, 288f to 80f, 240f to 24f,
            4f to 52f, 59.9f to 107.9f).forEach { (x, y) ->
            assertFalse("Expected protected control at $x,$y", canDrag(x, y))
        }
    }

    @Test
    fun `visible clipboard content is protected but hidden content leaves blank draggable`() {
        val clipboard = MinimalKeyboardTouchPolicy.Area(4f, 0f, 220f, 48f)
        assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(20f, 20f, 320f, 112f, keys + clipboard))
        assertTrue(canDrag(20f, 20f))
    }

    @Test
    fun `outside keyboard including navigation area cannot start drag`() {
        listOf(-1f to 20f, 320f to 20f, 20f to -1f, 20f to 112f, 20f to 140f).forEach { (x, y) ->
            assertFalse(canDrag(x, y))
        }
        assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(0f, 0f, 0f, 0f, emptyList()))
    }

    @Test
    fun `translated keyboard uses local coordinates without stale screen bounds`() {
        assertTrue(MinimalKeyboardTouchPolicy.canStartDrag(64f, 70f, 320f, 112f, keys))
        assertFalse(MinimalKeyboardTouchPolicy.canStartDrag(96f, 80f, 320f, 112f, keys))
    }

    private fun canDrag(x: Float, y: Float) =
        MinimalKeyboardTouchPolicy.canStartDrag(x, y, 320f, 112f, keys)
}
