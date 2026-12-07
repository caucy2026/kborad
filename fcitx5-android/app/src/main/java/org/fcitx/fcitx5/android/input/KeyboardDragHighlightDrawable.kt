package org.fcitx.fcitx5.android.input

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/** Paint-only decoration: no padding, layout, touch target or external glow. */
internal class KeyboardDragHighlightDrawable(
    private val density: Float,
    private val cornerRadius: Float = 0f,
    private val handle: Boolean = false
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (handle) 0xFFDFEBFF.toInt() else BLUE
        style = if (handle) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val rectangle = RectF()

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        if (handle) {
            // Fit the existing footer, including the compact keyboard's shorter handle.
            val radius = minOf(16f * density, bounds.width() / 2f, bounds.height() / 2f)
            canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), radius, paint)
        } else {
            rectangle.set(bounds)
            rectangle.inset(paint.strokeWidth / 2f, paint.strokeWidth / 2f)
            val radius = (cornerRadius - paint.strokeWidth / 2f).coerceAtLeast(0f)
            canvas.drawRoundRect(rectangle, radius, radius, paint)
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object { const val BLUE = 0xFF2878F0.toInt() }
}
