package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FloatingDragGestureTest {
    @Test
    fun `release applies exact final point instead of last sampled move`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f, 7)
        assertEquals(50f to 0f, drag.move(150f, 200f, 7))
        assertEquals(100f to 0f, drag.finish(200f, 200f, 7))
        assertNull(drag.move(300f, 200f, 7))
    }

    @Test
    fun `secondary release does not finish or reposition primary drag`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f, 7)
        assertNull(drag.finish(900f, 900f, 9))
        assertEquals(100f to 0f, drag.finish(200f, 200f, 7))
    }

    @Test
    fun `release below slop remains a click not a tiny drag`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f, 7)
        assertNull(drag.finish(102f, 202f, 7))
        assertNull(drag.move(200f, 202f, 7))
    }
    @Test
    fun `remaining second finger cannot move keyboard after original finger lifts`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f, pointerId = 7)
        assertNull(drag.move(103f, 200f, pointerId = 7))
        drag.endPointer(7)
        assertNull(drag.move(300f, 400f, pointerId = 9))
    }

    @Test
    fun `lifting a different finger keeps the original drag active`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f, pointerId = 7)
        drag.endPointer(9)
        assertNull(drag.move(300f, 400f, pointerId = 9))
        assertEquals(20f to 0f, drag.move(120f, 200f, pointerId = 7))
    }

    @Test
    fun `tap and small jitter do not move keyboard`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f)
        assertNull(drag.move(100f, 200f))
        assertNull(drag.move(103f, 204f))
        assertNull(drag.move(108f, 200f))
        drag.end()
    }

    @Test
    fun `drag works in all four directions from the original touch point`() {
        listOf(20f to 0f, -20f to 0f, 0f to 20f, 0f to -20f).forEach { delta ->
            val drag = FloatingDragGesture(8f)
            drag.begin(100f, 200f)
            assertEquals(delta, drag.move(100f + delta.first, 200f + delta.second))
        }
    }

    @Test
    fun `drag stays active when moving back within the threshold`() {
        val drag = FloatingDragGesture(8f)
        drag.begin(100f, 200f)
        assertEquals(9f to 0f, drag.move(109f, 200f))
        assertEquals(1f to 0f, drag.move(101f, 200f))
    }

    @Test
    fun `up or cancel clears state and rejects late move`() {
        val drag = FloatingDragGesture(8f)
        assertNull(drag.move(300f, 300f))
        drag.begin(100f, 200f)
        drag.move(120f, 200f)
        drag.end()
        assertNull(drag.move(300f, 300f))
        drag.begin(500f, 500f)
        assertNull(drag.move(500f, 500f))
    }
}
