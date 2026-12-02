package org.fcitx.fcitx5.android.input.keyboard

import android.view.MotionEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimalKeyboardDragSessionTest {
    @Test
    fun `key first then second finger on handle never acquires drag`() {
        val session = MinimalKeyboardDragSession()
        assertFalse(session.ownsEvent(MotionEvent.ACTION_DOWN) { false })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_POINTER_DOWN) { true })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_MOVE) { true })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_POINTER_UP) { true })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_MOVE) { true })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_UP) { true })
    }

    @Test
    fun `handle or blank first keeps secondary key touches in drag sequence`() {
        val session = MinimalKeyboardDragSession()
        assertTrue(session.ownsEvent(MotionEvent.ACTION_DOWN) { true })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_POINTER_DOWN) { false })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_MOVE) { false })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_POINTER_UP) { false })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_UP) { false })
    }

    @Test
    fun `cancel clears ownership and a new key gesture is not dragged`() {
        val session = MinimalKeyboardDragSession()
        assertTrue(session.ownsEvent(MotionEvent.ACTION_DOWN) { true })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_CANCEL) { false })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_MOVE) { false })
        assertFalse(session.ownsEvent(MotionEvent.ACTION_DOWN) { false })
    }

    @Test
    fun `detaching clears ownership before a new independent drag`() {
        val session = MinimalKeyboardDragSession()
        session.ownsEvent(MotionEvent.ACTION_DOWN) { true }
        session.reset()
        assertFalse(session.ownsEvent(MotionEvent.ACTION_MOVE) { false })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_DOWN) { true })
    }

    @Test
    fun `hit testing only runs on the original down`() {
        val session = MinimalKeyboardDragSession()
        session.ownsEvent(MotionEvent.ACTION_DOWN) { true }
        assertTrue(session.ownsEvent(MotionEvent.ACTION_MOVE) { error("Do not retest the moving view") })
        assertTrue(session.ownsEvent(MotionEvent.ACTION_UP) { error("Do not retest on release") })
    }
}
