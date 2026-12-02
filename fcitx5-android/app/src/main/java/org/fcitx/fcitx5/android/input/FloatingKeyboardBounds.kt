package org.fcitx.fcitx5.android.input

/** One navigation-safe coordinate range for moving, persisting and restoring the panel. */
internal object FloatingKeyboardBounds {
    fun verticalRange(parentHeight: Int, panelHeight: Int, navigationInset: Int, cornerInset: Int): Pair<Float, Float> {
        val max = (-(navigationInset.coerceAtLeast(0) + cornerInset.coerceAtLeast(0))).toFloat()
        val min = -(parentHeight - panelHeight).coerceAtLeast(0).toFloat() + cornerInset.coerceAtLeast(0)
        // Keep the footer reachable even while a layout frame reports a too-short parent.
        return min.coerceAtMost(max) to max
    }
}
