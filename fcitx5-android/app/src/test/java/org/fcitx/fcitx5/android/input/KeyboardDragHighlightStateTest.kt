package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardDragHighlightStateTest {
    @Test fun acceptedDownHighlightsAndReleaseClears() {
        val rendered = mutableListOf<Boolean>()
        val state = KeyboardDragHighlightState { rendered.add(it) }
        state.setActive(true)
        assertEquals(listOf(true), rendered)
        state.setActive(false)
        assertEquals(listOf(true, false), rendered)
    }

    @Test fun repeatedMotionDoesNotRescheduleRendering() {
        val rendered = mutableListOf<Boolean>()
        val state = KeyboardDragHighlightState { rendered.add(it) }
        repeat(100) { state.setActive(true) }
        assertEquals(listOf(true), rendered)
    }

    @Test fun cancelOrLifecycleResetClearsOnlyOnceAndCanRestart() {
        val rendered = mutableListOf<Boolean>()
        val state = KeyboardDragHighlightState { rendered.add(it) }
        state.setActive(false)
        assertEquals(emptyList<Boolean>(), rendered)
        state.setActive(true)
        repeat(4) { state.setActive(false) }
        state.setActive(true)
        assertEquals(listOf(true, false, true), rendered)
    }
}
