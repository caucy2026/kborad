package org.fcitx.fcitx5.android.input.voice

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.view.Gravity
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import org.fcitx.fcitx5.android.R
import splitties.dimensions.dp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
internal class VoiceShortcutPreviewView(
    context: Context,
    private val maximumWidth: Int
) : FrameLayout(context) {
    private val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES
    private val orb = VoiceShortcutOrbView(context)
    private val orbSize = context.dp(32)
    private val insetStart = context.dp(7)
    private val insetEnd = context.dp(21)
    private val labelGap = context.dp(10)
    private val fixedWidth = orbSize + insetStart + insetEnd + labelGap
    private val caption = VoiceShortcutCaption(
        context, (maximumWidth - fixedWidth).coerceAtLeast(1),
        if (dark) 0xfff3f5fb.toInt() else 0xff202535.toInt()
    )
    private val pill = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(insetStart, 0, insetEnd, 0)
        background = GradientDrawable().apply {
            setColor(if (dark) 0xf42a2d3b.toInt() else 0xfbfafaff.toInt())
            cornerRadius = context.dp(24).toFloat()
            setStroke(context.dp(1), if (dark) 0x33ffffff else 0x24202f52)
        }
        elevation = context.dp(3).toFloat()
        addView(orb, LinearLayout.LayoutParams(orbSize, orbSize))
        addView(caption, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
            marginStart = labelGap
        })
    }
    private var widthTransition: ValueAnimator? = null
    private var targetWidth = 0
    private var desiredWidth = 0
    private var hasTranscript = false
    private val updateWidth = Runnable { animateWidth(desiredWidth) }

    init {
        clipChildren = false
        clipToPadding = false
        addView(pill, LayoutParams(0, context.dp(46), Gravity.CENTER))
    }

    fun showStatus(text: CharSequence) {
        if (!hasTranscript) showText(text, announce = true)
    }

    fun showTranscript(text: String) {
        val line = text.replace('\n', ' ').replace('\r', ' ')
        hasTranscript = line.isNotBlank()
        if (hasTranscript) showText(line, announce = false)
        else showStatus(context.getText(R.string.voice_preview_listening))
    }

    fun updateLevel(level: Float) = orb.updateLevel(level)

    private fun showText(text: CharSequence, announce: Boolean) {
        val textWidth = caption.update(text, announce) ?: return
        removeCallbacks(updateWidth)
        desiredWidth = voiceShortcutPreviewWidth(textWidth, fixedWidth, maximumWidth)
        if (!isLaidOut) {
            targetWidth = desiredWidth
            setPillWidth(targetWidth)
        } else if (announce || desiredWidth > targetWidth) {
            animateWidth(desiredWidth)
        } else if (desiredWidth < targetWidth) {
            postDelayed(updateWidth, 500L)
        }
    }

    private fun animateWidth(width: Int) {
        if (width == targetWidth) return
        targetWidth = width
        widthTransition?.removeAllListeners()
        widthTransition?.cancel()
        widthTransition = null
        val previousWidth = pill.layoutParams.width
        if (width == previousWidth) return
        val animation = ValueAnimator.ofInt(previousWidth, width).apply {
            duration = 210L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { setPillWidth(it.animatedValue as Int) }
            doOnEnd {
                widthTransition = null
            }
        }
        widthTransition = animation
        animation.start()
    }

    private fun setPillWidth(width: Int) {
        if (pill.layoutParams.width == width) return
        pill.layoutParams = pill.layoutParams.apply { this.width = width }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(updateWidth)
        widthTransition?.removeAllListeners()
        widthTransition?.cancel()
        widthTransition = null
        super.onDetachedFromWindow()
    }
}

