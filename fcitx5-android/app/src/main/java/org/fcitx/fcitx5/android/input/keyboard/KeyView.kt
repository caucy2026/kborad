/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2023 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.annotation.FloatRange
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.allViews
import androidx.core.view.updateLayoutParams
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.data.theme.ThemePreset
import org.fcitx.fcitx5.android.data.theme.ThemePrefs.PunctuationPosition
import org.fcitx.fcitx5.android.input.AutoScaleTextView
import org.fcitx.fcitx5.android.input.keyboard.KeyDef.Appearance.Border
import org.fcitx.fcitx5.android.input.keyboard.KeyDef.Appearance.Variant
import org.fcitx.fcitx5.android.utils.styledFloat
import org.fcitx.fcitx5.android.utils.unset
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.centerInParent
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.parentId
import splitties.views.dsl.core.add
import splitties.views.dsl.core.imageView
import splitties.views.dsl.core.lParams
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import splitties.views.existingOrNewId
import splitties.views.imageResource
import splitties.views.padding
import kotlin.math.min
import kotlin.math.roundToInt

data class KeyVisualMetrics(
    val horizontalMarginDp: Int,
    val verticalMarginDp: Int,
    val radiusDp: Float
)

abstract class KeyView(
    ctx: Context,
    val theme: Theme,
    val def: KeyDef.Appearance,
    metrics: KeyVisualMetrics? = null
) :
    CustomGestureView(ctx) {

    val bordered: Boolean
    val borderStroke: Boolean
    val rippled: Boolean
    val radius: Float
    val hMargin: Int
    val vMargin: Int

    init {
        val prefs = ThemeManager.prefs
        val gboardTheme = theme.name == ThemePreset.GboardLight.name
        bordered = gboardTheme || prefs.keyBorder.getValue()
        borderStroke = !gboardTheme && prefs.keyBorderStroke.getValue()
        rippled = gboardTheme || prefs.keyRippleEffect.getValue()
        radius = dp(metrics?.radiusDp ?: if (gboardTheme) 12f else prefs.keyRadius.getValue().toFloat())
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val hMarginPref =
            if (landscape) prefs.keyHorizontalMarginLandscape else prefs.keyHorizontalMargin
        val vMarginPref =
            if (landscape) prefs.keyVerticalMarginLandscape else prefs.keyVerticalMargin
        hMargin = if (def.margin) {
            dp(metrics?.horizontalMarginDp ?: if (gboardTheme) 6 else hMarginPref.getValue())
        } else 0
        vMargin = if (def.margin) {
            dp(metrics?.verticalMarginDp ?: if (gboardTheme) 6 else vMarginPref.getValue())
        } else 0
    }

    private val cachedLocation = intArrayOf(0, 0)
    private val cachedBounds = Rect()
    private var boundsValid = false
    val bounds: Rect
        get() = cachedBounds.also {
            if (!boundsValid) updateBounds()
        }

    /**
     * KeyView content left margin, in percentage of parent width
     */
    @FloatRange(0.0, 1.0)
    var layoutMarginLeft = 0f

    /**
     * KeyView content right margin, in percentage of parent width
     */
    @FloatRange(0.0, 1.0)
    var layoutMarginRight = 0f

    /**
     * [KeyView] contains 2 parts: `TouchEventView` and `AppearanceView`.
     *
     * `TouchEventView` is the outer [CustomGestureView] that handles touch events.
     *
     * `AppearanceView` in the inner [ConstraintLayout], it can be smaller than its parent,
     * and holds the [bounds] for popup.
     */
    protected val appearanceView = constraintLayout {
        // sync any state from parent
        isDuplicateParentStateEnabled = true
    }

    init {
        // trigger setEnabled(true)
        isEnabled = true
        isClickable = true
        isHapticFeedbackEnabled = false
        if (def.viewId > 0) {
            id = def.viewId
        }
        // key border
        if ((bordered && def.border != Border.Off) || def.border == Border.On) {
            val bkgColor = when (def.variant) {
                Variant.Normal, Variant.AltForeground -> theme.keyBackgroundColor
                Variant.Alternative -> theme.altKeyBackgroundColor
                Variant.Accent -> theme.accentKeyBackgroundColor
            }
            val borderOrShadowWidth = dp(1)
            // background: key border
            appearanceView.background = if (borderStroke) borderedKeyBackgroundDrawable(
                bkgColor, theme.keyShadowColor,
                radius, borderOrShadowWidth, hMargin, vMargin
            ) else shadowedKeyBackgroundDrawable(
                bkgColor, theme.keyShadowColor,
                radius, borderOrShadowWidth, hMargin, vMargin
            )
            // foreground: press highlight or ripple
            setupPressHighlight()
        } else {
            // normal press highlight for keys without special background
            // special background is handled in `onSizeChanged()`
            if (def.border != Border.Special) {
                setupPressHighlight()
            }
        }
        add(appearanceView, lParams(matchParent, matchParent))
    }

    private fun setupPressHighlight(mask: Drawable? = null) {
        appearanceView.foreground = if (rippled) {
            RippleDrawable(
                ColorStateList.valueOf(theme.keyPressHighlightColor), null,
                // ripple should be masked with an opaque color
                mask ?: highlightMaskDrawable(Color.WHITE)
            )
        } else if (bordered && borderStroke) {
            StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_pressed),
                    borderedKeyBackgroundDrawable(
                        Color.TRANSPARENT, theme.keyShadowColor,
                        radius, dp(2), hMargin, vMargin
                    )
                )
            }
        } else {
            StateListDrawable().apply {
                addState(
                    intArrayOf(android.R.attr.state_pressed),
                    // use mask drawable as highlight directly
                    mask ?: highlightMaskDrawable(theme.keyPressHighlightColor)
                )
            }
        }
    }

    private fun highlightMaskDrawable(@ColorInt color: Int): Drawable {
        return if (bordered) insetRadiusDrawable(hMargin, vMargin, radius, color)
        else InsetDrawable(ColorDrawable(color), hMargin, vMargin, hMargin, vMargin)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        appearanceView.alpha = if (enabled) 1f else styledFloat(android.R.attr.disabledAlpha)
    }

    private var physicalKeyStyleEnabled = false

    fun setPhysicalKeyStyle(enabled: Boolean) {
        physicalKeyStyleEnabled = enabled
        physicalKeySoundEnabled = enabled
        appearanceView.animate().cancel()
        appearanceView.translationY = 0f
        appearanceView.translationZ = 0f
        appearanceView.elevation = if (enabled) dp(PHYSICAL_KEY_TRAVEL_DP) else 0f
    }

    fun setAquariumGlassStyle(enabled: Boolean) {
        if (!enabled) return
        appearanceView.background = aquariumGlassKeyBackgroundDrawable(
            radius = radius,
            hMargin = hMargin,
            vMargin = vMargin
        )
        appearanceView.foreground = RippleDrawable(
            ColorStateList.valueOf(0x667FE7FF),
            null,
            highlightMaskDrawable(Color.WHITE)
        )
        appearanceView.allViews.forEach { child ->
            when (child) {
                is android.widget.TextView -> child.setTextColor(0xFFF1F8FF.toInt())
                is ImageView -> child.imageTintList = ColorStateList.valueOf(0xFFF1F8FF.toInt())
            }
        }
    }

    fun setAquariumDepthStyle(
        enabled: Boolean,
        @ColorInt normalTopColor: Int = 0x7329465C,
        @ColorInt normalBottomColor: Int = 0x5C102536,
        @ColorInt normalStrokeColor: Int = 0xFF426A84.toInt()
    ) {
        if (!enabled) return
        appearanceView.background = aquariumDepthKeyBackgroundDrawable(
            radius = radius,
            hMargin = hMargin,
            vMargin = vMargin,
            pressedBorderWidth = dp(2),
            normalTopColor = normalTopColor,
            normalBottomColor = normalBottomColor,
            normalStrokeColor = normalStrokeColor
        )
        // The aquarium renderer owns the complete water-wave feedback. Keeping an
        // Android RippleDrawable here would add an unrelated circular animation.
        appearanceView.foreground = null
        appearanceView.allViews.forEach { child ->
            when (child) {
                is android.widget.TextView -> child.setTextColor(0xFFF4F8FC.toInt())
                is ImageView -> child.imageTintList = ColorStateList.valueOf(0xFFF4F8FC.toInt())
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // 悬浮键盘平移不触发布局，按下时重新获取本次预览和长按选字的位置。
                boundsValid = false
                appearanceView.animate().cancel()
                if (physicalKeyStyleEnabled) {
                    appearanceView.animate()
                        .translationY(dp(PHYSICAL_KEY_TRAVEL_DP))
                        .translationZ(-dp(PHYSICAL_KEY_TRAVEL_DP))
                        .setDuration(PHYSICAL_KEY_DOWN_DURATION_MS)
                        .start()
                } else {
                    appearanceView.animate().translationY(dp(2).toFloat()).setDuration(35).start()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (physicalKeyStyleEnabled) {
                    appearanceView.animate().cancel()
                    appearanceView.animate()
                        .translationY(0f)
                        .translationZ(0f)
                        .setInterpolator(PHYSICAL_KEY_UP_INTERPOLATOR)
                        .setDuration(PHYSICAL_KEY_UP_DURATION_MS)
                        .start()
                } else {
                    appearanceView.animate().translationY(0f).setDuration(70).start()
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private companion object {
        const val PHYSICAL_KEY_TRAVEL_DP = 3f
        const val PHYSICAL_KEY_DOWN_DURATION_MS = 50L
        const val PHYSICAL_KEY_UP_DURATION_MS = 110L
        val PHYSICAL_KEY_UP_INTERPOLATOR = OvershootInterpolator(0.35f)
    }

    fun updateBounds() {
        val (x, y) = cachedLocation.also { appearanceView.getLocationInWindow(it) }
        cachedBounds.set(x, y, x + appearanceView.width, y + appearanceView.height)
        boundsValid = true
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        boundsValid = false
        if (layoutMarginLeft != 0f || layoutMarginRight != 0f) {
            val w = right - left
            val h = bottom - top
            val layoutWidth = (w * (1f - layoutMarginLeft - layoutMarginRight)).roundToInt()
            appearanceView.updateLayoutParams<LayoutParams> {
                leftMargin = (w * layoutMarginLeft).roundToInt()
                rightMargin = (w * layoutMarginRight).roundToInt()
            }
            // sets `measuredWidth` and `measuredHeight` of `AppearanceView`
            // https://developer.android.com/guide/topics/ui/how-android-draws#measure
            appearanceView.measure(
                MeasureSpec.makeMeasureSpec(layoutWidth, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
            )
        }
        super.onLayout(changed, left, top, right, bottom)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val circularKey = def.viewId == R.id.button_punctuation || def.viewId == R.id.button_return
        if (bordered && !circularKey) return
        when (def.viewId) {
            R.id.button_space -> {
                val bkgRadius = dp(3f)
                val minHeight = dp(26)
                val hInset = dp(10)
                val vInset = if (h < minHeight) 0 else min((h - minHeight) / 2, dp(16))
                appearanceView.background = insetRadiusDrawable(
                    hInset, vInset, bkgRadius, theme.spaceBarColor
                )
                // InsetDrawable sets padding to container view; remove padding to prevent text from bing clipped
                appearanceView.padding = 0
                // apply press highlight for background area
                setupPressHighlight(
                    insetRadiusDrawable(
                        hInset, vInset, bkgRadius,
                        if (rippled) Color.WHITE else theme.keyPressHighlightColor
                    )
                )
            }
            R.id.button_return -> if (def.variant == Variant.Alternative) {
                val bkgColor = ColorUtils.blendARGB(
                    theme.altKeyBackgroundColor, Color.BLACK, 0.12f
                )
                val borderOrShadowWidth = dp(1)
                appearanceView.background = if (borderStroke) borderedKeyBackgroundDrawable(
                    bkgColor, theme.keyShadowColor,
                    radius, borderOrShadowWidth, hMargin, vMargin
                ) else shadowedKeyBackgroundDrawable(
                    bkgColor, theme.keyShadowColor,
                    radius, borderOrShadowWidth, hMargin, vMargin
                )
                setupPressHighlight()
            } else {
                val drawableSize = min(min(w, h), dp(48))
                val hInset = (w - drawableSize) / 2
                val vInset = (h - drawableSize) / 2
                appearanceView.background = insetOvalDrawable(
                    hInset, vInset, theme.accentKeyBackgroundColor
                )
                appearanceView.padding = 0
                setupPressHighlight(
                    insetOvalDrawable(
                        hInset, vInset, if (rippled) Color.WHITE else theme.keyPressHighlightColor
                    )
                )
            }
            R.id.button_punctuation -> {
                val drawableSize = min(min(w, h), dp(48))
                val hInset = (w - drawableSize) / 2
                val vInset = (h - drawableSize) / 2
                appearanceView.background = insetOvalDrawable(
                    hInset,
                    vInset,
                    theme.altKeyBackgroundColor
                )
                appearanceView.padding = 0
                setupPressHighlight(
                    insetOvalDrawable(
                        hInset, vInset, if (rippled) Color.WHITE else theme.keyPressHighlightColor
                    )
                )
            }
        }
    }
}

@SuppressLint("ViewConstructor")
open class TextKeyView(
    ctx: Context,
    theme: Theme,
    def: KeyDef.Appearance.Text,
    metrics: KeyVisualMetrics? = null
) : KeyView(ctx, theme, def, metrics) {
    val mainText = view(::AutoScaleTextView) {
        isClickable = false
        isFocusable = false
        background = null
        text = def.displayText
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, def.textSize)
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
        // keep original typeface, apply textStyle only
        setTypeface(typeface, def.textStyle)
        setTextColor(
            when (def.variant) {
                Variant.Normal -> theme.keyTextColor
                Variant.AltForeground, Variant.Alternative -> theme.altKeyTextColor
                Variant.Accent -> theme.accentKeyTextColor
            }
        )
    }

    private var shortcutHint: AutoScaleTextView? = null

    init {
        appearanceView.apply {
            add(mainText, lParams(wrapContent, wrapContent) {
                centerInParent()
            })
        }
    }

    /**
     * Adds a permanently measured secondary label used by DesktopKeyboard's modifier preview.
     * Once created, state changes only alter alpha/translation and the view's stable-draw text;
     * they never toggle visibility or request another parent layout.
     */
    fun setShortcutHint(label: String?) {
        val hint = shortcutHint ?: view(::AutoScaleTextView) {
            isClickable = false
            isFocusable = false
            includeFontPadding = false
            maxLines = 1
            alpha = 0f
            text = context.getString(R.string.desktop_shortcut_placeholder)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 8.5f)
            setTypeface(typeface, Typeface.NORMAL)
            setTextColor(DESKTOP_SHORTCUT_HINT_COLOR)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
            gravity = Gravity.CENTER
            scaleMode = AutoScaleTextView.Mode.Horizontal
        }.also { created ->
            appearanceView.apply {
                add(created, lParams(matchParent, wrapContent) {
                    bottomToBottom = parentId
                    bottomMargin = vMargin + dp(5)
                })
            }
            shortcutHint = created
        }
        val active = !label.isNullOrEmpty()
        hint.setLayoutStableText(label.orEmpty())
        hint.alpha = if (active) 1f else 0f
        mainText.translationY = if (active) -dp(7).toFloat() else 0f
    }

    private companion object {
        const val DESKTOP_SHORTCUT_HINT_COLOR = 0xFFF4F8FC.toInt()
    }
}

@SuppressLint("ViewConstructor")
class AltTextKeyView(
    ctx: Context,
    theme: Theme,
    def: KeyDef.Appearance.AltText,
    metrics: KeyVisualMetrics? = null
) : TextKeyView(ctx, theme, def, metrics) {
    val altText = view(::AutoScaleTextView) {
        isClickable = false
        isFocusable = false
        // TODO hardcoded alt text size
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
        setTypeface(typeface, Typeface.BOLD)
        text = def.altText
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
        setTextColor(
            when (def.variant) {
                Variant.Normal, Variant.AltForeground, Variant.Alternative -> theme.altKeyTextColor
                Variant.Accent -> theme.accentKeyTextColor
            }
        )
    }

    init {
        appearanceView.apply {
            add(altText, lParams(wrapContent, wrapContent))
        }
        applyLayout(resources.configuration.orientation)
    }

    private fun applyTopRightAltTextPosition() {
        mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            // reset
            topMargin = 0
            bottomToTop = unset
            // set
            topToTop = parentId
            bottomToBottom = parentId
        }
        altText.visibility = View.VISIBLE
        altText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            // reset
            bottomToBottom = unset; bottomMargin = 0
            // set
            topToTop = parentId; topMargin = vMargin
            leftToLeft = unset
            rightToRight = parentId; rightMargin = hMargin + dp(4)
        }
    }

    private fun applyBottomAltTextPosition() {
        mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            // reset
            bottomToBottom = unset
            // set
            topToTop = parentId; topMargin = vMargin
            bottomToTop = altText.existingOrNewId
        }
        altText.visibility = View.VISIBLE
        altText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            // reset
            topToTop = unset; topMargin = 0
            rightMargin = 0
            // set
            leftToLeft = parentId
            rightToRight = parentId
            bottomToBottom = parentId; bottomMargin = vMargin + dp(2)
        }
    }

    private fun applyNoAltTextPosition() {
        mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            // reset
            topMargin = 0
            bottomToTop = unset
            // set
            topToTop = parentId
            bottomToBottom = parentId
        }
        altText.visibility = View.GONE
    }

    private fun applyLayout(orientation: Int) {
        when (ThemeManager.prefs.punctuationPosition.getValue()) {
            PunctuationPosition.Bottom -> when (orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> applyTopRightAltTextPosition()
                else -> applyBottomAltTextPosition()
            }
            PunctuationPosition.TopRight -> applyTopRightAltTextPosition()
            PunctuationPosition.None -> applyNoAltTextPosition()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (ThemeManager.prefs.punctuationPosition.getValue() == PunctuationPosition.TopRight) {
            return
        }
        applyLayout(newConfig.orientation)
    }
}

