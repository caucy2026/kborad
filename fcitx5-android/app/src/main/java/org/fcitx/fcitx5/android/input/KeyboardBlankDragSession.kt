package org.fcitx.fcitx5.android.input

/** Own only gestures that started in panel whitespace; never steal a key's MOVE/UP. */
internal class KeyboardBlankDragSession {
    var ownsStream = false
        private set
    var active = false
        private set

    fun begin(eligible: Boolean, pointers: Int): Boolean {
        finish()
        active = eligible && pointers == 1
        ownsStream = active
        return active
    }

    fun cancelForAdditionalPointer(): Boolean {
        val wasActive = active
        active = false
        return wasActive
    }

    fun finish() {
        active = false
        ownsStream = false
    }
}
