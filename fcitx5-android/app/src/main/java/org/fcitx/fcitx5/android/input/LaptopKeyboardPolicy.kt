package org.fcitx.fcitx5.android.input

internal class LaptopKeyboardPolicy {
    private var wasActive = false
    private var previousVirtual = true

    fun update(active: Boolean, currentVirtual: Boolean): Boolean {
        if (active && !wasActive) previousVirtual = currentVirtual
        val result = when {
            active -> false
            wasActive -> previousVirtual
            else -> currentVirtual
        }
        wasActive = active
        return result
    }

    companion object {
        fun canUpdateEngine(bound: Boolean, visibleEditor: Boolean, overlayActive: Boolean): Boolean =
            bound && visibleEditor && !overlayActive
        fun shouldResetForConfiguration(laptop: Boolean, diff: Int, hardwareMask: Int): Boolean =
            !laptop || (diff and hardwareMask.inv()) != 0
        fun isActive(modeEnabled: Boolean, keyboardReady: Boolean): Boolean = modeEnabled && keyboardReady
        fun matchesKeyboard(name: String, alphabetic: Boolean, keyboardSource: Boolean): Boolean =
            name == "KEMI Laptop Keyboard" && alphabetic && keyboardSource
    }
}