@SuppressLint("ViewConstructor")
class ImageKeyView(
    ctx: Context,
    theme: Theme,
    def: KeyDef.Appearance.Image,
    metrics: KeyVisualMetrics? = null
) : KeyView(ctx, theme, def, metrics) {
    val img = imageView { configure(theme, def.src, def.variant) }

    init {
        if (def.viewId == R.id.button_return && def.variant == Variant.Alternative) {
            img.imageResource = R.drawable.ic_keyboard_return_long_30
            val label = view(::AutoScaleTextView) {
                isClickable = false
                isFocusable = false
                background = null
                text = "Enter"
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(theme.altKeyTextColor)
            }
            val content = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER
                addView(label, LinearLayout.LayoutParams(wrapContent, wrapContent).apply {
                    marginEnd = dp(6)
                })
                addView(img, LinearLayout.LayoutParams(dp(30), dp(20)))
            }
            appearanceView.apply {
                add(content, lParams(wrapContent, wrapContent) {
                    centerInParent()
                })
            }
        } else {
            appearanceView.apply {
                add(img, lParams(wrapContent, wrapContent) {
                    centerInParent()
                })
            }
        }
    }
}

@SuppressLint("ViewConstructor")
class StackedTextKeyView(
    ctx: Context,
    theme: Theme,
    def: KeyDef.Appearance.StackedText,
    metrics: KeyVisualMetrics? = null
) : KeyView(ctx, theme, def, metrics) {
    val topText = view(::AutoScaleTextView) {
        isClickable = false
        isFocusable = false
        background = null
        text = def.topText
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, def.textSize)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(theme.altKeyTextColor)
        gravity = android.view.Gravity.CENTER
    }
    val bottomText = view(::AutoScaleTextView) {
        isClickable = false
        isFocusable = false
        background = null
        text = def.bottomText
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, def.textSize)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(theme.altKeyTextColor)
        gravity = android.view.Gravity.CENTER
    }

    init {
        val stack = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(topText, LinearLayout.LayoutParams(matchParent, 0, 1f))
            addView(bottomText, LinearLayout.LayoutParams(matchParent, 0, 1f))
        }
        appearanceView.addView(stack, ConstraintLayout.LayoutParams(matchParent, matchParent))
    }
}

