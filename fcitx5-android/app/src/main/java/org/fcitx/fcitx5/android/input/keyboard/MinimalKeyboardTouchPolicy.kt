package org.fcitx.fcitx5.android.input.keyboard

/** Only blank space inside this keyboard may acquire a drag gesture. */
internal object MinimalKeyboardTouchPolicy {
    data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float)

    fun canStartDrag(x: Float, y: Float, width: Float, height: Float, protectedAreas: List<Area>): Boolean {
        if (x < 0f || y < 0f || x >= width || y >= height) return false
        return protectedAreas.none { x >= it.left && x < it.right && y >= it.top && y < it.bottom }
    }
}
