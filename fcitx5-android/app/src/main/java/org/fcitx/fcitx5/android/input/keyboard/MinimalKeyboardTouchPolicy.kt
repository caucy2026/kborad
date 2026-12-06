package org.fcitx.fcitx5.android.input.keyboard

/** Only DOWN in visible blank space may start a drag; button keycaps stay input targets. */
internal object MinimalKeyboardTouchPolicy {
    data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float)
    fun canStartDrag(x: Float, y: Float, width: Float, height: Float, controls: List<Area>): Boolean =
        x >= 0 && y >= 0 && x < width && y < height && controls.none {
            x >= it.left && x < it.right && y >= it.top && y < it.bottom
        }
}
