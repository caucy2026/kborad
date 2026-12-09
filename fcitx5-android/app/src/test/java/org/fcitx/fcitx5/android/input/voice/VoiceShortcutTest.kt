package org.fcitx.fcitx5.android.input.voice

import org.junit.Assert.*
import org.junit.Test

class VoiceShortcutTest {
    private val matcher = VoiceShortcutMatcher()
    private var binding: VoiceShortcut? = VoiceShortcut.DEFAULT
    private fun down(key: Int = 114, mods: Int = 1, device: Int = 1, time: Long = 10, repeat: Int = 0) =
        matcher.onKey(binding, key, mods, device, true, repeat, time)
    private fun up(key: Int = 114, mods: Int = 0, device: Int = 1, time: Long = 100, canceled: Boolean = false) =
        matcher.onKey(binding, key, mods, device, false, 0, time, canceled)

    @Test fun defaultIsRightCtrlAndRoundTrips() {
        assertEquals(VoiceShortcut(114), VoiceShortcut.DEFAULT)
        assertEquals(VoiceShortcut.DEFAULT, VoiceShortcut.decode(VoiceShortcut.DEFAULT.encode()))
    }
    @Test fun startsAt300msOnlyWhileHeld() {
        assertEquals(VoiceShortcutMatcher.Result(arm = true), down())
        assertFalse(matcher.onHoldTimeout(309)); assertTrue(matcher.onHoldTimeout(310))
        assertFalse(matcher.onHoldTimeout(311)); assertTrue(up(time = 1000).release)
        assertFalse(up(time = 1001).release)
    }
    @Test fun shortTapNeverStartsOrCommits() {
        down(); assertTrue(up().cancel); assertFalse(matcher.onHoldTimeout(310))
    }
    @Test fun releasedBeforeDelayedTimerCannotStart() {
        down(); assertFalse(up(time = 1000).release); assertFalse(matcher.onHoldTimeout(2000))
    }
    @Test fun longHoldIsSupported() {
        down(); assertTrue(matcher.onHoldTimeout(310)); assertTrue(up(time = 5000).release)
    }
    @Test fun leftCtrlDoesNotActivateDefault() { assertFalse(down(113).arm); assertFalse(matcher.onHoldTimeout(400)) }
    @Test fun copyChordBeforeThresholdCancelsWithoutEatingEdges() {
        down(); val copy = down(31)
        assertTrue(copy.cancel); assertFalse(copy.consumed)
        assertFalse(matcher.onHoldTimeout(400)); assertFalse(up(31, mods = 1).consumed)
        assertFalse(up().release)
    }
    @Test fun copyChordAfterThresholdCancelsNotCommits() {
        down(); matcher.onHoldTimeout(400); assertTrue(down(31).cancel); assertFalse(up().release)
    }
    @Test fun preheldKeyPreventsCtrlHold() {
        down(29, mods = 0); assertFalse(down().arm); assertFalse(matcher.onHoldTimeout(400))
    }
    @Test fun shiftChordDoesNotArm() { assertFalse(down(mods = 5).arm) }
    @Test fun extraModifierCancelsPending() { down(); assertTrue(down(59, mods = 5).cancel) }
    @Test fun canceledReleaseNeverCommits() {
        down(); matcher.onHoldTimeout(400); assertTrue(up(canceled = true).cancel)
    }
    @Test fun repeatedDownDoesNotRestartTimerOrSession() {
        down(); assertFalse(down(repeat = 1).arm)
        assertTrue(matcher.onHoldTimeout(310)); assertFalse(down(repeat = 2).arm)
        assertFalse(matcher.onHoldTimeout(1000)); assertTrue(up(time = 1200).release)
    }
    @Test fun duplicateInitialDownDoesNotRearm() { down(); assertFalse(down().arm) }
    @Test fun resetClearsTimerAndLateRelease() {
        down(); matcher.reset(); assertFalse(matcher.onHoldTimeout(400)); assertFalse(up().release)
    }
    @Test fun disabledPassesAllKeys() { binding = null; assertFalse(down().arm); assertFalse(up().consumed) }
    @Test fun otherDeviceReleaseCannotStop() {
        down(); matcher.onHoldTimeout(400); assertFalse(up(device = 2).release); assertTrue(up(time = 500).release)
    }
    @Test fun otherDeviceTypingCancels() { down(); assertTrue(down(29, device = 2, mods = 0).cancel) }
    private fun armCombo() {
        binding = VoiceShortcut(50, 3)
        assertFalse(down(113).arm); assertFalse(down(57, mods = 3).arm)
        assertEquals(VoiceShortcutMatcher.Result(consumed = true, arm = true), down(50, mods = 3))
    }
    @Test fun comboConsumesMainKeyAndRepeat() {
        armCombo(); assertTrue(down(50, mods = 3, repeat = 1).consumed)
        assertTrue(matcher.onHoldTimeout(310))
        assertEquals(VoiceShortcutMatcher.Result(consumed = true, release = true), up(50, mods = 3, time = 1000))
    }
    @Test fun releasingRequiredModifierFirstStopsOnce() {
        armCombo(); matcher.onHoldTimeout(310); assertTrue(up(113, mods = 2, time = 500).release)
        val main = up(50, mods = 2, time = 600)
        assertTrue(main.consumed); assertFalse(main.release)
    }
    @Test fun releasingRequiredModifierDuringDelayCancels() {
        armCombo(); assertTrue(up(57, mods = 1).cancel); assertFalse(matcher.onHoldTimeout(400))
        assertTrue(up(50).consumed)
    }
    @Test fun unrelatedModifierFromOtherDeviceCannotStop() {
        armCombo(); matcher.onHoldTimeout(400); assertFalse(up(113, device = 2).release)
        assertTrue(up(50, time = 500).release)
    }
    @Test fun comboRequiresExactModifiers() {
        binding = VoiceShortcut(50, 3)
        assertFalse(down(50, mods = 1).arm); up(50); assertFalse(down(50, mods = 7).arm)
    }
    @Test fun functionKeyUsesSameHoldRule() {
        binding = VoiceShortcut(132)
        assertTrue(down(132, mods = 0).arm); assertTrue(matcher.onHoldTimeout(310))
        assertTrue(up(132, time = 500).release)
    }
    @Test fun shortcutCannotArmWithUnrelatedKeyHeld() {
        binding = VoiceShortcut(132); down(29, mods = 0); assertFalse(down(132, mods = 0).arm)
    }
    @Test fun rejectsDangerousAndCommonEditingKeys() {
        for (key in listOf(3, 4, 24, 25, 26, 29, 62, 66, 67, 111, 59)) assertFalse(VoiceShortcut(key).isValid())
        for (key in listOf(29, 31, 50, 52, 53, 54, 62)) assertFalse(VoiceShortcut(key, 1).isValid())
        assertFalse(VoiceShortcut(134, 2).isValid()); assertFalse(VoiceShortcut(50, 4).isValid())
        assertFalse(VoiceShortcut(50, 8).isValid())
    }
    @Test fun acceptsUsefulCombinationsAndRejectsCorruptStorage() {
        assertTrue(VoiceShortcut(50, 3).isValid()); assertTrue(VoiceShortcut(29, 7).isValid())
        for (value in listOf(null, "", "oops", "114", "114:0:1", "29:0", "50:-1")) assertNull(VoiceShortcut.decode(value))
    }
    @Test fun hundredHoldsStartAndStopExactlyOnceEach() {
        repeat(100) {
            assertTrue(down(time = it * 1000L).arm)
            assertTrue(matcher.onHoldTimeout(it * 1000L + 300))
            assertTrue(up(time = it * 1000L + 800).release)
        }
    }
}
