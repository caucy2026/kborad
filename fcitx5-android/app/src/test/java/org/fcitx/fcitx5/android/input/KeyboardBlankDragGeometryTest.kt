package org.fcitx.fcitx5.android.input

import org.junit.Assert.*
import org.junit.Test

class KeyboardBlankDragGeometryTest {
    @Test fun transparentRoundedCornersDoNotStartDrag() {
        for ((x,y) in listOf(1f to 1f, 639f to 1f, 1f to 319f, 639f to 319f)) {
            assertFalse(KeyboardBlankDragGeometry.containsRounded(x,y,640f,320f,48f))
        }
        assertTrue(KeyboardBlankDragGeometry.containsRounded(320f,1f,640f,320f,48f))
        assertTrue(KeyboardBlankDragGeometry.containsRounded(30f,30f,640f,320f,48f))
        assertFalse(KeyboardBlankDragGeometry.containsRounded(-1f,160f,640f,320f,48f))
    }
    @Test fun minimalStillDragsWithAStaleFloatingResizeFlag() {
        assertTrue(KeyboardBlankDragGeometry.enabled(true,false,true))
        assertFalse(KeyboardBlankDragGeometry.enabled(false,true,true))
        assertTrue(KeyboardBlankDragGeometry.enabled(false,true,false))
        assertFalse(KeyboardBlankDragGeometry.enabled(false,false,false))
    }
    @Test fun footerNeverDrawsOnTheKeysWhenBottomSpaceIsAbsent() {
        assertNull(KeyboardBlankDragGeometry.footerMargin(224,224,16,8))
        assertNull(KeyboardBlankDragGeometry.footerMargin(224,210,16,8))
    }
    @Test fun footerCentersTheSameBarInAvailableSpaceWithoutChangingThePanel() {
        assertEquals(40,KeyboardBlankDragGeometry.footerMargin(320,224,16,8))
        assertEquals(12,KeyboardBlankDragGeometry.footerMargin(264,224,16,8))
        assertEquals(8,KeyboardBlankDragGeometry.footerMargin(256,224,16,8))
    }
}
