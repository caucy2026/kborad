package org.fcitx.fcitx5.android.input

/** Geometry policy separated from Android Views for boundary regression tests. */
internal object KeyboardBlankDragGeometry {
    fun containsRounded(x: Float, y: Float, width: Float, height: Float, radius: Float): Boolean {
        if (x < 0 || y < 0 || x >= width || y >= height) return false
        val r = radius.coerceAtLeast(0f).coerceAtMost(minOf(width, height) / 2f)
        val dx = x - x.coerceIn(r, width - r)
        val dy = y - y.coerceIn(r, height - r)
        return dx * dx + dy * dy <= r * r
    }

    fun enabled(minimal: Boolean, floating: Boolean, resizing: Boolean): Boolean =
        minimal || (floating && !resizing)

    fun footerMargin(height: Int, contentBottom: Int, barHeight: Int, clearance: Int): Int? {
        val gap = height - contentBottom
        return if (contentBottom > 0 && barHeight > 0 && gap >= barHeight + 2 * clearance)
            (gap - barHeight) / 2 else null
    }
}
