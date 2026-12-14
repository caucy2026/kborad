package org.fcitx.fcitx5.android.input

import kotlin.math.roundToInt

/** Preserve the original per-mille coordinate for old releases, but don't
 * feed its rounding error back into the next drag after every mode change. */
internal data class KeyboardPosition(val legacy: Int, val fraction: Float) {
    companion object {
        private const val SCALE = 1000

        fun save(value: Float, min: Float, max: Float): KeyboardPosition {
            val fraction = if (max > min) ((value - min) / (max - min)).coerceIn(0f, 1f) else 0.5f
            return KeyboardPosition((fraction * SCALE).roundToInt(), fraction)
        }

        fun restore(legacy: Int, fraction: Float, min: Float, max: Float): Float {
            // A downgrade may have moved the panel by writing only the old key.
            val current = if (fraction in 0f..1f && (fraction * SCALE).roundToInt() == legacy)
                fraction else legacy.coerceIn(0, SCALE).toFloat() / SCALE
            return min + (max - min) * current
        }
    }
}
