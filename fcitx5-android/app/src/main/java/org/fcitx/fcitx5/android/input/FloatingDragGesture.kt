package org.fcitx.fcitx5.android.input

/** Tracks raw-screen displacement, so moving the view cannot feed back into touch deltas. */
internal class FloatingDragGesture(private val touchSlop: Float) {
    private var startX = 0f
    private var startY = 0f
    private var activePointerId: Int? = null
    var dragging = false
        private set

    fun begin(x: Float, y: Float, pointerId: Int = 0) {
        startX = x
        startY = y
        activePointerId = pointerId
        dragging = false
    }

    fun move(x: Float, y: Float, pointerId: Int = 0): Pair<Float, Float>? {
        if (activePointerId != pointerId) return null
        val dx = x - startX
        val dy = y - startY
        if (!dragging && dx * dx + dy * dy <= touchSlop * touchSlop) return null
        dragging = true
        return dx to dy
    }

    fun end() {
        activePointerId = null
        dragging = false
    }

    /** UP can carry a later coordinate than the last sampled MOVE. CANCEL must not call this. */
    fun finish(x: Float, y: Float, pointerId: Int): Pair<Float, Float>? {
        if (activePointerId != pointerId) return null
        val displacement = move(x, y, pointerId)
        end()
        return displacement
    }

    fun endPointer(pointerId: Int): Boolean {
        if (activePointerId != pointerId) return false
        end()
        return true
    }
}
