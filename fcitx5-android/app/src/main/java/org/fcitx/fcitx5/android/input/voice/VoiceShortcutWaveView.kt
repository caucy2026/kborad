package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/** Listening-state animation, not a measured microphone volume meter. No audio access. */
internal class VoiceShortcutWaveView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(44, 119, 210)
        strokeCap = Paint.Cap.ROUND
    }
    var listening = false
        set(value) { field = value; invalidate() }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val spacing = width / 25f
        paint.strokeWidth = minOf(spacing * 0.38f, resources.displayMetrics.density * 4)
        paint.alpha = if (listening) 255 else 90
        val phase = SystemClock.uptimeMillis() / 180.0
        for (i in 0 until 23) {
            val heightFraction = if (listening)
                (0.20 + 0.70 * (0.5 + 0.5 * sin(phase + i * 0.65))).toFloat() else 0.12f
            val half = height * heightFraction / 2
            val x = spacing * (i + 1.5f)
            canvas.drawLine(x, height / 2f - half, x, height / 2f + half, paint)
        }
        if (listening && isAttachedToWindow) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        listening = false
        super.onDetachedFromWindow()
    }
}
