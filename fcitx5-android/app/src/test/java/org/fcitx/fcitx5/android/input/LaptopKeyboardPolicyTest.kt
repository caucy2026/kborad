package org.fcitx.fcitx5.android.input

import org.junit.Assert.*
import org.junit.Test

class LaptopKeyboardPolicyTest {
    @Test fun idleOrOverlayServiceMustNotChangeNativePaging() {
        assertFalse(LaptopKeyboardPolicy.canUpdateEngine(false, false, false))
        assertFalse(LaptopKeyboardPolicy.canUpdateEngine(true, false, false))
        assertFalse(LaptopKeyboardPolicy.canUpdateEngine(true, true, true))
        assertTrue(LaptopKeyboardPolicy.canUpdateEngine(true, true, false))
    }

    @Test fun laptopHardwareConfigurationKeepsCompositionButRotationStillResets() {
        assertFalse(LaptopKeyboardPolicy.shouldResetForConfiguration(true, 16, 112))
        assertFalse(LaptopKeyboardPolicy.shouldResetForConfiguration(true, 112, 112))
        assertTrue(LaptopKeyboardPolicy.shouldResetForConfiguration(true, 128, 112))
        assertTrue(LaptopKeyboardPolicy.shouldResetForConfiguration(false, 16, 112))
    }
    @Test fun onlyReadyLaptopSuppressesPanel() {
        assertTrue(LaptopKeyboardPolicy.isActive(true, true))
        assertFalse(LaptopKeyboardPolicy.isActive(false, true))
        assertFalse(LaptopKeyboardPolicy.isActive(true, false))
        assertFalse(LaptopKeyboardPolicy.isActive(false, false))
    }

    @Test fun ordinaryKeyboardsAndTouchpadDoNotActivateLaptopUi() {
        assertTrue(LaptopKeyboardPolicy.matchesKeyboard("KEMI Laptop Keyboard", true, true))
        assertFalse(LaptopKeyboardPolicy.matchesKeyboard("USB Keyboard", true, true))
        assertFalse(LaptopKeyboardPolicy.matchesKeyboard("KEMI Laptop Touchpad", true, false))
        assertFalse(LaptopKeyboardPolicy.matchesKeyboard("KEMI Laptop Keyboard", false, true))
        assertFalse(LaptopKeyboardPolicy.matchesKeyboard("KEMI Laptop Keyboard", true, false))
    }

    @Test fun leavingLaptopRestoresPreviousPresentation() {
        val state = LaptopKeyboardPolicy()
        assertFalse(state.update(true, true))
        assertFalse(state.update(true, false))
        assertTrue(state.update(false, false))
        assertFalse(state.update(true, false))
        assertFalse(state.update(false, true))
    }
}
