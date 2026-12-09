package org.fcitx.fcitx5.android.input.voice

/** Android key-code values; no Android calls so matching can be tested on the JVM. */
internal data class VoiceShortcut(val key: Int, val modifiers: Int = 0) {
    fun encode() = "$key:$modifiers"

    fun isValid(): Boolean {
        if (modifiers and (CTRL or ALT or SHIFT).inv() != 0) return false
        if (modifiers == 0) return key == LEFT_CTRL || key == RIGHT_CTRL || key in 131..142
        if (modifiers and (CTRL or ALT) == 0) return false
        if (key !in 29..54 && key !in 7..16 && key !in 131..142) return false
        // Preserve editing, language and common window-management shortcuts.
        if (modifiers and CTRL != 0 && modifiers and ALT == 0 &&
            key in setOf(29, 31, 50, 52, 53, 54)) return false // A C V X Y Z
        if (modifiers and ALT != 0 && key == 134) return false // Alt+F4
        return true
    }

    companion object {
        const val CTRL = 1
        const val ALT = 2
        const val SHIFT = 4
        const val LEFT_CTRL = 113
        const val RIGHT_CTRL = 114
        val DEFAULT = VoiceShortcut(RIGHT_CTRL)
        fun decode(value: String?): VoiceShortcut? {
            val parts = value?.split(':') ?: return null
            if (parts.size != 2) return null
            return VoiceShortcut(parts[0].toIntOrNull() ?: return null,
                parts[1].toIntOrNull() ?: return null).takeIf { it.isValid() }
        }
    }
}

/** Only the matched non-modifier key is consumed. Ctrl edges still reach normal shortcuts. */
internal class VoiceShortcutMatcher {
    data class Result(val consumed: Boolean = false, val arm: Boolean = false,
                      val release: Boolean = false, val cancel: Boolean = false)
    private data class Press(val key: Int, val device: Int)
    private var pending: Press? = null
    private var binding: VoiceShortcut? = null
    private var deadline = 0L
    private var started = false
    private val held = mutableSetOf<Press>()
    private val consumed = mutableSetOf<Press>()
    val pendingHold: Boolean get() = pending != null

    fun reset() {
        clearPending()
        held.clear()
        consumed.clear()
    }

    private fun clearPending() {
        pending = null
        binding = null
        started = false
    }

    /** Called by one cancellable main-thread timer, never by key repeat events. */
    fun onHoldTimeout(time: Long): Boolean {
        if (pending == null || started || time < deadline) return false
        started = true
        return true
    }

    fun onKey(shortcut: VoiceShortcut?, key: Int, modifiers: Int, device: Int,
              down: Boolean, repeat: Int, time: Long, canceled: Boolean = false): Result {
        val press = Press(key, device)
        if (!down) {
            held.remove(press)
            val eat = consumed.remove(press)
            val requiredModifierReleased = pending?.device == device &&
                modifierBit(key).let { it != 0 && (binding?.modifiers ?: 0) and it != 0 }
            if (pending == press || requiredModifierReleased) {
                val released = started && !canceled
                clearPending()
                return Result(consumed = eat, release = released, cancel = !released)
            }
            return Result(consumed = eat)
        }
        if (press in consumed) return Result(consumed = true)
        if (repeat != 0 || press in held) return Result()
        val wasEmpty = held.isEmpty()
        held.add(press)
        // Any further key converts the gesture into ordinary typing/a chord, even after start.
        if (pending != null) {
            clearPending()
            return Result(cancel = true)
        }
        if (shortcut == null || shortcut.key != key) return Result()
        if (key == VoiceShortcut.LEFT_CTRL || key == VoiceShortcut.RIGHT_CTRL) {
            if (shortcut.modifiers != 0 || !wasEmpty ||
                modifiers and VoiceShortcut.CTRL.inv() != 0) return Result()
        } else {
            if (modifiers != shortcut.modifiers) return Result()
            // Do not start a shortcut while unrelated keys are already held.
            if (held.any { it != press && (it.device != device ||
                    modifierBit(it.key) == 0 || shortcut.modifiers and modifierBit(it.key) == 0) }) return Result()
            consumed.add(press)
        }
        pending = press
        binding = shortcut
        deadline = time + HOLD_MS
        return Result(consumed = press in consumed, arm = true)
    }

    companion object {
        const val HOLD_MS = 300L
        private fun modifierBit(key: Int): Int = when (key) {
            113, 114 -> VoiceShortcut.CTRL
            57, 58 -> VoiceShortcut.ALT
            59, 60 -> VoiceShortcut.SHIFT
            else -> 0
        }
    }
}
