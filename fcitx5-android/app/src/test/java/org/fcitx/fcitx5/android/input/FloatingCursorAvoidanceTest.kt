package org.fcitx.fcitx5.android.input

import org.junit.Assert.*
import org.junit.Test

class FloatingCursorAvoidanceTest {
    // Screen origin of the IME is (0,80). Local caret is (8,20..69).
    private fun h730(left: Int, top: Int, translated: Boolean = true): FloatPosition {
        val safe = FloatBox(left - 96f, top - 128f, left + 96f, top + 17f)
        return floatingPosition(1920, 1104, FloatBox(504f, 151f, 1291f, 850f), safe, 16f,
            if (translated) FloatPosition(8f, 44.5f) else null)
    }

    @Test fun doubleTranslatedMarkersOnAndroid12ClearAllFiveRealCarets() {
        // Mapped X/Y and actual screen X/Y from the device's EditText notifier.
        for ((x, y, realX, realY) in listOf(
            listOf(1786, 1010, 897, 555), listOf(1786, 350, 897, 225),
            listOf(1786, 1660, 897, 880), listOf(1038, 1010, 523, 555),
            listOf(2530, 1010, 1269, 555)
        )) {
            val p = h730(x, y)
            assertTrue("still covering $realX,$realY at $p",
                p.x >= realX + 96 || p.x + 787 <= realX - 96 ||
                p.y + 80 >= realY + 97 || p.y + 779 <= realY - 48)
        }
    }

    @Test fun unverifiedDeviceOrUncoveredEstimateStaysPut() {
        assertEquals(FloatPosition(504f, 151f), h730(1786, 1010, translated = false))
        assertEquals(FloatPosition(504f, 151f), h730(212, 158))
        assertEquals(h730(1269, 555, false), h730(1269, 555))
    }

    @Test fun fallbackNeverCoversAnOriginallyClearReportedCaret() {
        // A speculative rightward move would cover the real, initially clear marker.
        val p = h730(1450, 650)
        assertTrue(p.x + 787 <= 1354 || p.y + 779 <= 602 || p.y + 80 >= 747)
    }

    private val panel = FloatBox(300f, 250f, 700f, 550f)
    private fun place(safe: FloatBox, box: FloatBox = panel) =
        floatingPosition(1000, 800, box, safe, 8f)

    @Test fun shortestMoveClearsEachEdge() {
        assertEquals(FloatPosition(300f, 310f), place(FloatBox(450f, 235f, 550f, 310f)))
        assertEquals(FloatPosition(300f, 200f), place(FloatBox(450f, 500f, 550f, 560f)))
        assertEquals(FloatPosition(350f, 250f), place(FloatBox(280f, 350f, 350f, 400f)))
        assertEquals(FloatPosition(250f, 250f), place(FloatBox(650f, 350f, 750f, 400f)))
    }

    @Test fun nearTiePrefersVerticalButNotAtLargeCost() {
        assertEquals(FloatPosition(300f, 305f), place(FloatBox(250f, 230f, 350f, 305f)))
        assertEquals(FloatPosition(350f, 250f), place(FloatBox(250f, 230f, 350f, 315f)))
    }

    @Test fun noImprovementOrBadGeometryLeavesPanelAlone() {
        val original = FloatPosition(300f, 250f)
        assertEquals(original, place(FloatBox(700f, 320f, 750f, 400f)))
        assertEquals(original, place(FloatBox(-50f, 0f, 1050f, 800f)))
        assertEquals(original, place(FloatBox(Float.NaN, 0f, 350f, 300f)))
        assertEquals(original, place(FloatBox(320f, 300f, 320f, 310f)))
    }

    @Test fun constrainedPanelUsesBestCornerWithoutLeavingRoot() {
        val large = FloatBox(50f, 50f, 950f, 750f)
        assertEquals(FloatPosition(100f, 100f), place(FloatBox(60f, 70f, 150f, 150f), large))
        assertEquals(FloatPosition(0f, 0f), place(FloatBox(860f, 660f, 960f, 760f), large))
    }

    @Test fun requestExpiresIsCancellableAndCannotBeReplayed() {
        val once = FloatingCursorRequest(1000)
        assertTrue(once.consume(1199))
        assertFalse(once.consume(1199))
        assertFalse(FloatingCursorRequest(1000).consume(1201))
        assertFalse(FloatingCursorRequest(1000).apply { cancel() }.consume(1010))
    }