/** Keep a single shaped line so successive recognition results share the same moving glyphs. */
private class VoiceShortcutCaption(context: Context, private val maxWidthPx: Int, color: Int) :
    FrameLayout(context) {
    private val label = TextView(context).apply {
        isSingleLine = true
        ellipsize = null
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        setPadding(0, 0, 0, 0)
        textSize = 15f
        setTextColor(color)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val markerPaint = TextPaint(label.paint).apply { this.color = color }
    private val markerWidth = markerPaint.measureText("…")
    private var overflow = 0
    private var offset = 0f
    private var lastFrame = 0L
    private var reveal: ValueAnimator? = null

    init {
        addView(label, LayoutParams(1, LayoutParams.MATCH_PARENT, Gravity.START))
    }

    fun update(text: CharSequence, announce: Boolean): Int? {
        val previous = label.text
        if (TextUtils.equals(previous, text)) return null
        val lineWidth = ceil(Layout.getDesiredWidth(text, label.paint)).toInt()
        val wasOverflowing = overflow > 0
        overflow = (lineWidth - maxWidthPx).coerceAtLeast(0)
        // A correction may remove the displayed tail. Keep the new tail inside the viewport.
        offset = offset.coerceAtMost(overflow.toFloat())
        label.accessibilityLiveRegion =
            if (announce) ACCESSIBILITY_LIVE_REGION_POLITE else ACCESSIBILITY_LIVE_REGION_NONE
        val childWidth = lineWidth.coerceAtLeast(1)
        if (label.layoutParams.width != childWidth) {
            label.layoutParams = label.layoutParams.apply { width = childWidth }
        }
        reveal?.cancel()
        reveal = null
        if (isLaidOut && !wasOverflowing && overflow == 0) {
            val start = text.commonPrefixWith(previous).length
            label.text = if (start < text.length) revealSuffix(text, start) else text
        } else {
            label.text = text
        }
        if (offset >= overflow) lastFrame = 0L
        else if (lastFrame == 0L) lastFrame = AnimationUtils.currentAnimationTimeMillis()
        invalidate()
        return lineWidth
    }

    private fun revealSuffix(text: CharSequence, start: Int): SpannableString {
        val ink = object : CharacterStyle() {
            var opacity = 0f
            override fun updateDrawState(paint: TextPaint) {
                paint.alpha = (paint.alpha * opacity).roundToInt()
            }
        }
        val line = SpannableString(text).apply {
            setSpan(ink, start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        reveal = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 150L
            addUpdateListener {
                ink.opacity = it.animatedValue as Float
                label.invalidate()
            }
            start()
        }
        return line
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (offset < overflow) {
            val now = AnimationUtils.currentAnimationTimeMillis()
            val elapsed = (now - lastFrame).coerceAtLeast(0)
            lastFrame = now
            offset = voiceShortcutScrollOffset(offset, overflow, elapsed)
            if (offset < overflow) postInvalidateOnAnimation() else lastFrame = 0L
        }
        if (offset <= 0f) {
            super.dispatchDraw(canvas)
            return
        }
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        val markerX = if (rtl) width - markerWidth else 0f
        val save = canvas.save()
        if (rtl) canvas.clipRect(0f, 0f, markerX, height.toFloat())
        else canvas.clipRect(markerWidth, 0f, width.toFloat(), height.toFloat())
        canvas.translate(if (rtl) offset else -offset, 0f)
        super.dispatchDraw(canvas)
        canvas.restoreToCount(save)
        canvas.drawText("…", markerX, (label.top + label.baseline).toFloat(), markerPaint)
    }

    override fun onDetachedFromWindow() {
        reveal?.end()
        reveal = null
        super.onDetachedFromWindow()
    }
}

internal fun voiceShortcutScrollOffset(current: Float, target: Int, elapsedMs: Long): Float {
    val remaining = (target - current) * exp(-elapsedMs / 55.0).toFloat()
    return if (remaining <= 0.5f) target.toFloat() else target - remaining
}

internal fun voiceShortcutPreviewWidth(
    textWidth: Int,
    fixedWidth: Int,
    maximumWidth: Int
): Int {
    val needed = textWidth.coerceIn(0, (maximumWidth - fixedWidth).coerceAtLeast(0))
    return minOf(fixedWidth + needed, maximumWidth)
}

internal fun voiceShortcutPreviewTop(
    screenHeight: Int,
    panelHeight: Int,
    gap: Int,
    caretTop: Float? = null,
    caretBottom: Float? = null
): Int {
    val maximum = (screenHeight - panelHeight).coerceAtLeast(0)
    val preferred = (screenHeight * 0.80f - panelHeight / 2f).roundToInt().coerceIn(0, maximum)
    if (caretTop == null || caretBottom == null ||
        caretBottom + gap <= preferred || caretTop - gap >= preferred + panelHeight
    ) return preferred

    val above = (caretTop - gap - panelHeight).toInt()
    val below = ceil(caretBottom + gap).toInt()
    return listOf(above, below).filter { it in 0..maximum }.minByOrNull { abs(it - preferred) }
        ?: preferred
}
