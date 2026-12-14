/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2024-2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver.OnGlobalLayoutListener
import android.view.ViewTreeObserver.OnPreDrawListener
import android.view.WindowInsets
import android.widget.TextView
import androidx.annotation.Size
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.input.candidates.floating.PagedCandidatesUi
import org.fcitx.fcitx5.android.input.preedit.PreeditUi
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.below
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.matchConstraints
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.add
import splitties.views.dsl.core.withTheme
import splitties.views.dsl.core.wrapContent
import splitties.views.padding
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class CandidatesView(
    service: FcitxInputMethodService,
    fcitx: FcitxConnection,
    theme: Theme
) : BaseInputView(service, fcitx, theme) {

    private val ctx = context.withTheme(R.style.Theme_InputViewTheme)

    private val candidatesPrefs = AppPrefs.getInstance().candidates
    private val orientation by candidatesPrefs.orientation
    private val windowMinWidth by candidatesPrefs.windowMinWidth
    private val windowPadding by candidatesPrefs.windowPadding
    private val windowRadius by candidatesPrefs.windowRadius
    private val fontSize by candidatesPrefs.fontSize
    private val itemPaddingVertical by candidatesPrefs.itemPaddingVertical
    private val itemPaddingHorizontal by candidatesPrefs.itemPaddingHorizontal

    private var inputPanel = FcitxEvent.InputPanelEvent.Data()
    private var paged = FcitxEvent.PagedCandidateEvent.Data.Empty
    private var laptopMode = false
    private var editorActive = false
    private var candidatesAllowed = true
    private var languageName = ""
    private var hasCursorAnchor = false

    fun beginEditor(allowCandidates: Boolean) {
        candidatesAllowed = allowCandidates
        inputPanel = FcitxEvent.InputPanelEvent.Data()
        paged = FcitxEvent.PagedCandidateEvent.Data.Empty
        hasCursorAnchor = false
        visibility = INVISIBLE
    }

    private val languageBadge = TextView(ctx).apply {
        id = View.generateViewId()
        textSize = 16f
        gravity = Gravity.CENTER
        minHeight = dp(48)
        setPadding(dp(12), 0, dp(12), 0)
        isFocusable = false
        visibility = GONE
        setOnClickListener { service.postFcitxJob { toggleIme() } }
    }

    fun setLaptopMode(active: Boolean, liveEditor: Boolean) {
        laptopMode = active
        editorActive = liveEditor
        if (!liveEditor) {
            inputPanel = FcitxEvent.InputPanelEvent.Data()
            paged = FcitxEvent.PagedCandidateEvent.Data.Empty
            hasCursorAnchor = false
        }
        if (active) languageName = fcitx.runImmediately { inputMethodEntryCached }.uniqueName
        updateUi()
        requestApplyInsets()
    }

    private fun updateLanguageBadge() {
        val chinese = InputLanguagePolicy.isChinese(languageName)
        val english = languageName == InputLanguagePolicy.ENGLISH_KEYBOARD
        languageBadge.setText(when {
            chinese -> R.string.laptop_language_chinese
            english -> R.string.laptop_language_english
            else -> R.string.laptop_language_unknown
        })
        languageBadge.contentDescription = context.getString(R.string.laptop_language_switch)
        languageBadge.setTextColor(if (chinese) Color.rgb(24, 82, 151) else theme.keyTextColor)
        languageBadge.background = GradientDrawable().apply {
            setColor(if (chinese) Color.rgb(228, 240, 255) else theme.backgroundColor)
            cornerRadius = dp(20).toFloat()
        }
    }

    /**
     * horizontal, bottom, top
     */
    private val anchorPosition = floatArrayOf(0f, 0f, 0f)
    private val parentSize = floatArrayOf(0f, 0f)

    private var shouldUpdatePosition = false

    /**
     * layout update may or may not cause [CandidatesView]'s size [onSizeChanged],
     * in either case, we should reposition it
     */
    private val layoutListener = OnGlobalLayoutListener {
        shouldUpdatePosition = true
    }

    /**
     * [CandidatesView]'s position is calculated based on it's size,
     * so we need to recalculate the position after layout,
     * and before any actual drawing to avoid flicker
     */
    private val preDrawListener = OnPreDrawListener {
        if (shouldUpdatePosition) {
            updatePosition()
        }
        true
    }

    private val touchEventReceiverWindow = TouchEventReceiverWindow(this)

    private val setupTextView: TextView.() -> Unit = {
        textSize = fontSize.toFloat()
        val v = dp(itemPaddingVertical)
        val h = dp(itemPaddingHorizontal)
        setPadding(h, v, h, v)
    }

    private val preeditUi = PreeditUi(ctx, theme, setupTextView)

    private val candidatesUi = PagedCandidatesUi(
        ctx, theme, setupTextView,
        onCandidateClick = { index -> service.postFcitxJob { select(index) } },
        onCandidateAction = { index, text, view -> showCandidateActionMenu(index, text, view) },
        onPrevPage = { service.postFcitxJob { offsetCandidatePage(-1) } },
        onNextPage = { service.postFcitxJob { offsetCandidatePage(1) } }
    )

    override fun onStartHandleFcitxEvent() {
        languageName = fcitx.runImmediately { inputMethodEntryCached }.uniqueName
        val inputPanelData = if (!laptopMode) fcitx.runImmediately { inputPanelCached } else inputPanel
        handleFcitxEvent(FcitxEvent.InputPanelEvent(inputPanelData))
    }

    override fun handleFcitxEvent(it: FcitxEvent<*>) {
        if (laptopMode && !editorActive) return
        when (it) {
            is FcitxEvent.IMChangeEvent -> {
                languageName = it.data.uniqueName
                updateUi()
            }
            is FcitxEvent.InputPanelEvent -> {
                inputPanel = it.data
                updateUi()
            }
            is FcitxEvent.PagedCandidateEvent -> {
                paged = it.data
                updateUi()
            }
            else -> {}
        }
    }

    private fun evaluateVisibility(): Boolean {
        return inputPanel.preedit.isNotEmpty() ||
                paged.candidates.isNotEmpty() ||
                inputPanel.auxUp.isNotEmpty() ||
                inputPanel.auxDown.isNotEmpty()
    }

    internal fun onVoiceInputChanged() = updateUi()

    private fun updateUi() {
        val badgeVisible = handleEvents &&
            LaptopCandidatePolicy.showBadge(laptopMode, editorActive, service.isVoiceInputActive)
        val contentVisible = LaptopCandidatePolicy.showContent(laptopMode, editorActive, handleEvents,
            candidatesAllowed, evaluateVisibility())
        languageBadge.visibility = if (badgeVisible) VISIBLE else GONE
        updateLanguageBadge()
        minWidth = if (badgeVisible && !contentVisible) 0 else dp(windowMinWidth)
        preeditUi.update(if (contentVisible) inputPanel else FcitxEvent.InputPanelEvent.Data())
        preeditUi.root.visibility = if (preeditUi.visible) VISIBLE else GONE
        candidatesUi.update(
            if (contentVisible) paged else FcitxEvent.PagedCandidateEvent.Data.Empty,
            orientation,
            highlightFirstCandidate = inputPanel.preedit.isNotEmpty() ||
                inputPanel.auxUp.isNotEmpty() || inputPanel.auxDown.isNotEmpty()
        )
        candidatesUi.root.visibility = if (laptopMode && (!contentVisible || paged.candidates.isEmpty())) GONE else VISIBLE
        if (badgeVisible || contentVisible) {
            visibility = VISIBLE
        } else {
            // RecyclerView won't update its items when ancestor view is GONE
            visibility = INVISIBLE
        }
    }

    private var bottomInsets = 0

    private fun updatePosition() {
        if (visibility != VISIBLE) {
            // skip unnecessary updates
            return
        }
        if (laptopMode) {
            (parent as? View)?.let {
                parentSize[0] = it.width.toFloat()
                parentSize[1] = it.height.toFloat()
            }
            if (!hasCursorAnchor) {
                anchorPosition[0] = 0f
                anchorPosition[1] = parentSize[1] - bottomInsets
                anchorPosition[2] = anchorPosition[1]
            }
        }
        val (parentWidth, parentHeight) = parentSize
        if (parentWidth <= 0 || parentHeight <= 0) {
            // panic, bail
            translationX = 0f
            translationY = 0f
            return
        }
        val (horizontal, bottom, top) = anchorPosition
        val w: Int = width
        val h: Int = height
        val selfWidth = w.toFloat()
        val selfHeight = h.toFloat()
        if (laptopMode) {
            val (x, y) = LaptopCandidatePolicy.position(horizontal, bottom, top, selfWidth,
                selfHeight, parentWidth, parentHeight, bottomInsets.toFloat())
            translationX = x
            translationY = y
            touchEventReceiverWindow.showAt(x.roundToInt(), y.roundToInt(), w, h)
            shouldUpdatePosition = false
            return
        }
        val tX: Float = if (layoutDirection == LAYOUT_DIRECTION_RTL) {
            val rtlOffset = parentWidth - horizontal
            if (rtlOffset + selfWidth > parentWidth) selfWidth - parentWidth else -rtlOffset
        } else {
            if (horizontal + selfWidth > parentWidth) parentWidth - selfWidth else horizontal
        }
        val bottomLimit = parentHeight - bottomInsets
        val bottomSpace = bottomLimit - bottom
        // move CandidatesView above cursor anchor, only when
        val tY: Float = if (
            bottom + selfHeight > bottomLimit   // bottom space is not enough
            && top > bottomSpace                // top space is larger than bottom
        ) top - selfHeight else bottom
        translationX = tX
        translationY = tY
        // update touchEventReceiverWindow's position after CandidatesView's
        touchEventReceiverWindow.showAt(tX.roundToInt(), tY.roundToInt(), w, h)
        shouldUpdatePosition = false
    }

    fun updateCursorAnchor(@Size(4) anchor: FloatArray, @Size(2) parent: FloatArray) {
        hasCursorAnchor = true
        val (horizontal, bottom, _, top) = anchor
        val (parentWidth, parentHeight) = parent
        anchorPosition[0] = horizontal
        anchorPosition[1] = bottom
        anchorPosition[2] = top
        parentSize[0] = parentWidth
        parentSize[1] = parentHeight
        updatePosition()
    }

    /**
     * Anchor candidates view to bottom-left corner, takes navbar bottom insets into consideration.
     * Should only be used when [CursorAnchorInfo][android.view.inputmethod.CursorAnchorInfo] is invalid
     */
    fun updateCursorAnchor(@Size(2) parent: FloatArray) {
        hasCursorAnchor = false
        val (parentWidth, parentHeight) = parent
        val bottom = parentHeight - bottomInsets
        anchorPosition[0] = 0f
        anchorPosition[1] = bottom
        anchorPosition[2] = bottom
        parentSize[0] = parentWidth
        parentSize[1] = parentHeight
        updatePosition()
    }

    init {
        // invisible by default
        visibility = INVISIBLE

        minWidth = dp(windowMinWidth)
        padding = dp(windowPadding)
        background = GradientDrawable().apply {
            setColor(theme.backgroundColor)
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(windowRadius).toFloat()
        }
        clipToOutline = true
        outlineProvider = ViewOutlineProvider.BACKGROUND
        add(languageBadge, lParams(wrapContent, wrapContent) {
            topOfParent()
            startOfParent()
        })
        add(preeditUi.root, lParams(wrapContent, wrapContent) {
            below(languageBadge)
            startOfParent()
        })
        add(candidatesUi.root, lParams(matchConstraints, wrapContent) {
            matchConstraintMinWidth = wrapContent
            below(preeditUi.root)
            centerHorizontally()
            bottomOfParent()
        })

        isFocusable = false
        layoutParams = ViewGroup.LayoutParams(wrapContent, wrapContent)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (laptopMode || Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            bottomInsets = getNavBarBottomInset(insets)
        }
        return insets
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val host = parent as? View
        if (laptopMode && host != null && host.width > 0 && host.height > bottomInsets) {
            super.onMeasure(MeasureSpec.makeMeasureSpec(host.width, MeasureSpec.AT_MOST),
                MeasureSpec.makeMeasureSpec(host.height - bottomInsets, MeasureSpec.AT_MOST))
        } else super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
        viewTreeObserver.addOnPreDrawListener(preDrawListener)
    }

    override fun setVisibility(visibility: Int) {
        if (visibility != VISIBLE) {
            touchEventReceiverWindow.dismiss()
        }
        super.setVisibility(visibility)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDrawListener)
        viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
        touchEventReceiverWindow.dismiss()
        super.onDetachedFromWindow()
    }
}
