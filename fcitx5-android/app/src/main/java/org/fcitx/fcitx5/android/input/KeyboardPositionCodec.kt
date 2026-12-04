package org.fcitx.fcitx5.android.input

import kotlin.math.roundToInt

/** Normalized position compatible with the existing 0..1000 integer preferences. */
internal object KeyboardPositionCodec {
    fun encode(value: Float, min: Float, max: Float): Float {
        if (max <= min) return 500f
        // Rounding to a 1000-step grid at every save accumulates visible drift.
        // Keep subpixel precision; callers still write the rounded legacy value.
        return ((value - min) / (max - min) * 1000f).coerceIn(0f, 1000f)
    }

    fun decode(min: Float, max: Float, legacy: Int, precise: Float?): Float {
        if (max <= min) return min
        val stored = precise?.takeIf { it.isFinite() && it in 0f..1000f && it.roundToInt() == legacy }
            ?: legacy.coerceIn(0, 1000).toFloat()
        return min + (max - min) * stored / 1000f
    }
}
