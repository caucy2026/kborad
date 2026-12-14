package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AsrSpeechPauseTest {
    private val pause = AsrSpeechPause()

    @Test fun `quiet before any words does not open extra streams`() {
        repeat(800) { assertFalse(pause.afterFrame(0f, 1600, false)) }
        pause.reset()
        assertFalse(pause.afterFrame(0.82f, 1600, true))
        repeat(13) { assertFalse(pause.afterFrame(0.08f, 1600, true)) }
        assertTrue(pause.afterFrame(0.08f, 1600, true))
    }

    @Test fun `breaths inside a phrase do not add up to a split`() {
        repeat(10) {
            assertFalse(pause.afterFrame(0.65f, 1600, true))
            repeat(8) { assertFalse(pause.afterFrame(0.18f, 1600, true)) }
        }
    }

    @Test fun `short audio reads measure the same pause duration`() {
        pause.afterFrame(0.78f, 1600, true)
        repeat(27) { assertFalse(pause.afterFrame(0.20f, 800, true)) }
        assertTrue(pause.afterFrame(0.20f, 800, true))
    }

    @Test fun `an acknowledged clause can switch sooner even with room noise`() {
        pause.afterFrame(0.93f, 1600, true)
        repeat(4) { assertFalse(pause.afterFrame(0.68f, 1600, true, clauseEnded = true)) }
        assertTrue(pause.afterFrame(0.68f, 1600, true, clauseEnded = true))
        pause.reset()
        repeat(30) { assertFalse(pause.afterFrame(0f, 1600, true, clauseEnded = true)) }
    }
}