private fun ImageView.configure(theme: Theme, @DrawableRes src: Int, variant: Variant) = apply {
    isClickable = false
    isFocusable = false
    imageTintList = ColorStateList.valueOf(
        when (variant) {
            Variant.Normal -> theme.keyTextColor
            Variant.AltForeground, Variant.Alternative -> theme.altKeyTextColor
            Variant.Accent -> theme.accentKeyTextColor
        }
    )
    imageResource = src
}

@SuppressLint("ViewConstructor")
class ImageTextKeyView(
    ctx: Context,
    theme: Theme,
    def: KeyDef.Appearance.ImageText,
    metrics: KeyVisualMetrics? = null
) : TextKeyView(ctx, theme, def, metrics) {
    val img = imageView {
        configure(theme, def.src, def.variant)
    }

    init {
        appearanceView.apply {
            add(img, lParams(dp(13), dp(13)))
        }
        mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
            centerHorizontally()
            bottomToBottom = parentId
            bottomMargin = vMargin + dp(4)
            topToTop = unset
        }
        img.updateLayoutParams<ConstraintLayout.LayoutParams> {
            centerHorizontally()
            topToTop = parentId
        }
        updateMargins(resources.configuration.orientation)
    }

    private fun updateMargins(orientation: Int) {
        when (orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> {
                mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
                    bottomMargin = vMargin + dp(2)
                }
                img.updateLayoutParams<ConstraintLayout.LayoutParams> {
                    topMargin = vMargin + dp(4)
                }
            }
            else -> {
                mainText.updateLayoutParams<ConstraintLayout.LayoutParams> {
                    bottomMargin = vMargin + dp(4)
                }
                img.updateLayoutParams<ConstraintLayout.LayoutParams> {
                    topMargin = vMargin + dp(8)
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        updateMargins(newConfig.orientation)
    }
}
