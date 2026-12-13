package org.fcitx.fcitx5.android.input.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Scroller
import android.widget.TextView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.core.KeySym
import org.fcitx.fcitx5.android.data.InputFeedbacks
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.keyboard.NumericPanelState.Page
import kotlin.math.roundToInt

/** Manual 123 panel. The editor-requested PIN/phone layout remains NumberKeyboard. */
@SuppressLint("ViewConstructor")
internal class NumericPanelKeyboard(
    context: Context,
    theme: Theme,
    private val shortcuts: (View?) -> Unit
) : BaseKeyboard(context, theme, emptyList()) {
    companion object { const val Name = "NumericPanel" }

    private val body = column()
    private var state = NumericPanelState()
    private var enter: ImageView? = null
    private var enterIcon = 0
    private var attached = false
    private var showShortcuts = true
    private var tabOffset = 0
    private val accent = 0xFF477EF4.toInt()
    private val gap = dp(3)

    init {
        addView(body, LayoutParams(MATCH_PARENT, MATCH_PARENT))
    }

    override fun onAttach() {
        if (attached) return
        attached = true
        state = NumericPanelState(state.chinese)
        tabOffset = 0
        showShortcuts = true
        render()
    }

    override fun onDetach() {
        attached = false
        shortcuts(null)
    }

    override fun onInputMethodUpdate(ime: InputMethodEntry) {
        val chinese = ime.languageCode.startsWith("zh", true) ||
            ime.uniqueName.contains("pinyin", true) || ime.uniqueName.contains("shuangpin", true)
        if (state.chinese != chinese) {
            state.chinese = chinese
            if (attached) render()
        }
    }

    override fun onReturnDrawableUpdate(returnDrawable: Int) {
        enterIcon = returnDrawable
        enter?.setImageResource(returnDrawable)
    }

    // Rows include a scrolling tab strip and unequal spans; let Android dispatch to their views.
    override fun onInterceptTouchEvent(ev: MotionEvent) = false

    private var releasedKey: View? = null
    private var finishingTap = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked != MotionEvent.ACTION_UP) return super.dispatchTouchEvent(ev)
        finishingTap = true
        val handled = try {
            super.dispatchTouchEvent(ev)
        } finally {
            finishingTap = false
        }
        // Finish the child's touch stream before a click can rebuild the rows.
        val key = releasedKey
        releasedKey = null
        key?.performClick()
        return handled
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
    private fun row() = LinearLayout(context)
    private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    private fun LinearLayout.cell(view: View, weight: Float = 1f, margin: Int = gap) {
        val vertical = orientation == LinearLayout.VERTICAL
        val lp = if (vertical) LinearLayout.LayoutParams(MATCH_PARENT, 0, weight)
                 else LinearLayout.LayoutParams(0, MATCH_PARENT, weight)
        lp.setMargins(margin, margin, margin, margin)
        addView(view, lp)
    }

    private fun press(value: String) {
        val before = state.page
        state.press(value)?.let { onAction(it) }
        if (state.page == Page.Letters) {
            onAction(KeyAction.LayoutSwitchAction(TextKeyboard.Name))
        } else if (before != state.page) {
            tabOffset = 0
            render()
        }
    }

    private fun send(sym: Int) = onAction(KeyAction.SymAction(KeySym(sym)))
    private fun View.bindKey(
        fill: Int, sound: InputFeedbacks.SoundEffect = InputFeedbacks.SoundEffect.Standard,
        action: () -> Unit
    ) {
        val shape = GradientDrawable().apply {
            cornerRadius = dp(7).toFloat()
            setColor(fill)
        }
        background = RippleDrawable(ColorStateList.valueOf(theme.keyPressHighlightColor), shape, null)
        isSoundEffectsEnabled = false
        setOnClickListener {
            InputFeedbacks.hapticFeedback(it)
            InputFeedbacks.soundEffect(sound)
            action()
        }
        // View normally posts performClick. Complete a pressed key in this UP
        // instead, before another DOWN can be routed to the previous page.
        // Leave cancellation, scroll interception and long-press repeat to Android.
        setOnTouchListener { view, event ->
            if (finishingTap && event.actionMasked == MotionEvent.ACTION_UP && view.isPressed &&
                !view.isLongClickable && view.isEnabled) {
                view.isPressed = false
                view.cancelLongPress()
                releasedKey = view
                true
            } else false
        }
    }

    private fun key(
        label: String, fill: Int = theme.keyBackgroundColor, size: Int = 23,
        action: () -> Unit = { press(label) }
    ) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER
        includeFontPadding = false
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, size.toFloat())
        setTextColor(when (fill) {
            accent -> Color.WHITE
            theme.altKeyBackgroundColor -> theme.altKeyTextColor
            else -> theme.keyTextColor
        })
        bindKey(fill, action = action)
    }

    private fun arrow() = key("←", accent, 26) { press("back") }.apply {
        contentDescription = context.getString(R.string.panel_return_letters)
    }

    private fun symbols() = key(context.getString(R.string.panel_symbols),
        theme.altKeyBackgroundColor, 16) { press("symbols") }

    private fun space() = key(context.getString(R.string.panel_space), size = 16).apply {
        bindKey(theme.keyBackgroundColor, InputFeedbacks.SoundEffect.SpaceBar) {
            send(FcitxKeyMapping.FcitxKey_space)
        }
    }

    private fun actionKey() = ImageView(context).apply {
        enter = this
        contentDescription = context.getString(R.string.panel_action)
        scaleType = ImageView.ScaleType.CENTER
        setImageResource(enterIcon)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        bindKey(accent, InputFeedbacks.SoundEffect.Return) { send(FcitxKeyMapping.FcitxKey_Return) }
    }
    private fun erase() = key("⌫", theme.altKeyBackgroundColor).apply {
        contentDescription = context.getString(R.string.backspace)
        bindKey(theme.altKeyBackgroundColor, InputFeedbacks.SoundEffect.Delete) {
            send(FcitxKeyMapping.FcitxKey_BackSpace)
        }
        setOnLongClickListener { view ->
            val repeat = object : Runnable {
                override fun run() {
                    if (!attached || !view.isPressed || !view.isAttachedToWindow) return
                    send(FcitxKeyMapping.FcitxKey_BackSpace)
                    view.postDelayed(this, 65)
                }
            }
            repeat.run()
            true
        }
    }

    private fun render() {
        body.removeAllViews()
        body.orientation = LinearLayout.VERTICAL
        enter = null
        if (state.page == Page.Pad) renderPad() else renderRows()
        shortcuts(if (showShortcuts) shortcutRow() else null)
    }

    private fun shortcutRow() = row().apply {
        setBackgroundColor(theme.keyboardColor)
        isClickable = true
        val frequent = if (state.chinese) "【】。#@-/：～（）…%&+《》「」" else "#%&+…[]@_:()<>/!?$="
        val strip = row()
        for (char in frequent) {
            strip.addView(key(char.toString(), Color.TRANSPARENT, 19), dp(58), MATCH_PARENT)
        }
        cell(scroller(strip), 1f, 0)
        addView(key("×", Color.TRANSPARENT, 24) {
            showShortcuts = false
            shortcuts(null)
        }.apply { contentDescription = context.getString(R.string.panel_hide_shortcuts) },
            dp(48), MATCH_PARENT)
    }

    private fun scroller(strip: LinearLayout) = object : HorizontalScrollView(context) {
        init {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            addView(strip, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, MATCH_PARENT)
        }

        // Keep distance/velocity-based flicks, but settle on release. An in-flight
        // HorizontalScrollView otherwise consumes the next category tap as a stop.
        override fun fling(velocityX: Int) {
            val end = (strip.width - width).coerceAtLeast(0)
            val projection = Scroller(context)
            projection.fling(scrollX, 0, velocityX, 0, 0, end, 0, 0)
            scrollTo(projection.finalX, 0)
        }
    }

    private fun tabs(): HorizontalScrollView {
        val strip = row()
        val scroll = scroller(strip)
        NumericPanelState.categories.forEachIndexed { i, (label, _) ->
            val fill = if (state.category == i) theme.altKeyBackgroundColor else Color.TRANSPARENT
            strip.addView(key(label, fill, 17) {
                tabOffset = scroll.scrollX
                state.category = i
                render()
            }.apply { isSelected = state.category == i }, dp(48), MATCH_PARENT)
        }
        scroll.post { scroll.scrollTo(tabOffset, 0) }
        return scroll
    }

    private fun renderRows() {
        val symbolsPage = state.page == Page.Symbols
        state.rows.forEachIndexed { index, chars ->
            val line = row()
            if (index == 2) {
                line.cell(if (symbolsPage) key("123", theme.altKeyBackgroundColor, 17) else symbols(), 1.25f)
            }
            for (char in chars) line.cell(key(char.toString()))
            if (index == 2) line.cell(erase(), 1.25f)
            body.cell(line, margin = 0)
        }
        body.cell(row().apply {
            cell(arrow(), if (symbolsPage) 1.25f else 1.7f)
            if (symbolsPage) {
                cell(tabs(), 8.75f)
            } else {
                cell(key("12\n34", size = 14) { press("12/34") }.apply {
                    contentDescription = context.getString(R.string.panel_number_pad)
                })
                cell(space(), 4.6f)
                cell(actionKey(), 1.9f)
            }
        }, margin = 0)
    }

    private fun renderPad() {
        body.orientation = LinearLayout.HORIZONTAL
        body.cell(column().apply {
            cell(column().apply {
                for (ch in "%+-*") cell(key(ch.toString(), theme.altKeyBackgroundColor, 19))
            }, 3f, 0)
            cell(arrow())
        }, 0.86f, 0)
        for (i in 0..2) {
            body.cell(column().apply {
                for (n in 1..7 step 3) cell(key((n + i).toString(), size = 25))
                cell(when (i) {
                    0 -> symbols()
                    1 -> key("0", size = 25)
                    else -> key(".")
                })
            }, margin = 0)
        }
        body.cell(column().apply {
            cell(erase())
            cell(space())
            cell(actionKey(), 2f)
        }, 0.86f, 0)
    }
}
