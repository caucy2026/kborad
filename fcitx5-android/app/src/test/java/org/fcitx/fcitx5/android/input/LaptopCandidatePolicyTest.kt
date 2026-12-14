package org.fcitx.fcitx5.android.input

import org.junit.Assert.*
import org.junit.Test

class LaptopCandidatePolicyTest {
    @Test fun hiddenVirtualAndSensitiveEditorsNeverExposeRetainedCandidates() {
        assertFalse(LaptopCandidatePolicy.showContent(false, true, false, true, true))
        assertFalse(LaptopCandidatePolicy.showContent(true, false, true, true, true))
        assertFalse(LaptopCandidatePolicy.showContent(true, true, true, false, true))
        assertTrue(LaptopCandidatePolicy.showContent(true, true, true, true, true))
        assertTrue(LaptopCandidatePolicy.showContent(false, true, true, true, true))
    }
    @Test fun badgeRequiresLiveEditorAndLaptopModeOutsideVoiceInput() {
        assertTrue(LaptopCandidatePolicy.showBadge(true, true, false))
        assertFalse(LaptopCandidatePolicy.showBadge(true, true, true))
        assertFalse(LaptopCandidatePolicy.showBadge(true, false, false))
        assertFalse(LaptopCandidatePolicy.showBadge(false, true, false))
    }
    @Test fun popupFlipsAboveCursorAndClampsLeftAndTop() {
        assertEquals(Pair(700f, 600f), LaptopCandidatePolicy.position(950f, 760f, 720f, 300f, 120f, 1000f, 800f, 40f))
        assertEquals(Pair(0f, 0f), LaptopCandidatePolicy.position(-30f, -5f, -20f, 100f, 60f, 1000f, 800f, 40f))
        assertEquals(Pair(200f, 130f), LaptopCandidatePolicy.position(200f, 130f, 100f, 300f, 120f, 1000f, 800f, 40f))
    }
    @Test fun oversizedPopupNeverGetsNegativePosition() {
        assertEquals(Pair(0f, 0f), LaptopCandidatePolicy.position(10f, 30f, 10f, 1200f, 900f, 1000f, 800f, 40f))
    }
}
