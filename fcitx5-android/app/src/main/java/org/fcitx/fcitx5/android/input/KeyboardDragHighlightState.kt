package org.fcitx.fcitx5.android.input

/** Visual feedback only; never owns or changes the drag gesture. */
internal class KeyboardDragHighlightState(private val render: (Boolean) -> Unit) {
    private var active = false

    fun setActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        render(active)
    }
}
