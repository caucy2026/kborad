package org.fcitx.fcitx5.android.input.keyboard

import android.view.MotionEvent

/** Own the whole original event stream, before Android can split it between child buttons. */
internal class MinimalKeyboardDragSession {
    private var dragging = false

    fun ownsEvent(action: Int, isDragOrigin: () -> Boolean): Boolean {
        if (action == MotionEvent.ACTION_DOWN) dragging = isDragOrigin()
        val owns = dragging
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) reset()
        return owns
    }

    fun reset() {
        dragging = false
    }
}
