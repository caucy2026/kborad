package org.fcitx.fcitx5.android.input.bar.ui.idle

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IdleUiVisibilityPolicyTest {
    @Test
    fun shortcutsReplaceIdleControlsButNeverHideVoiceOrTheEditorNumberRow() {
        assertTrue(IdleUiVisibilityPolicy.showShortcuts(true, false, false))
        assertFalse(IdleUiVisibilityPolicy.showShortcuts(true, true, false))
        assertFalse(IdleUiVisibilityPolicy.showShortcuts(true, false, true))
        assertFalse(IdleUiVisibilityPolicy.showShortcuts(false, false, false))
    }

    @Test
    fun globalKeyboardStillShowsFreshClipboardSuggestion() {
        assertTrue(IdleUiVisibilityPolicy.showAnimator(desktopQuietMode = true, clipboard = true))
    }

    @Test
    fun globalKeyboardKeepsOtherIdleControlsQuiet() {
        assertFalse(IdleUiVisibilityPolicy.showAnimator(desktopQuietMode = true, clipboard = false))
        assertTrue(IdleUiVisibilityPolicy.showAnimator(desktopQuietMode = false, clipboard = false))
    }
}