    @Test fun onlyFreshVisibleSameDisplayMarkersGetPadding() {
        fun safe(editor: Int?, ime: Int?, visible: Boolean = true, bottom: Float = 150f) =
            cursorProtection(editor, ime, visible, 100f, 120f, 100f, bottom, 48, 24)
        assertNull(safe(null, 0))
        assertNull(safe(0, null))
        assertNull(safe(0, 2))
        assertNull(safe(-1, -1))
        assertNull(safe(0, 0, false))
        assertNull(safe(2, 2, bottom = Float.NaN))
        assertNull(safe(0, 0, bottom = 120f))
        assertEquals(FloatBox(52f, 96f, 148f, 174f), safe(2, 2))
    }

    @Test fun onlyNewEditorOrNewShowStartsAvoidance() {
        assertTrue(shouldAvoidOnStart(wasVisible = false, restarting = true))
        assertTrue(shouldAvoidOnStart(wasVisible = true, restarting = false))
        assertFalse(shouldAvoidOnStart(wasVisible = true, restarting = true))
    }

    @Test fun widthProtectsBothCornerAndPickerEvenWithOldPreferences() {
        // H730 at 320 dpi: right of center = 112 + 224 px; reserve corner or picker plus 8 px.
        val normal = floatingWidthRange(1920, 224, 48, 8)
        val overlay = floatingWidthRange(1920, 224, 156, 8)
        assertEquals(41, 35.coerceIn(normal))
        assertEquals(42, 42.coerceIn(normal))
        assertEquals(53, 35.coerceIn(overlay))
        assertEquals(65, 99.coerceIn(overlay))
        assertEquals(40, floatingWidthRange(2400, 168, 36, 6).first)
        assertEquals(65..65, floatingWidthRange(720, 224, 156, 8))
    }

    @Test fun oversizeOnlyFreezesTheConstrainedAxis() {
        val tall = FloatBox(300f, -50f, 700f, 850f)
        assertEquals(FloatPosition(350f, -50f), place(FloatBox(280f, 350f, 350f, 400f), tall))
        val wide = FloatBox(-100f, 250f, 1100f, 550f)
        assertEquals(FloatPosition(-100f, 310f), place(FloatBox(450f, 235f, 550f, 310f), wide))
    }

    @Test fun compactFooterNeverReachesPickerWhenWidthCapBinds() {
        for (screen in listOf(720, 1440, 1920)) {
            val panel = screen * floatingWidthRange(screen, 224, 156, 8).first / 100
            val control = floatingControlWidth(panel, 224, 156, 8)
            assertTrue(control > 0)
            assertTrue(3 * control + 2 * (156 + 8) <= panel)
            if (screen == 1920) assertEquals(224, control)
        }
    }

    @Test fun temporaryPositionRequiresActualDragAndReleaseToSaveOrDock() {
        assertFalse(commitFloatingDrag(true, true, false))
        assertFalse(commitFloatingDrag(true, false, true))
        assertTrue(commitFloatingDrag(true, true, true))
        assertTrue(commitFloatingDrag(false, true, false))
    }

    @Test fun mismatchedLateOrMissingSelectionIsIgnored() {
        val b = FloatingCursorRequest(1000, 2, 7)
        assertFalse(b.matches(0, 0))
        assertFalse(b.matches(-1, -1))
        assertFalse(b.matches(7, 8))
        assertTrue(b.matches(7, 7))
    }

    @Test fun nextFieldCanApplyWithoutAnotherWindowShownCallback() {
        // Same host-JVM construction as LateCursorCallbackTest; no framework window or drawing.
        val unsafe = sun.misc.Unsafe::class.java.getDeclaredField("theUnsafe").let {
            it.isAccessible = true
            it.get(null) as sun.misc.Unsafe
        }
        val view = unsafe.allocateInstance(InputView::class.java) as InputView
        val a = FloatingCursorRequest(1000)
        val b = FloatingCursorRequest(1010)
        InputView::class.java.getDeclaredField("cursorRequest").apply {
            isAccessible = true
            set(view, b)
        }
        assertFalse(view.takeFloatingCursor(a, 1020, shown = true))
        assertTrue(view.takeFloatingCursor(b, 1030, shown = true))
        assertFalse(view.takeFloatingCursor(b, 1040, shown = true))
    }
}
