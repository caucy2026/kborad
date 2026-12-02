package org.fcitx.fcitx5.android.input

import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import org.fcitx.fcitx5.android.input.keyboard.MinimalKeyboardDragSession

/** Routes blank drag areas in either mode before child pointer splitting; keys keep their stream. */
internal class MinimalDragContainer(context: Context) : ConstraintLayout(context) {
    var isDragOrigin: (MotionEvent) -> Boolean = { false }
    var onDrag: (View, MotionEvent) -> Boolean = { _, _ -> false }
    private val dragSession = MinimalKeyboardDragSession()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val ownsDrag = dragSession.ownsEvent(event.actionMasked) {
            isDragOrigin(event) && onDrag(this, event)
        }
        if (ownsDrag) {
            if (event.actionMasked != MotionEvent.ACTION_DOWN) onDrag(this, event)
            return true
        }
        return super.dispatchTouchEvent(event)
    }

    fun resetDrag() = dragSession.reset()

    override fun onDetachedFromWindow() {
        resetDrag()
        super.onDetachedFromWindow()
    }
}
