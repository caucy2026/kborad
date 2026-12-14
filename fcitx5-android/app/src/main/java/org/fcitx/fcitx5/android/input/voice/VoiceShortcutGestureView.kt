package org.fcitx.fcitx5.android.input.voice

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.animation.LinearInterpolator
import org.fcitx.fcitx5.android.R
import kotlin.math.min


/** Settings-style demonstration: approach the key, hold while speaking, then release. */
internal class VoiceShortcutGestureView(
    context: Context, private val label: String, shortcut: VoiceShortcut, dark: Boolean
) : View(context) {
    private val edge = if (dark) 0xff9da5b0.toInt() else 0xffaab1bb.toInt()
    private val surface = if (dark) 0xff292e35.toInt() else 0xfff6f8fa.toInt()
    private val keyColor = if (dark) 0xff3b424c.toInt() else 0xffe6eaee.toInt()
    private val accent = if (dark) 0xff9ec3ff.toInt() else 0xff356dcc.toInt()
    private val legend = if (dark) 0xff87919e.toInt() else 0xffa6b0ba.toInt()
    private data class Keycap(val left: Float, val right: Float, val text: String, val active: Boolean = false)
    private data class Panel(val left: Float, val right: Float, val cropLeft: Float,
                             val upper: List<Keycap>, val lower: List<Keycap>)

    private val altKey = context.getString(R.string.voice_hint_key_alt)
    private val spaceKey = context.getString(R.string.voice_hint_key_space)
    private val panels = if (shortcut.modifiers == 0) listOf(singleKeyPanel(shortcut)) else chordPanels(shortcut)

    private fun singleKeyPanel(shortcut: VoiceShortcut): Panel {
        val key = shortcut.key
        val leftSide = key == VoiceShortcut.LEFT_CTRL || key == VoiceShortcut.LEFT_ALT
        val row = resources.getStringArray(if (leftSide) R.array.voice_hint_key_row_left else R.array.voice_hint_key_row_right)
        var x = 18f
        val upper = row.mapIndexed { i, text ->
            val width = if (i == (if (leftSide) 0 else row.lastIndex)) 62f else 41f
            Keycap(x, x + width, text).also { x += width + 4f }
        }
        val lower = when (key) {
            VoiceShortcut.LEFT_CTRL, VoiceShortcut.LEFT_ALT -> listOf(
                Keycap(39f, 109f, context.getString(R.string.voice_shortcut_left_ctrl), key == VoiceShortcut.LEFT_CTRL),
                Keycap(113f, 148f, altKey, key == VoiceShortcut.LEFT_ALT), Keycap(152f, 259f, spaceKey))
            VoiceShortcut.RIGHT_CTRL, VoiceShortcut.RIGHT_ALT, VoiceShortcut.SPACE -> listOf(
                Keycap(22f, 146f, spaceKey, key == VoiceShortcut.SPACE),
                Keycap(150f, 185f, altKey, key == VoiceShortcut.RIGHT_ALT),
                Keycap(189f, 259f, context.getString(R.string.voice_shortcut_right_ctrl), key == VoiceShortcut.RIGHT_CTRL))
            else -> listOf(Keycap(22f, 111f, spaceKey), Keycap(115f, 185f, label, true), Keycap(189f, 259f, altKey))
        }
        return Panel(17f, 267f, 31f, upper, lower)
    }

    private fun chordPanels(shortcut: VoiceShortcut): List<Panel> {
        val modifiers = VoiceShortcutSettings.modifierLabels(context, shortcut.modifiers)
        val capWidth = if (modifiers.size == 1) 48f else 36f
        val groupWidth = capWidth * modifiers.size + 4f * (modifiers.size - 1)
        val start = 78f - groupWidth / 2f
        val modifierKeys = buildList {
            if (shortcut.modifiers == VoiceShortcut.ALT) add(Keycap(start - 50f, start - 4f,
                context.getString(R.string.voice_hint_key_ctrl)))
            modifiers.forEachIndexed { i, text ->
                val x = start + i * (capWidth + 4f)
                add(Keycap(x, x + capWidth, text, true))
            }
            if (start + groupWidth < 130f) add(Keycap(start + groupWidth + 4f, start + groupWidth + 58f,
                if (shortcut.modifiers == VoiceShortcut.CTRL) altKey else spaceKey))
        }
        val rows = resources.getStringArray(R.array.voice_hint_typing_rows)
        val name = VoiceShortcutSettings.keyName(shortcut.key)
        val functionKey = shortcut.key in 131..142
        val rowIndex = if (functionKey) -1 else rows.indexOfFirst { name in it }
        val column = rows.getOrNull(rowIndex)?.indexOf(name) ?: -1
        fun neighbor(offset: Int): String {
            if (functionKey) return (shortcut.key + offset).takeIf { it in 131..142 }
                ?.let(VoiceShortcutSettings::keyName).orEmpty()
            return rows.getOrNull(rowIndex)?.getOrNull(column + offset)?.toString().orEmpty()
        }
        val upper = rows.getOrNull(rowIndex - 1)?.let { row ->
            List(3) { i ->
                val x = 161f + i * 42f
                Keycap(x, x + 38f, row.getOrNull(column + i - 1)?.toString().orEmpty())
            }
        }.orEmpty()
        val bottomLetters = rows.last()
        val leftUpper = List(3) { i ->
            val x = 16f + i * 42f
            Keycap(x, x + 38f, bottomLetters[i].toString())
        }
        return listOf(
            Panel(11f, 145f, 11f, leftUpper, modifierKeys),
            Panel(155f, 289f, 155f, upper, listOf(Keycap(159f, 194f, neighbor(-1)),
                Keycap(198f, 246f, name, true), Keycap(250f, 285f, neighbor(1))))
        )
    }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val example = context.getString(R.string.voice_hint_example)
    private val orb = SweepGradient(0f, 0f, intArrayOf(0xff9563e5.toInt(), 0xff64beec.toInt(),
        0xff5255ba.toInt(), 0xff9563e5.toInt()), null)
    private var phase = 0.69f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 4600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val enabled = if (Build.VERSION.SDK_INT >= 26) ValueAnimator.areAnimatorsEnabled()
            else Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0
        if (enabled) animator.start()
    }

    override fun onDetachedFromWindow() {
        animator.cancel()
        super.onDetachedFromWindow()
    }

    private fun ramp(start: Float, end: Float): Float {
        val t = ((phase - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    override fun onDraw(canvas: Canvas) {
        val scale = min(width / 300f, height / 148f)
        if (scale <= 0) return
        val save = canvas.save()
        canvas.translate((width - scale * 300) / 2, (height - scale * 148) / 2)
        canvas.scale(scale, scale)
        drawExample(canvas)
        val press = ramp(0.15f, 0.23f) - ramp(0.72f, 0.79f)
        val approach = ramp(0.04f, 0.19f) - ramp(0.72f, 0.87f)
        val ring = ramp(0.17f, 0.39f)
        for (panel in panels) drawKeyboard(canvas, panel, press, approach, ring)
        canvas.restoreToCount(save)
    }

    private fun drawExample(canvas: Canvas) {
        val committed = ramp(0.77f, 0.80f) - ramp(0.93f, 0.97f)
        paint.color = edge
        canvas.drawRoundRect(61f, 4f, 239f, 36f, 6f, 6f, paint)
        paint.color = surface
        canvas.drawRoundRect(62.5f, 5.5f, 237.5f, 34.5f, 5f, 5f, paint)
        paint.textAlign = Paint.Align.LEFT
        paint.textSize = 15f
        paint.textSize *= min(1f, 154f / paint.measureText(example).coerceAtLeast(1f))
        paint.color = accent
        paint.alpha = (255f * committed).toInt()
        canvas.drawText(example, 72f, 25.5f, paint)
        val caretX = if (phase < 0.77f || phase > 0.96f) 72f else 74f + paint.measureText(example)
        paint.color = accent
        canvas.drawRoundRect(caretX, 12f, caretX + 1.5f, 28f, 0.7f, 0.7f, paint)

        val preview = ramp(0.23f, 0.29f) - ramp(0.73f, 0.775f)
        if (preview <= 0f) return
        val count = ((phase - 0.31f) / 0.35f * example.length + 1f).toInt().coerceIn(0, example.length)
        paint.textSize = 13f
        val pillWidth = 35f + paint.measureText(example, 0, count)
        val left = 150f - pillWidth / 2
        paint.color = keyColor
        paint.alpha = (255 * preview).toInt()
        canvas.drawRoundRect(left, 44f, left + pillWidth, 69f, 12.5f, 12.5f, paint)
        val save = canvas.save()
        canvas.translate(left + 13f, 56.5f)
        canvas.rotate(phase * 540f)
        paint.shader = orb
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.8f
        canvas.drawOval(-6f, -6.7f, 6f, 6.7f, paint)
        canvas.restoreToCount(save)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = accent
        paint.alpha = (255 * preview).toInt()
        canvas.drawText(example, 0, count, left + 25f, 61f, paint)
    }

    private fun drawKey(canvas: Canvas, left: Float, right: Float, top: Float, bottom: Float,
                        text: String) {
        paint.color = keyColor
        canvas.drawRoundRect(left, top, right, bottom, 3f, 3f, paint)
        paint.color = legend
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 11.5f
        val baseline = (top + bottom - paint.ascent() - paint.descent()) / 2f
        canvas.drawText(text, (left + right) / 2f, baseline, paint)
    }

    private fun drawKeyboard(canvas: Canvas, panel: Panel, press: Float, approach: Float, ring: Float) {
        val crop = canvas.save()
        canvas.clipRect(panel.cropLeft, 89f, panel.right + 2f, 144f)
        paint.color = edge
        canvas.drawRoundRect(panel.left, 75f, panel.right, 139f, 7f, 7f, paint)
        paint.color = surface
        canvas.drawRoundRect(panel.left + 2f, 77f, panel.right - 2f, 137f, 5f, 5f, paint)
        canvas.clipRect(panel.left + 2f, 77f, panel.right - 2f, 137f)
        for (key in panel.upper) drawKey(canvas, key.left, key.right, 75f, 101f, key.text)
        for (key in panel.lower) {
            if (key.active) drawPressedKey(canvas, key, press)
            else drawKey(canvas, key.left, key.right, 107f, 129f, key.text)
        }
        canvas.restoreToCount(crop)
        for (key in panel.lower) {
            if (key.active) drawContact(canvas, key.right - 5f, press, approach, ring)
        }
    }

    private fun drawPressedKey(canvas: Canvas, key: Keycap, press: Float) {
        val left = key.left
        val right = key.right
        val dip = 3f * press
        paint.color = accent
        canvas.drawRoundRect(left, 106f + dip, right, 130f + dip, 4f, 4f, paint)
        paint.color = surface
        paint.alpha = (255 - 60 * press).toInt()
        canvas.drawRoundRect(left + 2, 108f + dip, right - 2, 127f + dip, 3f, 3f, paint)
        paint.color = accent
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 13f
        paint.textSize *= min(1f, (right - left - 9f) / paint.measureText(key.text).coerceAtLeast(1f))
        canvas.drawText(key.text, (left + right) / 2f, 121.5f + dip, paint)
    }

    private fun drawContact(canvas: Canvas, x: Float, press: Float, approach: Float, ring: Float) {
        val y = 85f + 24f * approach + 3f * press
        paint.color = accent
        paint.alpha = (190 * approach).toInt()
        canvas.drawCircle(x, y, 4.5f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.6f
        paint.alpha = (140 * press * (1f - ring)).toInt()
        canvas.drawCircle(x, y, 5f + 9f * ring, paint)
        paint.style = Paint.Style.FILL
    }
}
