package org.fcitx.fcitx5.android.input

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyboardPositionTest {
    private fun replay(travel: Float, moves: IntArray): Float {
        var x = 0f
        for (dx in moves) {
            val saved = KeyboardPosition.save(x + dx, -travel / 2, travel / 2)
            x = KeyboardPosition.restore(saved.legacy, saved.fraction, -travel / 2, travel / 2)
        }
        return x
    }

    @Test fun h730Seed154241DoesNotAccumulateRestoreError() {
        // 1920px display, 1248px panel. Net horizontal travel between restores.
        val moves = intArrayOf(-24, -18, 40, 10, 38, -140, 34, 0, -82, -2, 36, 12, -44)
        assertEquals(-140f, replay(672f, moves), 0.01f)
    }

    @Test fun twoPixelDragsSurviveEveryModeSwitch() {
        for (travel in listOf(672f, 1280f, 1133f)) {
            assertEquals(200f, replay(travel, IntArray(100) { 2 }), 0.02f)
        }
    }

    @Test fun oldSettingsAndChangedLegacyPositionWinOverStalePrecision() {
        assertEquals(-168f, KeyboardPosition.restore(250, Float.NaN, -336f, 336f), 0f)
        assertEquals(168f, KeyboardPosition.restore(750, 0.25f, -336f, 336f), 0f)
        assertEquals(500, KeyboardPosition.save(0f, 0f, 0f).legacy)
        assertEquals(1000, KeyboardPosition.save(500f, -336f, 336f).legacy)
        val saved = KeyboardPosition.save(-82f, -336f, 336f)
        assertEquals(378, saved.legacy)
        assertEquals(-164f, KeyboardPosition.restore(saved.legacy, saved.fraction, -672f, 672f), 0.01f)
    }
}
