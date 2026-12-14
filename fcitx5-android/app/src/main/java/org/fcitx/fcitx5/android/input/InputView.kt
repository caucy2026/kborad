/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2025 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.Outline
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.ImageView
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.core.InputMethodEntry
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.data.InputFeedbacks
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.bar.KawaiiBarComponent
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import org.fcitx.fcitx5.android.input.broadcast.InputBroadcaster
import org.fcitx.fcitx5.android.input.broadcast.PreeditEmptyStateComponent
import org.fcitx.fcitx5.android.input.broadcast.PunctuationComponent
import org.fcitx.fcitx5.android.input.broadcast.ReturnKeyDrawableComponent
import org.fcitx.fcitx5.android.input.candidates.horizontal.HorizontalCandidateComponent
import org.fcitx.fcitx5.android.input.keyboard.CommonKeyActionListener
import org.fcitx.fcitx5.android.input.keyboard.DesktopKeyboard
import org.fcitx.fcitx5.android.input.keyboard.DesktopKeyboardModeState
import org.fcitx.fcitx5.android.input.keyboard.KeyboardWindow
import org.fcitx.fcitx5.android.input.keyboard.KeyboardPresentationMode
import org.fcitx.fcitx5.android.input.overlay.KBoardOverlaySession
import org.fcitx.fcitx5.android.input.overlay.PhysicalOverlayHomeGesturePolicy
import org.fcitx.fcitx5.android.input.picker.emojiPicker
import org.fcitx.fcitx5.android.input.picker.emoticonPicker
import org.fcitx.fcitx5.android.input.picker.symbolPicker
import org.fcitx.fcitx5.android.input.popup.PopupComponent
import org.fcitx.fcitx5.android.input.preedit.PreeditComponent
import org.fcitx.fcitx5.android.input.wm.InputWindowManager
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.navbarFrameHeight
import org.fcitx.fcitx5.android.utils.unset
import org.mechdancer.dependency.DynamicScope
import org.mechdancer.dependency.manager.wrapToUniqueComponent
import org.mechdancer.dependency.plusAssign
import splitties.dimensions.dp
import splitties.views.dsl.constraintlayout.above
import splitties.views.dsl.constraintlayout.below
import splitties.views.dsl.constraintlayout.bottomOfParent
import splitties.views.dsl.constraintlayout.centerHorizontally
import splitties.views.dsl.constraintlayout.centerVertically
import splitties.views.dsl.constraintlayout.constraintLayout
import splitties.views.dsl.constraintlayout.endOfParent
import splitties.views.dsl.constraintlayout.endToStartOf
import splitties.views.dsl.constraintlayout.lParams
import splitties.views.dsl.constraintlayout.startOfParent
import splitties.views.dsl.constraintlayout.startToEndOf
import splitties.views.dsl.constraintlayout.topOfParent
import splitties.views.dsl.core.add
import splitties.views.dsl.core.imageView
import splitties.views.dsl.core.matchParent
import splitties.views.dsl.core.view
import splitties.views.dsl.core.wrapContent
import splitties.views.imageDrawable
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class InputView(
    service: FcitxInputMethodService,
    fcitx: FcitxConnection,
    theme: Theme,
    viewContext: Context = service,
    internal val overlayRequestId: Long? = null
) : BaseInputView(service, fcitx, theme, viewContext) {

    private var disposed = false
    private var bottomGestureProbeActive = false
    private var bottomGestureProbeStartX = 0f
    private var bottomGestureProbeStartY = 0f
    private var bottomGestureProbeStartTime = 0L
    private var bottomGestureProbeMaximumPointerCount = 0

    val reusableForImeShow: Boolean
        get() = !disposed

    override fun gatherTransparentRegion(region: android.graphics.Region?): Boolean {
        if (overlayRequestId == null) return super.gatherTransparentRegion(region)
        // Movable children can render between layout passes. A fixed transparent-region
        // hint would let the compositor discard their new pixels. Keep per-pixel alpha;
        // this does not change the overlay's touch routing or the ordinary IME window.
        super.gatherTransparentRegion(region)
        region?.setEmpty()
        return false
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) cancelFloatingCursor()
        if (dispatchBlankKeyboardDrag(event)) return true
        val requestId = overlayRequestId
        if (requestId == null) return super.dispatchTouchEvent(event)

        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val navigationHeight = context.navbarFrameHeight()
            bottomGestureProbeActive = event.y >= height - navigationHeight
            if (bottomGestureProbeActive) {
                bottomGestureProbeStartX = event.x
                bottomGestureProbeStartY = event.y
                bottomGestureProbeStartTime = event.eventTime
                bottomGestureProbeMaximumPointerCount = event.pointerCount
            }
        }

        val observe = bottomGestureProbeActive
        if (observe) {
            bottomGestureProbeMaximumPointerCount =
                maxOf(bottomGestureProbeMaximumPointerCount, event.pointerCount)
        }
        val consumed = super.dispatchTouchEvent(event)
        if (observe && event.actionMasked == MotionEvent.ACTION_UP &&
            PhysicalOverlayHomeGesturePolicy.shouldClose(
                startedInBottomStrip = true,
                deltaX = event.x - bottomGestureProbeStartX,
                deltaY = event.y - bottomGestureProbeStartY,
                durationMillis = event.eventTime - bottomGestureProbeStartTime,
                maximumPointerCount = bottomGestureProbeMaximumPointerCount,
                minimumUpwardDistancePx = dp(HOME_GESTURE_MIN_DISTANCE_DP).toFloat()
            ) && KBoardOverlaySession.ownsPhysical(requestId)
        ) {
            Log.i(
                HOME_GESTURE_PROBE_TAG,
                "event=up action=close-home-gesture display=${display?.displayId} request=$requestId"
            )
            KBoardOverlaySession.requestClose(requestId)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP ||
            event.actionMasked == MotionEvent.ACTION_CANCEL
        ) {
            bottomGestureProbeActive = false
        }
        return consumed
    }

    private val keyBorder by ThemeManager.prefs.keyBorder

    private val customBackground = imageView {
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    private val desktopVoiceButton by lazy {
        ToolButton(context, R.drawable.ic_baseline_keyboard_voice_24, theme).apply {
            visibility = GONE
            useFullSizeIcon(DESKTOP_OPERATION_ICON_SIZE_DP)
        }
    }

    private val desktopOperationArea = view(::View) {
        visibility = GONE
        setBackgroundColor(theme.barColor)
    }

    private val desktopExitButton = ToolButton(context, R.drawable.ic_dock_keyboard_24, theme).apply {
        visibility = GONE
        contentDescription = context.getString(R.string.exit_desktop_keyboard)
        useFullSizeIcon(DESKTOP_OPERATION_ICON_SIZE_DP)
        setIconTintColor(theme.altKeyTextColor)
        setOnClickListener { keyboardWindow.toggleDesktopKeyboard() }
        setOnLongClickListener {
            keyboardWindow.showMinimalKeyboard()
            true
        }
    }

    private val desktopScreenSwitchButton =
        ToolButton(context, R.drawable.ic_switch_display_24, theme).apply {
            visibility = GONE
            contentDescription = context.getString(R.string.switch_keyboard_screen)
            useFullSizeIcon(DESKTOP_OPERATION_ICON_SIZE_DP)
            setIconTintColor(theme.altKeyTextColor)
            // Reuse the exact ScreenSwitchAction path used by the ordinary keyboard. This keeps
            // relay enablement, D0/D2 routing, inset refresh and failure handling in one place.
            setOnClickListener { keyboardWindow.sendDesktopScreenSwitch() }
        }

    private val desktopEnterButton =
        ToolButton(context, R.drawable.ic_baseline_keyboard_return_24, theme).apply {
            visibility = GONE
            contentDescription = context.getString(R.string.desktop_enter)
            soundEffect = InputFeedbacks.SoundEffect.Return
            useFullSizeIcon(DESKTOP_OPERATION_ICON_SIZE_DP)
            setOnClickListener { keyboardWindow.sendDesktopEnter() }
        }

    private val desktopOperationButtons = listOf(
        desktopExitButton,
        desktopScreenSwitchButton,
        desktopVoiceButton,
        desktopEnterButton
    )

    private val placeholderOnClickListener = OnClickListener { }

    // use clickable view as padding, so MotionEvent can be split to padding view and keyboard view
    private val leftPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val rightPaddingSpace = view(::View) {
        setOnClickListener(placeholderOnClickListener)
    }
    private val bottomPaddingSpace = view(::View) {
        // height as keyboardBottomPadding
        // bottomMargin as WindowInsets (Navigation Bar) offset
        setOnClickListener(placeholderOnClickListener)
    }
    private val overlayHideKeyboardButton = imageView {
        visibility = if (overlayRequestId != null) VISIBLE else GONE
        setImageResource(R.drawable.ic_keyboard_arrow_down_24)
        setColorFilter(Color.WHITE)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        contentDescription = context.getString(R.string.hide_keyboard)
        setOnClickListener { overlayRequestId?.let(KBoardOverlaySession::requestClose) }
    }
    private val overlayInputMethodButton = imageView {
        visibility = if (overlayRequestId != null) VISIBLE else GONE
        setImageResource(R.drawable.ic_baseline_keyboard_24)
        setColorFilter(Color.WHITE)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        contentDescription = context.getString(R.string.choose_input_method)
        setOnClickListener { InputMethodUtil.showPicker() }
    }
    private val overlayGestureHandle = view(::View) {
        visibility = if (overlayRequestId != null) VISIBLE else GONE
        background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(2).toFloat()
            setColor(Color.WHITE)
        }
    }
    private val floatingWindowHandle = view(::View) {
        background = service.getDrawable(R.drawable.bkg_floating_keyboard_handle)
        contentDescription = service.getString(R.string.move_floating_keyboard)
        isClickable = true
        setOnTouchListener(::onFloatingWindowHandleTouch)
    }
    // Decoration in existing whitespace: no new padding, height, or overlapping key target.
    private val minimalBottomHandle = view(::View) {
        background = GradientDrawable().apply {
            setColor(0xff9e9e9e.toInt())
            cornerRadius = dp(4).toFloat()
        }
        visibility = GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val floatingResizeButton = ToolButton(service, R.drawable.ic_resize_24, theme).apply {
        contentDescription = service.getString(R.string.resize_floating_keyboard)
        setOnClickListener { setFloatingResizeMode(!isFloatingResizeMode) }
    }
    private val floatingHideKeyboardButton = ToolButton(
        service,
        R.drawable.ic_keyboard_arrow_down_24,
        theme
    ).apply {
        useFullSizeIcon()
        contentDescription = service.getString(R.string.hide_keyboard)
        setOnClickListener { service.requestHideSelfAfterTouch(it) }
    }
    private val floatingResizeCorners = listOf(
        imageView {
            setImageResource(R.drawable.ic_resize_corner_24)
            setPadding(dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP))
            setOnTouchListener { _, event -> onFloatingResizeCornerTouch(event, -1, -1) }
        },
        imageView {
            setImageResource(R.drawable.ic_resize_corner_24)
            setPadding(dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP))
            rotation = 90f
            setOnTouchListener { _, event -> onFloatingResizeCornerTouch(event, 1, -1) }
        },
        imageView {
            setImageResource(R.drawable.ic_resize_corner_24)
            setPadding(dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP))
            rotation = 180f
            setOnTouchListener { _, event -> onFloatingResizeCornerTouch(event, 1, 1) }
        },
        imageView {
            setImageResource(R.drawable.ic_resize_corner_24)
            setPadding(dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP), dp(FLOATING_RESIZE_CORNER_PADDING_DP))
            rotation = 270f
            setOnTouchListener { _, event -> onFloatingResizeCornerTouch(event, -1, 1) }
        }
    )

    private val scope = DynamicScope()
    private val broadcaster = InputBroadcaster()
    private val popup = PopupComponent()
    private val punctuation = PunctuationComponent()
    private val returnKeyDrawable = ReturnKeyDrawableComponent()
    private val preeditEmptyState = PreeditEmptyStateComponent()
    private val preedit = PreeditComponent()
    private val commonKeyActionListener = CommonKeyActionListener()
    private val windowManager = InputWindowManager()
    private val kawaiiBar = KawaiiBarComponent()
    private val horizontalCandidate = HorizontalCandidateComponent()
    init {
        // Normalize the initial mode before KeyboardWindow creates its first layout.
        // Only boot identity is stored here; mode/position still use the original preferences.
        val bootContext = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            context.createDeviceProtectedStorageContext()
        } else context
        val bootPrefs = bootContext.getSharedPreferences("kboard_presentation", Context.MODE_PRIVATE)
        val boot = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        }.getOrDefault(-1)
        val prefs = AppPrefs.getInstance()
        val mode = KeyboardPresentationMode.startupMode(
            if (bootPrefs.getInt("three_mode_revision", 0) == 1)
                prefs.internal.lastKeyboardPresentationMode.getValue()
            else KeyboardPresentationMode.Normal.persistedValue,
            bootPrefs.getInt("boot_count", -1), boot
        )
        prefs.internal.lastKeyboardPresentationMode.setValue(mode.persistedValue)
        prefs.keyboard.floatingKeyboard.setValue(mode == KeyboardPresentationMode.Floating)
        bootPrefs.edit().putInt("three_mode_revision", 1).apply()
        if (boot >= 0) bootPrefs.edit().putInt("boot_count", boot).apply()
    }

    private val keyboardWindow = KeyboardWindow()
    private val symbolPicker = symbolPicker()
    private val emojiPicker = emojiPicker()
    private val emoticonPicker = emoticonPicker()

    private fun setupScope() {
        scope += this@InputView.wrapToUniqueComponent()
        scope += service.wrapToUniqueComponent()
        scope += fcitx.wrapToUniqueComponent()
        scope += theme.wrapToUniqueComponent()
        scope += themedContext.wrapToUniqueComponent()
        scope += broadcaster
        scope += popup
        scope += punctuation
        scope += returnKeyDrawable
        scope += preeditEmptyState
        scope += preedit
        scope += commonKeyActionListener
        scope += windowManager
        scope += kawaiiBar
        scope += horizontalCandidate
        broadcaster.onScopeSetupFinished(scope)
    }

    private val keyboardPrefs = AppPrefs.getInstance().keyboard

    private val focusChangeResetKeyboard by keyboardPrefs.focusChangeResetKeyboard

    private val keyboardHeightPercent = keyboardPrefs.keyboardHeightPercent
    private val keyboardHeightPercentLandscape = keyboardPrefs.keyboardHeightPercentLandscape
    private val keyboardSidePadding = keyboardPrefs.keyboardSidePadding
    private val keyboardSidePaddingLandscape = keyboardPrefs.keyboardSidePaddingLandscape
    private val keyboardBottomPadding = keyboardPrefs.keyboardBottomPadding
    private val keyboardBottomPaddingLandscape = keyboardPrefs.keyboardBottomPaddingLandscape
    private val floatingKeyboard = keyboardPrefs.floatingKeyboard
    private val floatingKeyboardWidthPercent = keyboardPrefs.floatingKeyboardWidthPercent
    private val floatingKeyboardHeightPercent = keyboardPrefs.floatingKeyboardHeightPercent
    private val floatingKeyboardPositionX = keyboardPrefs.floatingKeyboardPositionX
    private val floatingKeyboardPositionY = keyboardPrefs.floatingKeyboardPositionY

    private val keyboardSizePrefs = listOf(
        keyboardHeightPercent,
        keyboardHeightPercentLandscape,
        keyboardSidePadding,
        keyboardSidePaddingLandscape,
        keyboardBottomPadding,
        keyboardBottomPaddingLandscape,
    )
    private val desktopKeyboardModeState = DesktopKeyboardModeState()
    private val desktopKeyboardMode: Boolean
        get() = desktopKeyboardModeState.enabled
    private var imeWindowVisible = false
    private var cursorRequest: FloatingCursorRequest? = null
    private var temporarilyMoved = false
    private var pendingDesktopKeyboardMode: Boolean? = null
    private var minimalKeyboardMode = false
    private var pendingMinimalKeyboardMode: Pair<Boolean, ToolButton?>? = null
    private var inputViewHierarchyReady = false
    private var desktopHeightConfigurationKey = ""
    private var lockedDesktopKeyboardHeightPx = 0
    private var lastInsetsDisplayId = android.view.Display.INVALID_DISPLAY
    private var lastNavigationBottomInset = -1
    private var lastStatusBarTopInset = -1
    private val deferredInsetsRefresh = Runnable {
        if (!disposed && isAttachedToWindow) requestApplyInsets()
    }

    private val floatingKeyboardOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, dp(FLOATING_KEYBOARD_RADIUS_DP).toFloat())
        }
    }

    private var floatingDragHadMultiplePointers = false
    private val blankDragSession = KeyboardBlankDragSession()
    private var blankDragMinimal = false
    private val dragHighlight by lazy {
        KeyboardDragHighlightDrawable(resources.displayMetrics.density, dp(FLOATING_KEYBOARD_RADIUS_DP).toFloat())
    }
    private val dragHighlightState = KeyboardDragHighlightState { active ->
        keyboardView.foreground = if (active) dragHighlight else null
    }

    private fun resetDragFeedback() {
        // A mode/hide cancellation must not deliver this stream's remaining UP to keys.
        if (blankDragSession.active) keyboardView.parent?.requestDisallowInterceptTouchEvent(false)
        blankDragSession.cancelForAdditionalPointer()
        dragHighlightState.setActive(false)
    }

    private fun dispatchBlankKeyboardDrag(event: MotionEvent): Boolean {
        if (!inputViewHierarchyReady || disposed) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            resetDragFeedback()
            val small = KeyboardBlankDragGeometry.enabled(minimalKeyboardMode,
                !desktopKeyboardMode && floatingKeyboard.getValue(), isFloatingResizeMode)
            val ignored = setOf<View>(customBackground, leftPaddingSpace, rightPaddingSpace,
                bottomPaddingSpace, minimalBottomHandle)
            val overPopup = (0 until popup.root.childCount).any {
                KeyboardDragHitTest.contains(popup.root.getChildAt(it), event.rawX, event.rawY)
            }
            val location = IntArray(2)
            keyboardView.getLocationOnScreen(location)
            val overSiblingControl = (listOf(floatingHideKeyboardButton) + floatingResizeCorners).any {
                KeyboardDragHitTest.contains(it, event.rawX, event.rawY)
            }
            val eligible = small &&
                KeyboardDragHitTest.contains(keyboardView, event.rawX, event.rawY) &&
                KeyboardBlankDragGeometry.containsRounded(event.rawX - location[0], event.rawY - location[1],
                    keyboardView.width.toFloat(), keyboardView.height.toFloat(), dp(FLOATING_KEYBOARD_RADIUS_DP).toFloat()) &&
                !overSiblingControl &&
                !overPopup && !KeyboardDragHitTest.contains(preedit.ui.root, event.rawX, event.rawY) &&
                !KeyboardDragHitTest.hasInteractiveTarget(keyboardView, event.rawX, event.rawY, ignored) &&
                // Do not turn the physical overlay's system gesture strip into a drag surface.
                (overlayRequestId == null || event.y < height - context.navbarFrameHeight())
            if (!blankDragSession.begin(eligible, event.pointerCount)) return false
            blankDragMinimal = minimalKeyboardMode
        }
        if (!blankDragSession.ownsStream) return false
        if (event.pointerCount > 1 && blankDragSession.cancelForAdditionalPointer()) {
            // Do not send synthetic CANCEL through the old handler's dock-on-release branch.
            keyboardView.parent?.requestDisallowInterceptTouchEvent(false)
            dragHighlightState.setActive(false)
        } else if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
            resetDragFeedback()
        } else if (blankDragSession.active) {
            dispatchOwnedBlankDrag(event)
        }
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            resetDragFeedback()
            blankDragSession.finish()
        }
        return true
    }

    private fun dispatchOwnedBlankDrag(event: MotionEvent) {
        if (blankDragMinimal) onMinimalKeyboardDrag(keyboardView, event)
        else onFloatingWindowHandleTouch(keyboardView, event)
    }

    private fun updateMinimalBottomHandle() {
        if (!inputViewHierarchyReady) return
        val margin = if (minimalKeyboardMode) KeyboardBlankDragGeometry.footerMargin(
            keyboardView.height, windowManager.view.bottom, dp(8), dp(4)) else null
        minimalBottomHandle.visibility = if (margin == null) GONE else VISIBLE
        if (margin != null) {
            val params = minimalBottomHandle.layoutParams as LayoutParams
            if (params.bottomMargin != margin) {
                minimalBottomHandle.updateLayoutParams<LayoutParams> { bottomMargin = margin }
            }
            val parent = minimalBottomHandle.parent as? android.view.ViewGroup
            if (parent != null && parent.indexOfChild(minimalBottomHandle) != parent.childCount - 1) {
                minimalBottomHandle.bringToFront()
            }
        }
    }
    private var floatingHandleDownX = 0f
    private var floatingHandleDownY = 0f
    private var floatingStartX = 0f
    private var floatingStartY = 0f
    private var floatingResizeStartWidth = 0
    private var floatingResizeStartHeight = 0
    private var floatingResizeDownX = 0f
    private var floatingResizeDownY = 0f
    private var isFloatingResizeMode = false
    private var minimalSavedX = 0f
    private var minimalSavedY = 0f

    val floatingResizeTouchInset: Int
        get() = if (isFloatingResizeMode) dp(FLOATING_RESIZE_CORNER_OFFSET_DP) else 0

    @Keep
    private val onFloatingKeyboardChangeListener = ManagedPreferenceProvider.OnChangeListener { key ->
        if (key == floatingKeyboard.key) {
            updateFloatingKeyboardLayout()
        }
    }

    private val keyboardHeightPx: Int
        get() {
            val percent = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardHeightPercentLandscape
                else -> keyboardHeightPercent
            }.getValue()
            return resources.displayMetrics.heightPixels * percent / 100
        }

    private val keyboardSidePaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardSidePaddingLandscape
                else -> keyboardSidePadding
            }.getValue()
            return dp(value)
        }

    private val keyboardBottomPaddingPx: Int
        get() {
            val value = when (resources.configuration.orientation) {
                Configuration.ORIENTATION_LANDSCAPE -> keyboardBottomPaddingLandscape
                else -> keyboardBottomPadding
            }.getValue()
            return dp(value)
        }

    /**
     * Keep near-square desktop keys while reserving a real touchpad above row one. Global mode is
     * intentionally immersive; ordinary text/number keyboards continue to use their own height.
     */
    private val desktopKeyboardHeightPx: Int
        get() {
            val configuration = resources.configuration
            val currentDisplay = display ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                service.display
            } else {
                null
            }
            val displayMode = currentDisplay?.mode
            val physicalDisplayHeight = if (displayMode == null) {
                resources.displayMetrics.heightPixels
            } else {
                when (currentDisplay.rotation) {
                    Surface.ROTATION_90, Surface.ROTATION_270 -> displayMode.physicalWidth
                    else -> displayMode.physicalHeight
                }
            }
            val configurationKey = buildString {
                append(configuration.orientation)
                append(':')
                append(configuration.screenWidthDp)
                append(':')
                append(configuration.screenHeightDp)
                append(':')
                append(configuration.densityDpi)
                append(':')
                append(currentDisplay?.displayId)
                append(':')
                append(physicalDisplayHeight)
            }
            if (configurationKey == desktopHeightConfigurationKey &&
                lockedDesktopKeyboardHeightPx > 0
            ) {
                return lockedDesktopKeyboardHeightPx
            }
            val displayWidth = resources.displayMetrics.widthPixels
            // IME resource metrics exclude the upper system/app band on V900. Desktop mode is
            // intentionally full-screen up to the current Display's navigation inset, so size
            // from the rotated physical panel. Ordinary keyboards continue using resource metrics.
            val displayHeight = physicalDisplayHeight
                .coerceAtLeast(resources.displayMetrics.heightPixels)
            val contentWidth = displayWidth - dp(DESKTOP_SIDE_PADDING_DP * 2)
            val rowsHeight = contentWidth * DESKTOP_ROW_COUNT / DESKTOP_LAYOUT_WIDTH_UNITS
            // Desktop mode overlays KawaiiBar above row one instead of reserving a second strip
            // at the top. Its former 48dp slot is now part of the mouse surface, so do not count
            // the bar twice when deriving the outer keyboard height.
            val chromeHeight = dp(
                DESKTOP_OPERATION_HEIGHT_DP + DESKTOP_VERTICAL_INSET_DP +
                        DESKTOP_TOUCHPAD_HEIGHT_DP
            )
            val minimum = displayHeight * DESKTOP_MIN_HEIGHT_PERCENT / 100
            // Keep a small strip of the controlled desktop visible above the global keyboard.
            // The matching reduction in touchpad + operation chrome below keeps all six
            // physical-key rows at exactly their current height.
            val maximum = displayHeight - dp(DESKTOP_TOP_REVEAL_DP)
            lockedDesktopKeyboardHeightPx = (rowsHeight + chromeHeight)
                .roundToInt()
                .coerceIn(minimum, maximum)
            desktopHeightConfigurationKey = configurationKey
            return lockedDesktopKeyboardHeightPx
        }

    @Keep
    private val onKeyboardSizeChangeListener = ManagedPreferenceProvider.OnChangeListener { key ->
        if (keyboardSizePrefs.any { it.key == key }) {
            updateKeyboardSize()
        }
    }

    val keyboardView: View

    private fun bringDesktopButtonsToFront() {
        desktopOperationButtons.forEach(View::bringToFront)
    }

    private fun updateDesktopCompositionPosition() {
        if (!desktopKeyboardMode || !imeWindowVisible) return
        windowManager.view.post {
            if (!desktopKeyboardMode || !imeWindowVisible) return@post
            val firstRowTop = keyboardWindow.desktopFirstRowTopOnScreen() ?: return@post
            val parent = preedit.ui.root.parent as? View ?: return@post
            val parentLocation = IntArray(2)
            parent.getLocationOnScreen(parentLocation)
            val candidateTopOnScreen = firstRowTop - kawaiiBar.view.height
            val preeditTop = (candidateTopOnScreen - parentLocation[1] -
                    preedit.ui.root.measuredHeight - dp(DESKTOP_PREEDIT_GAP_DP))
                .coerceAtLeast(0)
            val preeditLayoutParams = preedit.ui.root.layoutParams as? LayoutParams
            if (preeditLayoutParams?.topMargin != preeditTop) {
                preedit.ui.root.updateLayoutParams<LayoutParams> {
                    topMargin = preeditTop
                }
            }
            val barParent = kawaiiBar.view.parent as? View ?: return@post
            val barParentLocation = IntArray(2)
            barParent.getLocationOnScreen(barParentLocation)
            val targetBarTranslation = (
                    candidateTopOnScreen - barParentLocation[1] - kawaiiBar.view.top
                    ).toFloat()
            if (kawaiiBar.view.translationY != targetBarTranslation) {
                kawaiiBar.view.translationY = targetBarTranslation
            }
        }
    }

    init {
        // MUST call before any operation
        setupScope()

        // restore punctuation mapping in case of InputView recreation
        service.postFcitxJob {
            punctuation.updatePunctuationMapping(statusAreaActionsCached)
        }

        // make sure KeyboardWindow's view has been created before it receives any broadcast
        windowManager.addEssentialWindow(keyboardWindow, createView = true)
        windowManager.addEssentialWindow(symbolPicker)
        windowManager.addEssentialWindow(emojiPicker)
        windowManager.addEssentialWindow(emoticonPicker)
        // show KeyboardWindow by default
        windowManager.attachWindow(KeyboardWindow)

        broadcaster.onImeUpdate(fcitx.runImmediately { inputMethodEntryCached })

        customBackground.imageDrawable = theme.backgroundDrawable(keyBorder)

        keyboardView = constraintLayout {
            // allow MotionEvent to be delivered to keyboard while pressing on padding views.
            // although it should be default for apps targeting Honeycomb (3.0, API 11) and higher,
            // but it's not the case on some devices ... just set it here
            isMotionEventSplittingEnabled = true
            outlineProvider = floatingKeyboardOutline
            add(customBackground, lParams {
                centerVertically()
                centerHorizontally()
            })
            add(floatingWindowHandle, lParams(dp(FLOATING_HANDLE_SIZE_DP), dp(FLOATING_HANDLE_HEIGHT_DP)) {
                bottomOfParent()
                centerHorizontally()
            })
            add(minimalBottomHandle, lParams(dp(FLOATING_HANDLE_SIZE_DP - 8), dp(8)) {
                bottomOfParent()
                centerHorizontally()
            })
            add(floatingResizeButton, lParams(dp(FLOATING_HANDLE_SIZE_DP), dp(FLOATING_HANDLE_HEIGHT_DP)) {
                bottomOfParent()
                startToEndOf(floatingWindowHandle)
            })
            add(kawaiiBar.view, lParams(matchParent, dp(KawaiiBarComponent.HEIGHT)) {
                topOfParent()
                centerHorizontally()
            })
            add(leftPaddingSpace, lParams {
                below(kawaiiBar.view)
                startOfParent()
                bottomOfParent()
            })
            add(rightPaddingSpace, lParams {
                below(kawaiiBar.view)
                endOfParent()
                bottomOfParent()
            })
            add(windowManager.view, lParams {
                below(kawaiiBar.view)
                above(bottomPaddingSpace)
                /**
                 * set start and end constrain in [updateKeyboardSize]
                 */
            })
            add(desktopOperationArea, lParams(matchParent, dp(DESKTOP_OPERATION_HEIGHT_DP)) {
                bottomOfParent()
                centerHorizontally()
            })
            add(desktopExitButton, lParams(0, dp(DESKTOP_OPERATION_BUTTON_SIZE_DP)) {
                startOfParent()
                endToStartOf(desktopScreenSwitchButton)
                bottomOfParent()
                horizontalChainStyle = LayoutParams.CHAIN_SPREAD
                horizontalWeight = 1f
                marginStart = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                marginEnd = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                bottomMargin = dp(DESKTOP_OPERATION_BUTTON_VERTICAL_MARGIN_DP)
            })
            add(desktopScreenSwitchButton, lParams(0, dp(DESKTOP_OPERATION_BUTTON_SIZE_DP)) {
                startToEndOf(desktopExitButton)
                endToStartOf(desktopVoiceButton)
                bottomOfParent()
                horizontalWeight = 1f
                marginStart = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                marginEnd = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                bottomMargin = dp(DESKTOP_OPERATION_BUTTON_VERTICAL_MARGIN_DP)
            })
            add(desktopVoiceButton, lParams(0, dp(DESKTOP_OPERATION_BUTTON_SIZE_DP)) {
                startToEndOf(desktopScreenSwitchButton)
                endToStartOf(desktopEnterButton)
                bottomOfParent()
                horizontalWeight = 1f
                marginStart = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                marginEnd = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                bottomMargin = dp(DESKTOP_OPERATION_BUTTON_VERTICAL_MARGIN_DP)
            })
            add(desktopEnterButton, lParams(0, dp(DESKTOP_OPERATION_BUTTON_SIZE_DP)) {
                startToEndOf(desktopVoiceButton)
                endOfParent()
                bottomOfParent()
                horizontalWeight = 1f
                marginStart = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                marginEnd = dp(DESKTOP_OPERATION_BUTTON_GAP_DP)
                bottomMargin = dp(DESKTOP_OPERATION_BUTTON_VERTICAL_MARGIN_DP)
            })
            add(bottomPaddingSpace, lParams {
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
                bottomOfParent()
            })
            add(overlayHideKeyboardButton, lParams(dp(48), dp(48)) {
                startOfParent()
                bottomOfParent()
                marginStart = dp(30)
            })
            add(overlayInputMethodButton, lParams(dp(OVERLAY_PICKER_DP), dp(OVERLAY_PICKER_DP)) {
                endOfParent()
                bottomOfParent()
                marginEnd = dp(OVERLAY_PICKER_MARGIN_DP)
            })
            add(overlayGestureHandle, lParams(dp(96), dp(3)) {
                centerHorizontally()
                bottomOfParent()
                bottomMargin = dp(7)
            })
        }

        updateKeyboardSize()
        desktopOperationArea.setOnTouchListener { _, event ->
            keyboardWindow.onDesktopPondTouch(event)
        }
        kawaiiBar.setDesktopVoiceButton(desktopVoiceButton)
        windowManager.view.addOnLayoutChangeListener { _, left, top, right, bottom,
                                                       oldLeft, oldTop, oldRight, oldBottom ->
            updateMinimalBottomHandle()
            if (desktopKeyboardMode &&
                (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop)
            ) {
                refreshDesktopKeyboardHeight()
            }
            updateDesktopCompositionPosition()
        }
        preedit.ui.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateDesktopCompositionPosition()
        }
        keyboardView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateMinimalBottomHandle()
        }

        add(preedit.ui.root, lParams(matchParent, wrapContent) {
            above(keyboardView)
            centerHorizontally()
        })
        add(keyboardView, lParams(matchParent, wrapContent) {
            centerHorizontally()
            bottomOfParent()
        })
        add(floatingResizeCorners[0], lParams(dp(FLOATING_RESIZE_CORNER_SIZE_DP), dp(FLOATING_RESIZE_CORNER_SIZE_DP)) {
            startToStart = keyboardView.id
            topToTop = keyboardView.id
            marginStart = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
            topMargin = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
        })
        add(floatingResizeCorners[1], lParams(dp(FLOATING_RESIZE_CORNER_SIZE_DP), dp(FLOATING_RESIZE_CORNER_SIZE_DP)) {
            endToEnd = keyboardView.id
            topToTop = keyboardView.id
            marginEnd = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
            topMargin = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
        })
        add(floatingResizeCorners[2], lParams(dp(FLOATING_RESIZE_CORNER_SIZE_DP), dp(FLOATING_RESIZE_CORNER_SIZE_DP)) {
            endToEnd = keyboardView.id
            bottomToBottom = keyboardView.id
            marginEnd = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
            bottomMargin = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
        })
        add(floatingResizeCorners[3], lParams(dp(FLOATING_RESIZE_CORNER_SIZE_DP), dp(FLOATING_RESIZE_CORNER_SIZE_DP)) {
            startToStart = keyboardView.id
            bottomToBottom = keyboardView.id
            marginStart = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
            bottomMargin = -dp(FLOATING_RESIZE_CORNER_OFFSET_DP)
        })
        add(floatingHideKeyboardButton, lParams(dp(FLOATING_HIDE_BUTTON_SIZE_DP), dp(FLOATING_HIDE_BUTTON_SIZE_DP)) {
            startOfParent()
            bottomOfParent()
        })
        add(popup.root, lParams(matchParent, matchParent) {
            centerVertically()
            centerHorizontally()
        })

        keyboardPrefs.registerOnChangeListener(onKeyboardSizeChangeListener)
        keyboardPrefs.registerOnChangeListener(onFloatingKeyboardChangeListener)
        updateFloatingKeyboardLayout()
        inputViewHierarchyReady = true
        pendingDesktopKeyboardMode?.let { enabled ->
            pendingDesktopKeyboardMode = null
            setDesktopKeyboardMode(enabled)
        }
        pendingMinimalKeyboardMode?.let { (enabled, button) ->
            pendingMinimalKeyboardMode = null
            setMinimalKeyboardMode(enabled, button)
        }
    }

    fun toggleFloatingKeyboard(): Boolean {
        val isFloating = if (desktopKeyboardMode) true else !floatingKeyboard.getValue()
        keyboardWindow.selectFloatingKeyboard(isFloating)
        return isFloating
    }

    fun showDesktopKeyboardForPhysicalOverlay(layoutName: String? = null) {
        bottomPaddingSpace.updateLayoutParams<LayoutParams> {
            height = context.navbarFrameHeight()
        }
        overlayHideKeyboardButton.bringToFront()
        overlayInputMethodButton.bringToFront()
        overlayGestureHandle.bringToFront()
        keyboardWindow.restoreOverlayLayout(layoutName)
        updateOverlayNavigationBackground(
            keyboardWindow.overlayLayoutName() == DesktopKeyboard.Name
        )
    }

    fun physicalOverlayLayoutName(): String = keyboardWindow.overlayLayoutName()

    internal fun refreshPhysicalOverlayInputMethod(entry: InputMethodEntry) {
        if (!disposed && KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            broadcaster.onImeUpdate(entry)
        }
    }

    fun setDesktopKeyboardMode(enabled: Boolean) {
        if (enabled) cancelFloatingCursor()
        if (!inputViewHierarchyReady) {
            pendingDesktopKeyboardMode = enabled
            return
        }
        val modeChanged = desktopKeyboardModeState.synchronize(enabled) {
            // Candidate components can outlive an InputView generation. Always reapply the
            // current mode so a stale white desktop override cannot survive on a light bar.
            kawaiiBar.setDesktopKeyboardMode(it)
        }
        updateOverlayNavigationBackground(enabled)
        if (!modeChanged) {
            if (enabled) refreshDesktopKeyboardHeight()
            return
        }
        if (enabled) {
            keyboardWindow.setDesktopSystemBottomInset(lastNavigationBottomInset.coerceAtLeast(0))
        }
        desktopOperationArea.visibility = if (enabled) VISIBLE else GONE
        desktopOperationButtons.filter { it !== desktopVoiceButton }.forEach {
            it.visibility = if (enabled) VISIBLE else GONE
        }
        desktopOperationButtons.forEach { button ->
            val isEnter = button === desktopEnterButton
            button.setPhysicalKeyStyle(
                enabled,
                if (enabled && isEnter) DESKTOP_ENTER_PRESSED_COLOR
                else if (enabled) DESKTOP_KEY_COLOR else theme.altKeyBackgroundColor,
                if (enabled) DESKTOP_KEY_HIGHLIGHT_COLOR else theme.keyPressHighlightColor,
                restColor = if (!enabled) null
                else if (isEnter) DESKTOP_ENTER_KEY_COLOR else DESKTOP_KEY_COLOR
            )
            button.physicalReleaseSoundEnabled = !enabled
            button.setIconTintColor(if (enabled) Color.WHITE else theme.altKeyTextColor)
            if (button === desktopEnterButton) {
                // The remote key path already provides the definitive Enter feedback. Playing a
                // second local key-down sample here made one press sound like two submissions.
                button.keyDownSoundEnabled = !enabled
                button.physicalReleaseSoundEnabled = false
            }
            if (button === desktopVoiceButton && enabled) {
                // Voice retains its hold-to-talk lifecycle but intentionally emits no key sound,
                // release sound, haptic, keycap animation, ripple, or aquarium reaction.
                button.keyDownSoundEnabled = false
                button.physicalReleaseSoundEnabled = false
                button.gestureHapticEnabled = false
            }
        }
        if (enabled) {
            bringDesktopButtonsToFront()
            kawaiiBar.view.bringToFront()
            // Explicitly hide floating‑keyboard controls so they never appear
            // alongside the desktop operation bar.
            floatingHideKeyboardButton.visibility = GONE
            floatingWindowHandle.visibility = GONE
            floatingResizeButton.visibility = GONE
        } else {
            kawaiiBar.view.translationY = 0f
            updateFloatingKeyboardLayout()
        }
        kawaiiBar.view.setBackgroundColor(
            if (enabled) DESKTOP_SURFACE_COLOR
            else if (keyBorder) Color.TRANSPARENT else theme.barColor
        )
        desktopOperationArea.setBackgroundColor(
            if (enabled) DESKTOP_TOOLBAR_COLOR else Color.TRANSPARENT
        )
        keyboardView.setBackgroundColor(if (enabled) DESKTOP_SURFACE_COLOR else Color.TRANSPARENT)
        customBackground.imageDrawable = if (enabled) {
            ColorDrawable(DESKTOP_SURFACE_COLOR)
        } else {
            theme.backgroundDrawable(keyBorder)
        }
        keyboardView.updateLayoutParams<LayoutParams> {
            // Keep the desktop surface at the full physical-panel height. The navigation inset
            // is already applied inside this view by bottomPaddingSpace, and DesktopKeyboard
            // yields the same amount from its flexible touch header. Subtracting it here as well
            // shifted the whole keyboard down by one system-bar height and squeezed all six key
            // rows (most visibly A/B/C/D) even though the upper screen band was still unused.
            height = if (enabled) desktopKeyboardHeightPx else wrapContent
            if (enabled) width = matchParent
            if (enabled) {
                topToBottom = unset
            } else {
                topToBottom = unset
            }
        }
        preedit.ui.root.updateLayoutParams<LayoutParams> {
            if (enabled) {
                width = matchParent
                topOfParent()
                bottomToTop = unset
                topMargin = dp(KawaiiBarComponent.HEIGHT + 4)
            } else {
                topToTop = unset
                bottomToTop = keyboardView.id
                topMargin = 0
            }
        }
        if (enabled) resetFloatingKeyboardPosition(0f)
        if (enabled) preedit.ui.root.bringToFront()
        updateKeyboardSize()
        updateDesktopCompositionPosition()
    }

    fun setMinimalKeyboardMode(enabled: Boolean, voiceButton: ToolButton?) {
        if (enabled) cancelFloatingCursor()
        if (!inputViewHierarchyReady) {
            pendingMinimalKeyboardMode = enabled to voiceButton
            return
        }
        val changed = minimalKeyboardMode != enabled
        if (changed) resetDragFeedback()
        minimalKeyboardMode = enabled
        minimalBottomHandle.visibility = GONE
        keyboardView.alpha = 1f
        kawaiiBar.setMinimalKeyboardMode(
            enabled,
            if (enabled) voiceButton else desktopVoiceButton
        )
        if (enabled) {
            kawaiiBar.view.visibility = GONE
            floatingWindowHandle.visibility = GONE
            floatingResizeButton.visibility = GONE
            floatingHideKeyboardButton.visibility = GONE
            floatingResizeCorners.forEach { it.visibility = GONE }
            keyboardView.clipToOutline = true
            keyboardView.elevation = dp(FLOATING_KEYBOARD_ELEVATION_DP).toFloat()
            keyboardView.updateLayoutParams<LayoutParams> {
                width = minimalKeyboardWidthPx
                height = dp(MINIMAL_KEYBOARD_HEIGHT_DP) +
                    if (overlayRequestId != null) context.navbarFrameHeight()
                    else lastNavigationBottomInset.coerceAtLeast(0)
            }
            updateKeyboardSize()
            keyboardView.post {
                if (minimalKeyboardMode) {
                    restoreMinimalKeyboardPosition()
                }
            }
        } else if (changed) {
            // Do not let the previous compact panel survive until a posted floating-layout
            // callback: the physical Overlay clips its children during that intervening frame.
            resetFloatingKeyboardPosition(0f)
            keyboardView.clipToOutline = false
            keyboardView.clipBounds = null
            keyboardView.elevation = 0f
            kawaiiBar.view.visibility = VISIBLE
            keyboardView.updateLayoutParams<LayoutParams> {
                width = matchParent
                height = if (desktopKeyboardMode) desktopKeyboardHeightPx else wrapContent
            }
            if (desktopKeyboardMode) {
                updateKeyboardSize()
            } else {
                updateFloatingKeyboardLayout()
            }
            keyboardView.invalidateOutline()
        }
        if (changed) keyboardView.post {
            Log.i("KBoardLayout", "minimal=$minimalKeyboardMode desktop=$desktopKeyboardMode " +
                "overlay=${overlayRequestId != null} panel=${keyboardView.width}x${keyboardView.height} " +
                "offset=${keyboardView.translationX},${keyboardView.translationY} " +
                "content=${windowManager.view.width}x${windowManager.view.height} " +
                "clip=${keyboardView.clipToOutline} alpha=${keyboardView.alpha}")
        }
    }

    fun setMinimalVoicePreview(preview: View?) {
        keyboardWindow.setMinimalVoicePreview(preview)
    }

    fun minimalTouchableBounds(): android.graphics.Rect? {
        if (!minimalKeyboardMode) return null
        val location = IntArray(2)
        keyboardView.getLocationInWindow(location)
        return android.graphics.Rect(
            location[0], location[1],
            location[0] + keyboardView.width, location[1] + keyboardView.height
        )
    }

    /** Ordinary IME only; the remote physical overlay owns a separate window contract. */
    internal val usesFloatingImeInsets: Boolean
        get() = !disposed && overlayRequestId == null && !desktopKeyboardMode &&
            (minimalKeyboardMode || floatingKeyboard.getValue())

    internal fun ordinaryFloatingTouchableRegion(): android.graphics.Region? {
        if (!usesFloatingImeInsets) return null
        val region = android.graphics.Region()
        val location = IntArray(2)
        val visible = android.graphics.Rect()
        fun include(view: View) {
            if (!view.isShown || view.alpha <= 0f || view.width <= 0 || view.height <= 0) return
            if (!view.getLocalVisibleRect(visible)) return
            view.getLocationInWindow(location)
            visible.offset(location[0], location[1])
            region.op(visible, android.graphics.Region.Op.UNION)
        }
        include(keyboardView)
        include(preedit.ui.root)
        include(floatingHideKeyboardButton)
        floatingResizeCorners.forEach(::include)
        // popup.root is a full-screen transparent container, not a touch target itself.
        for (index in 0 until popup.root.childCount) include(popup.root.getChildAt(index))
        return region
    }

    private fun updateFloatingImeContentBounds() {
        if (overlayRequestId != null) return
        val params = layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
        // Preserve the independently verified ordinary floating touch/transparent-window fix.
        // Half-screen and voice mode do not reserve this margin.
        val bottom = if (!minimalKeyboardMode && !desktopKeyboardMode && floatingKeyboard.getValue())
            lastNavigationBottomInset.coerceAtLeast(0) else 0
        if (params.bottomMargin != bottom) {
            updateLayoutParams<android.view.ViewGroup.MarginLayoutParams> { bottomMargin = bottom }
        }
    }

    fun onMinimalKeyboardDrag(view: View, event: MotionEvent): Boolean {
        if (!minimalKeyboardMode) return false
        if (event.pointerCount > 1) floatingDragHadMultiplePointers = true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragHighlightState.setActive(true)
                floatingDragHadMultiplePointers = event.pointerCount > 1
                floatingHandleDownX = event.rawX
                floatingHandleDownY = event.rawY
                floatingStartX = keyboardView.translationX
                floatingStartY = keyboardView.translationY
                view.parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateMinimalKeyboardPosition(
                    floatingStartX + event.rawX - floatingHandleDownX,
                    floatingStartY + event.rawY - floatingHandleDownY
                )
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragHighlightState.setActive(false)
                // Retain the independently verified single-pointer release-endpoint fix.
                if (event.actionMasked == MotionEvent.ACTION_UP && !floatingDragHadMultiplePointers) {
                    updateMinimalKeyboardPosition(
                        floatingStartX + event.rawX - floatingHandleDownX,
                        floatingStartY + event.rawY - floatingHandleDownY
                    )
                }
                view.parent.requestDisallowInterceptTouchEvent(false)
                minimalSavedX = keyboardView.translationX
                minimalSavedY = keyboardView.translationY
                saveMinimalKeyboardPosition()
                return true
            }
        }
        return false
    }

    private val minimalKeyboardWidthPx: Int
        get() {
            val screenWidth = resources.displayMetrics.widthPixels
            return (screenWidth * MINIMAL_KEYBOARD_WIDTH_PERCENT / 100)
                .coerceAtMost(dp(MINIMAL_KEYBOARD_MAX_WIDTH_DP))
                .coerceAtLeast(dp(MINIMAL_KEYBOARD_MIN_WIDTH_DP).coerceAtMost(screenWidth))
        }

    private fun minimalPositionKey(axis: String): String {
        val displayId = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.displayId
        } else {
            display?.displayId
        }
        return "${displayId ?: 0}_${resources.configuration.orientation}_$axis"
    }

    private fun minimalVerticalTranslationRange(): Pair<Float, Float> {
        val availableTravel = (height - keyboardView.height).coerceAtLeast(0).toFloat()
        val statusInset = ViewCompat.getRootWindowInsets(this)
            ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top ?: 0
        // On some Android 12 IME windows the status-bar inset is reported as zero even though
        // the main display still reserves that strip for SystemUI touch handling.
        val mainDisplayStatusHeight = if (display?.displayId == android.view.Display.DEFAULT_DISPLAY) {
            val resourceId = resources.getIdentifier("status_bar_height", "dimen", "android")
            if (resourceId != 0) resources.getDimensionPixelSize(resourceId) else 0
        } else 0
        val screenOrigin = IntArray(2)
        getLocationOnScreen(screenOrigin)
        val safeTop = (maxOf(statusInset, mainDisplayStatusHeight) - screenOrigin[1] +
            dp(MINIMAL_STATUS_BAR_CLEARANCE_DP)).coerceIn(0, availableTravel.toInt())
        return (safeTop - availableTravel) to 0f
    }

    private fun saveMinimalKeyboardPosition() {
        val centeredLeft = (width - keyboardView.width) / 2f
        val minX = -centeredLeft
        val maxX = width - centeredLeft - keyboardView.width
        val (minY, maxY) = minimalVerticalTranslationRange()
        context.getSharedPreferences("minimal_keyboard_position", Context.MODE_PRIVATE).edit()
            .putPosition(minimalPositionKey("x"), minimalSavedX, minX, maxX)
            .putPosition(minimalPositionKey("y"), minimalSavedY, minY, maxY)
            .apply()
    }

    private fun restoreMinimalKeyboardPosition() {
        val prefs = context.getSharedPreferences("minimal_keyboard_position", Context.MODE_PRIVATE)
        val centeredLeft = (width - keyboardView.width) / 2f
        val minX = -centeredLeft
        val maxX = width - centeredLeft - keyboardView.width
        val (minY, maxY) = minimalVerticalTranslationRange()
        minimalSavedX = prefs.position(minimalPositionKey("x"), minX, maxX, 0f)
        minimalSavedY = prefs.position(minimalPositionKey("y"), minY, maxY, 0f)
        updateMinimalKeyboardPosition(minimalSavedX, minimalSavedY)
    }

    private fun updateMinimalKeyboardPosition(x: Float, y: Float) {
        if (!minimalKeyboardMode) return
        val centeredLeft = (width - keyboardView.width) / 2f
        val minX = -centeredLeft
        val maxX = width - centeredLeft - keyboardView.width
        val (minY, maxY) = minimalVerticalTranslationRange()
        keyboardView.translationX = clampToLayoutRange(x, minX, maxX)
        keyboardView.translationY = clampToLayoutRange(y, minY, maxY)
        preedit.ui.root.translationX = keyboardView.translationX
        preedit.ui.root.translationY = keyboardView.translationY
        // Refresh the IME touchable region after dragging; transparent space stays usable.
        requestLayout()
    }

    private fun updateOverlayNavigationBackground(desktopMode: Boolean) {
        if (overlayRequestId == null) return
        bottomPaddingSpace.setBackgroundColor(
            if (desktopMode) DESKTOP_SURFACE_COLOR else theme.barColor
        )
    }

    private fun refreshDesktopKeyboardHeight() {
        if (!desktopKeyboardMode) return
        val targetHeight = desktopKeyboardHeightPx
        if (keyboardView.layoutParams.height == targetHeight) return
        keyboardView.updateLayoutParams<LayoutParams> {
            height = targetHeight
        }
    }

    private val floatingEndSpace: Int
        get() = if (overlayRequestId != null) dp(OVERLAY_PICKER_DP) + dp(OVERLAY_PICKER_MARGIN_DP)
        else dp(FLOATING_RESIZE_CORNER_SIZE_DP) - dp(FLOATING_RESIZE_CORNER_OFFSET_DP)

    private val floatingWidthPercentRange: IntRange
        get() = floatingWidthRange(resources.displayMetrics.widthPixels, dp(FLOATING_HANDLE_SIZE_DP),
            floatingEndSpace, dp(4))

    private fun fitFloatingFooter(panelWidth: Int) {
        val size = floatingControlWidth(panelWidth, dp(FLOATING_HANDLE_SIZE_DP), floatingEndSpace, dp(4))
        if (floatingWindowHandle.layoutParams.width == size) return
        floatingWindowHandle.updateLayoutParams { width = size }
        floatingResizeButton.updateLayoutParams { width = size }
    }

    private fun updateFloatingKeyboardLayout() {
        resetDragFeedback()
        if (!floatingKeyboard.getValue() || desktopKeyboardMode || minimalKeyboardMode) {
            cancelFloatingCursor()
            temporarilyMoved = false
        }
        if (minimalKeyboardMode) {
            floatingWindowHandle.visibility = GONE
            floatingResizeButton.visibility = GONE
            floatingHideKeyboardButton.visibility = GONE
            floatingResizeCorners.forEach { it.visibility = GONE }
            updateKeyboardSize()
            return
        }
        // Desktop mode owns the full physical panel even when the user previously enabled the
        // floating keyboard. Keep that preference intact so it can be restored after desktop
        // mode ends, but never let it shrink or translate the desktop surface.
        val isFloating = floatingKeyboard.getValue() && !desktopKeyboardMode
        val width = if (isFloating) {
            resources.displayMetrics.widthPixels * floatingKeyboardWidthPercent.getValue()
                .coerceIn(floatingWidthPercentRange) / 100
        } else {
            matchParent
        }
        val translationY = if (isFloating) -dp(FLOATING_KEYBOARD_BOTTOM_OFFSET_DP).toFloat() else 0f
        keyboardView.updateLayoutParams<LayoutParams> {
            this.width = width
        }
        preedit.ui.root.updateLayoutParams<LayoutParams> {
            this.width = width
        }
        floatingWindowHandle.visibility = if (isFloating) VISIBLE else GONE
        floatingResizeButton.visibility = if (isFloating) VISIBLE else GONE
        floatingHideKeyboardButton.visibility = if (isFloating) VISIBLE else GONE
        if (isFloating) {
            fitFloatingFooter(width)
            floatingWindowHandle.bringToFront()
            floatingResizeButton.bringToFront()
            floatingHideKeyboardButton.bringToFront()
            floatingResizeCorners.forEach { it.bringToFront() }
        }
        setFloatingResizeMode(isFloating && isFloatingResizeMode)
        keyboardWindow.setFloatingMode(isFloating)
        keyboardView.clipToOutline = isFloating
        keyboardView.elevation = if (isFloating) dp(FLOATING_KEYBOARD_ELEVATION_DP).toFloat() else 0f
        updateKeyboardSize()
        keyboardView.post {
            if (minimalKeyboardMode || desktopKeyboardMode) return@post
            if (isFloating != floatingKeyboard.getValue()) return@post
            // The mode may change again before this posted layout callback runs (for example
            // floating -> docked -> desktop in the same IME transition). Never apply floating
            // bounds to the new full-screen geometry.
            if (isFloating) {
                if (!temporarilyMoved) restoreFloatingKeyboardPosition()
            } else {
                resetFloatingKeyboardPosition(translationY)
            }
        }
    }

    private fun onFloatingWindowHandleTouch(view: View, event: MotionEvent): Boolean {
        if (!floatingKeyboard.getValue()) return false
        if (event.pointerCount > 1) floatingDragHadMultiplePointers = true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragHighlightState.setActive(true)
                floatingDragHadMultiplePointers = event.pointerCount > 1
                floatingHandleDownX = event.rawX
                floatingHandleDownY = event.rawY
                floatingStartX = keyboardView.translationX
                floatingStartY = keyboardView.translationY
                view.parent.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateFloatingKeyboardPosition(
                    floatingStartX + event.rawX - floatingHandleDownX,
                    floatingStartY + event.rawY - floatingHandleDownY
                )
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                dragHighlightState.setActive(false)
                // Retain the independently verified single-pointer release-endpoint fix.
                if (event.actionMasked == MotionEvent.ACTION_UP && !floatingDragHadMultiplePointers) {
                    updateFloatingKeyboardPosition(
                        floatingStartX + event.rawX - floatingHandleDownX,
                        floatingStartY + event.rawY - floatingHandleDownY
                    )
                }
                view.parent.requestDisallowInterceptTouchEvent(false)
                val moved = keyboardView.translationX.roundToInt() != floatingStartX.roundToInt() ||
                        keyboardView.translationY.roundToInt() != floatingStartY.roundToInt()
                if (!commitFloatingDrag(temporarilyMoved,
                        event.actionMasked == MotionEvent.ACTION_UP && !floatingDragHadMultiplePointers,
                        moved)) return true
                if (keyboardView.translationY >= -dp(FLOATING_KEYBOARD_DOCK_THRESHOLD_DP)) {
                    keyboardWindow.selectFloatingKeyboard(false)
                } else {
                    saveFloatingKeyboardPosition()
                }
                return true
            }
        }
        return false
    }

    private fun setFloatingResizeMode(enabled: Boolean) {
        isFloatingResizeMode = enabled
        val visibility = if (enabled && floatingKeyboard.getValue()) VISIBLE else GONE
        floatingResizeCorners.forEach { it.visibility = visibility }
        if (enabled) {
            keyboardView.post {
                if (floatingKeyboard.getValue() && !desktopKeyboardMode) {
                    updateFloatingKeyboardPosition(
                        keyboardView.translationX,
                        keyboardView.translationY
                    )
                }
            }
        }
    }

    private fun onFloatingResizeCornerTouch(event: MotionEvent, horizontal: Int, vertical: Int): Boolean {
        if (!isFloatingResizeMode || !floatingKeyboard.getValue()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                floatingResizeDownX = event.rawX
                floatingResizeDownY = event.rawY
                floatingResizeStartWidth = keyboardView.width
                floatingResizeStartHeight = keyboardView.height
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val deltaX = (event.rawX - floatingResizeDownX) * horizontal
                val deltaY = (event.rawY - floatingResizeDownY) * vertical
                resizeFloatingKeyboard(floatingResizeStartWidth + deltaX, floatingResizeStartHeight + deltaY)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                saveFloatingKeyboardSize()
                setFloatingResizeMode(false)
                return true
            }
        }
        return false
    }

    private fun resizeFloatingKeyboard(requestedWidth: Float, requestedHeight: Float) {
        val range = floatingWidthPercentRange
        val width = requestedWidth.roundToInt().coerceIn(
            resources.displayMetrics.widthPixels * range.first / 100,
            resources.displayMetrics.widthPixels * range.last / 100
        )
        val keyboardHeight = requestedHeight.roundToInt().coerceIn(
            keyboardHeightPx * FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT / 100,
            keyboardHeightPx * FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT / 100
        )
        keyboardView.updateLayoutParams<LayoutParams> { this.width = width }
        preedit.ui.root.updateLayoutParams<LayoutParams> { this.width = width }
        fitFloatingFooter(width)
        windowManager.view.updateLayoutParams { height = keyboardHeight - dp(FLOATING_HANDLE_HEIGHT_DP) }
        updateFloatingKeyboardPosition(keyboardView.translationX, keyboardView.translationY)
    }

    private fun saveFloatingKeyboardSize() {
        floatingKeyboardWidthPercent.setValue(
            (keyboardView.width * 100 / resources.displayMetrics.widthPixels)
                .coerceIn(floatingWidthPercentRange)
        )
        floatingKeyboardHeightPercent.setValue(
            (windowManager.view.height * 100 / keyboardHeightPx)
                .coerceIn(FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT, FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT)
        )
    }

    private fun updateFloatingKeyboardPosition(x: Float, y: Float) {
        if (!floatingKeyboard.getValue() || desktopKeyboardMode) {
            resetFloatingKeyboardPosition()
            return
        }
        val panelLeft = (width - keyboardView.width) / 2f
        val resizeCornerInset = if (isFloatingResizeMode) dp(FLOATING_RESIZE_CORNER_OFFSET_DP).toFloat() else 0f
        val minX = -panelLeft + resizeCornerInset
        val maxX = width - panelLeft - keyboardView.width - resizeCornerInset
        val minY = -(height - keyboardView.height).toFloat() + resizeCornerInset
        val maxY = -resizeCornerInset
        // During a relayout the parent and keyboard can briefly report incompatible sizes.
        // Center that axis for the frame instead of passing an empty range to coerceIn().
        keyboardView.translationX = clampToLayoutRange(x, minX, maxX)
        keyboardView.translationY = clampToLayoutRange(y, minY, maxY)
        preedit.ui.root.translationX = keyboardView.translationX
        preedit.ui.root.translationY = keyboardView.translationY
        floatingResizeCorners.forEach {
            it.translationX = keyboardView.translationX
            it.translationY = keyboardView.translationY
        }
        updateFloatingHideKeyboardButtonPosition()
        if (overlayRequestId == null) requestLayout()
    }

    private fun resetFloatingKeyboardPosition(y: Float = 0f) {
        keyboardView.translationX = 0f
        keyboardView.translationY = y
        preedit.ui.root.translationX = 0f
        preedit.ui.root.translationY = y
        floatingResizeCorners.forEach {
            it.translationX = 0f
            it.translationY = y
        }
    }

    private fun clampToLayoutRange(value: Float, min: Float, max: Float): Float =
        if (min <= max) value.coerceIn(min, max) else (min + max) / 2f

    private fun updateFloatingHideKeyboardButtonPosition() {
        if (!floatingKeyboard.getValue()) return
        floatingHideKeyboardButton.post {
            floatingHideKeyboardButton.x = keyboardView.x
            floatingHideKeyboardButton.y = keyboardView.y + keyboardView.height -
                    floatingHideKeyboardButton.height + dp(FLOATING_HIDE_BUTTON_OFFSET_DP)
        }
    }

    private val canAvoidCursor: Boolean
        get() = usesFloatingImeInsets && !minimalKeyboardMode && !isFloatingResizeMode &&
                !KBoardOverlaySession.isPhysicalOverlayActive

    internal fun cancelFloatingCursor() {
        cursorRequest?.cancel()
        cursorRequest = null
    }

    internal fun beginFloatingCursor(info: EditorInfo, request: () -> Boolean) {
        cancelFloatingCursor()
        if (!canAvoidCursor) return
        if (temporarilyMoved) {
            temporarilyMoved = false
            restoreFloatingKeyboardPosition()
        }
        if (KBoardOverlaySession.isOverlayEditor(info) || info.initialSelStart < 0 ||
            info.initialSelStart != info.initialSelEnd) return
        val editor = DesktopNavigationHideBridge.editorDisplayId(context.applicationContext, info.packageName)
            ?: return
        if (editor < 0 || (display != null && display?.displayId != editor)) return
        cursorRequest = FloatingCursorRequest(SystemClock.uptimeMillis(), editor, info.initialSelStart)
        if (!request()) cancelFloatingCursor()
    }

    internal fun takeFloatingCursor(request: FloatingCursorRequest, now: Long, shown: Boolean): Boolean {
        if (cursorRequest !== request) return false
        cursorRequest = null
        // Switching fields need not trigger onWindowShown again. Use the actual view state.
        return request.consume(now) && shown
    }

    internal fun onFloatingCursor(info: CursorAnchorInfo) {
        val request = cursorRequest ?: return
        if (!request.matches(info.selectionStart, info.selectionEnd)) return
        if (!canAvoidCursor) {
            cancelFloatingCursor()
            return
        }
        val x = info.insertionMarkerHorizontal
        val points = floatArrayOf(x, info.insertionMarkerTop, x, info.insertionMarkerBottom)
        val visible = info.insertionMarkerFlags and CursorAnchorInfo.FLAG_HAS_VISIBLE_REGION != 0
        val matrix = info.matrix
        val localMarkerCenter = if (Build.VERSION.SDK_INT == 31 && Build.DEVICE == "hi3781v730" &&
            matrix.isAffine && !matrix.isIdentity && x >= 0 && points[1] >= 0) {
            val values = FloatArray(9)
            matrix.getValues(values)
            if (values[Matrix.MSCALE_X] == 1f && values[Matrix.MSCALE_Y] == 1f &&
                values[Matrix.MSKEW_X] == 0f && values[Matrix.MSKEW_Y] == 0f) {
                FloatPosition(x, (points[1] + points[3]) / 2)
            } else null
        } else null
        matrix.mapPoints(points)
        // The first callback can precede measurement. Check the same request again at draw time:
        // a touch, a new editor, a different display or a hide invalidates the pending move.
        doOnPreDraw {
            if (!takeFloatingCursor(request, SystemClock.uptimeMillis(), isShown) || !canAvoidCursor ||
                keyboardView.width <= 0 || keyboardView.height <= 0) return@doOnPreDraw
            val location = IntArray(2)
            getLocationOnScreen(location)
            val safe = cursorProtection(
                request.editorDisplay, display?.displayId, visible,
                points[0] - location[0], points[1] - location[1],
                points[2] - location[0], points[3] - location[1], dp(48), dp(24)
            ) ?: return@doOnPreDraw
            // Start at the saved manual position even if the initial layout post is still queued.
            restoreFloatingKeyboardPosition()
            val panel = FloatBox(keyboardView.x, keyboardView.y,
                keyboardView.x + keyboardView.width, keyboardView.y + keyboardView.height)
            val target = floatingPosition(width, height, panel, safe, dp(8).toFloat(), localMarkerCenter)
            if (target.x != panel.left || target.y != panel.top) {
                temporarilyMoved = true
                updateFloatingKeyboardPosition(target.x - keyboardView.left, target.y - keyboardView.top)
            }
        }
        invalidate()
    }

    private fun restoreFloatingKeyboardPosition() {
        if (!floatingKeyboard.getValue() || desktopKeyboardMode) {
            resetFloatingKeyboardPosition()
            return
        }
        val panelLeft = (width - keyboardView.width) / 2f
        val minX = -panelLeft
        val maxX = panelLeft
        val minY = -(height - keyboardView.height).toFloat()
        val maxY = 0f
        val prefs = floatingKeyboardPositionX.sharedPreferences
        val x = prefs.position(floatingKeyboardPositionX.key, minX, maxX, 0f)
        val y = prefs.position(floatingKeyboardPositionY.key, minY, maxY, minY / 2f)
        updateFloatingKeyboardPosition(x, y)
    }

    private fun saveFloatingKeyboardPosition() {
        if (!floatingKeyboard.getValue() || desktopKeyboardMode) return
        temporarilyMoved = false
        val panelLeft = (width - keyboardView.width) / 2f
        val minX = -panelLeft
        val maxX = panelLeft
        val minY = -(height - keyboardView.height).toFloat()
        val maxY = 0f
        floatingKeyboardPositionX.sharedPreferences.edit()
            .putPosition(floatingKeyboardPositionX.key, keyboardView.translationX, minX, maxX)
            .putPosition(floatingKeyboardPositionY.key, keyboardView.translationY, minY, maxY)
            .apply()
    }

    private fun SharedPreferences.Editor.putPosition(
        key: String, value: Float, min: Float, max: Float
    ): SharedPreferences.Editor {
        val saved = KeyboardPosition.save(value, min, max)
        return putInt(key, saved.legacy).putFloat("${key}_fraction", saved.fraction)
    }

    private fun SharedPreferences.position(key: String, min: Float, max: Float, default: Float): Float {
        val legacy = runCatching { getInt(key, -1) }.getOrDefault(-1)
        if (legacy < 0) return default
        val fraction = runCatching { getFloat("${key}_fraction", Float.NaN) }.getOrDefault(Float.NaN)
        return KeyboardPosition.restore(legacy, fraction, min, max)
    }

    private fun updateKeyboardSize() {
        keyboardView.post { if (!disposed) updateMinimalBottomHandle() }
        updateFloatingImeContentBounds()
        windowManager.view.updateLayoutParams {
            height = if (desktopKeyboardMode || minimalKeyboardMode) {
                0
            } else if (floatingKeyboard.getValue()) {
                keyboardHeightPx * floatingKeyboardHeightPercent.getValue()
                    .coerceIn(FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT, FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT) / 100
            } else {
                keyboardHeightPx
            }
        }
        bottomPaddingSpace.updateLayoutParams {
            height = if (overlayRequestId != null) {
                context.navbarFrameHeight()
            } else if (desktopKeyboardMode || minimalKeyboardMode || floatingKeyboard.getValue()) {
                0
            } else {
                keyboardBottomPaddingPx
            }
        }
        windowManager.view.updateLayoutParams<LayoutParams> {
            if (desktopKeyboardMode) {
                // KawaiiBar is translated to the bottom of the desktop header. Starting the
                // keyboard window below its original top slot left another 48dp dead band above
                // the touchpad. Reclaim that band only in desktop mode.
                topToBottom = unset
                topOfParent()
                bottomToTop = unset
                // The aquarium is owned by DesktopKeyboard. Let that single surface continue
                // behind the operation buttons so koi can swim through the complete pond. The
                // desktop keyboard reserves this button height internally for its key rows.
                above(bottomPaddingSpace)
            } else if (minimalKeyboardMode) {
                topToBottom = unset
                topOfParent()
                bottomToTop = unset
                above(bottomPaddingSpace)
            } else if (floatingKeyboard.getValue()) {
                topToTop = unset
                below(kawaiiBar.view)
                bottomToTop = unset
                above(floatingWindowHandle)
            } else {
                topToTop = unset
                below(kawaiiBar.view)
                bottomToTop = unset
                above(bottomPaddingSpace)
            }
        }
        // These controls are siblings of the keyboard window. Moving only windowManager.view
        // would leave the visible HOME/BACK/mouse/voice/hide controls inside the navigation bar's
        // touch-owned region, so all desktop bottom overlays share the same safe-area anchor.
        (listOf(desktopOperationArea) + desktopOperationButtons).forEach { view ->
            view.updateLayoutParams<LayoutParams> {
                if (desktopKeyboardMode) {
                    bottomToBottom = unset
                    above(bottomPaddingSpace)
                } else {
                    bottomToTop = unset
                    bottomOfParent()
                }
            }
        }
        val sidePadding = if (desktopKeyboardMode || minimalKeyboardMode) {
            dp(DESKTOP_SIDE_PADDING_DP)
        } else {
            keyboardSidePaddingPx
        }
        if (sidePadding == 0) {
            // hide side padding space views when unnecessary
            leftPaddingSpace.visibility = GONE
            rightPaddingSpace.visibility = GONE
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToEnd = unset
                endToStart = unset
                startOfParent()
                endOfParent()
            }
        } else {
            leftPaddingSpace.visibility = VISIBLE
            rightPaddingSpace.visibility = VISIBLE
            leftPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            rightPaddingSpace.updateLayoutParams {
                width = sidePadding
            }
            windowManager.view.updateLayoutParams<LayoutParams> {
                startToStart = unset
                endToEnd = unset
                startToEndOf(leftPaddingSpace)
                endToStartOf(rightPaddingSpace)
            }
        }
        preedit.ui.root.setPadding(sidePadding, 0, sidePadding, 0)
        kawaiiBar.view.setPadding(sidePadding, 0, sidePadding, 0)
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val displayId = display?.displayId ?: android.view.Display.INVALID_DISPLAY
        val bottomInset = getNavBarBottomInset(insets)
        val statusTopInset = WindowInsetsCompat.toWindowInsetsCompat(insets, this)
            .getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars()).top
        // A physical Overlay is not a system IME window. Its bottom navigation strip is rendered
        // inside bottomPaddingSpace, so applying the WindowManager-reported inset as an additional
        // margin creates a second blank strip after ordinary/desktop mode switches.
        val appliedBottomInset = if (overlayRequestId != null) 0 else bottomInset
        bottomPaddingSpace.updateLayoutParams<LayoutParams> {
            // Assign the current Display's value; never add to the previous margin. This makes
            // repeated D0/D2 migration and rotation idempotent.
            bottomMargin = appliedBottomInset
        }
        if (displayId != lastInsetsDisplayId || appliedBottomInset != lastNavigationBottomInset ||
            statusTopInset != lastStatusBarTopInset) {
            Log.i(
                INSETS_LOG_TAG,
                "apply display=$displayId navigationBottom=$appliedBottomInset desktop=$desktopKeyboardMode"
            )
            lastInsetsDisplayId = displayId
            lastNavigationBottomInset = appliedBottomInset
            lastStatusBarTopInset = statusTopInset
            updateFloatingImeContentBounds()
            if (minimalKeyboardMode && overlayRequestId == null) {
                keyboardView.updateLayoutParams<LayoutParams> {
                    height = dp(MINIMAL_KEYBOARD_HEIGHT_DP) + appliedBottomInset
                }
            }
            if (minimalKeyboardMode) keyboardView.post {
                if (minimalKeyboardMode) {
                    updateMinimalKeyboardPosition(
                        keyboardView.translationX, keyboardView.translationY
                    )
                }
            }
            if (desktopKeyboardMode) {
                // Preserve key/button height. Only the intentionally oversized desktop touchpad
                // yields the pixels occupied by this Display's system navigation bar.
                keyboardWindow.setDesktopSystemBottomInset(appliedBottomInset)
                refreshDesktopKeyboardHeight()
            }
        }
        return insets
    }

    /**
     * Refresh insets from the ViewRoot currently hosting this reusable IME hierarchy. Android 12
     * may finish cross-display reparenting one frame after the service callback, so issue one
     * immediate request plus one coalesced posted request. Older queued requests are removed.
     */
    fun requestCurrentDisplayInsets(reason: String) {
        if (disposed) return
        removeCallbacks(deferredInsetsRefresh)
        val displayId = display?.displayId ?: android.view.Display.INVALID_DISPLAY
        Log.i(
            INSETS_LOG_TAG,
            "request display=$displayId reason=$reason attached=$isAttachedToWindow"
        )
        if (isAttachedToWindow) requestApplyInsets()
        post(deferredInsetsRefresh)
    }

    /**
     * called when [InputView] is about to show, or restart
     */
    fun startInput(info: EditorInfo, capFlags: CapabilityFlags, restarting: Boolean = false) {
        broadcaster.onStartInput(info, capFlags)
        returnKeyDrawable.updateDrawableOnEditorInfo(info)
        if (focusChangeResetKeyboard || !restarting) {
            windowManager.attachWindow(KeyboardWindow)
        }
    }

    override fun onStartHandleFcitxEvent() {
        val inputPanelData = fcitx.runImmediately { inputPanelCached }
        val inputMethodEntry = fcitx.runImmediately { inputMethodEntryCached }
        val statusAreaActions = fcitx.runImmediately { statusAreaActionsCached }
        arrayOf(
            FcitxEvent.InputPanelEvent(inputPanelData),
            FcitxEvent.IMChangeEvent(inputMethodEntry),
            FcitxEvent.StatusAreaEvent(
                FcitxEvent.StatusAreaEvent.Data(statusAreaActions, inputMethodEntry)
            )
        ).forEach { handleFcitxEvent(it) }
    }

    override fun handleFcitxEvent(it: FcitxEvent<*>) {
        when (it) {
            is FcitxEvent.CandidateListEvent -> {
                broadcaster.onCandidateUpdate(it.data)
            }
            is FcitxEvent.ClientPreeditEvent -> {
                preeditEmptyState.updatePreeditEmptyState(clientPreedit = it.data)
                broadcaster.onClientPreeditUpdate(it.data)
            }
            is FcitxEvent.InputPanelEvent -> {
                preeditEmptyState.updatePreeditEmptyState(preedit = it.data.preedit)
                broadcaster.onInputPanelUpdate(it.data)
            }
            is FcitxEvent.IMChangeEvent -> {
                broadcaster.onImeUpdate(it.data)
            }
            is FcitxEvent.StatusAreaEvent -> {
                punctuation.updatePunctuationMapping(it.data.actions)
                broadcaster.onStatusAreaUpdate(it.data.actions)
            }
            is FcitxEvent.ReadyEvent -> service.postFcitxJob {
                val inputMethodEntry = currentIme()
                if (!disposed) broadcaster.onImeUpdate(inputMethodEntry)
            }
            else -> {}
        }
    }

    fun updateSelection(start: Int, end: Int) {
        broadcaster.onSelectionUpdate(start, end)
    }

    fun onImeWindowShown() {
        imeWindowVisible = true
        keyboardWindow.onImeWindowShown()
        updateDesktopCompositionPosition()
    }

    fun onImeWindowHidden() {
        cancelFloatingCursor()
        resetDragFeedback()
        imeWindowVisible = false
        keyboardWindow.onImeWindowHidden()
    }

    /**
     * Release every listener and render resource that can retain this complete keyboard tree.
     * Android 12 dual-display builds do not consistently detach the IME view before rebinding
     * the service, so cleanup must not depend only on onDetachedFromWindow().
     */
    fun dispose() {
        if (disposed) return
        disposed = true
        bottomGestureProbeActive = false
        removeCallbacks(deferredInsetsRefresh)
        handleEvents = false
        onImeWindowHidden()
        service.cancelPendingTouchHideRequest()
        kawaiiBar.dispose()
        keyboardWindow.dispose()
        keyboardPrefs.unregisterOnChangeListener(onKeyboardSizeChangeListener)
        keyboardPrefs.unregisterOnChangeListener(onFloatingKeyboardChangeListener)
        scope.clear()
        // Some Android 12 vendor builds retain the obsolete IME root View after service
        // destruction. Sever the root-to-children graph so that retention costs one empty shell
        // instead of the complete keyboard, all key ConstraintLayouts and aquarium surface.
        removeAllViews()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun handleInlineSuggestions(response: InlineSuggestionsResponse): Boolean {
        return kawaiiBar.handleInlineSuggestions(response)
    }

    override fun onDetachedFromWindow() {
        dispose()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val OVERLAY_PICKER_DP = 48
        const val OVERLAY_PICKER_MARGIN_DP = 30
        const val FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT = 70
        const val FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT = 110
        const val FLOATING_KEYBOARD_BOTTOM_OFFSET_DP = 0
        const val FLOATING_KEYBOARD_ELEVATION_DP = 8
        const val FLOATING_HANDLE_SIZE_DP = 112
        const val FLOATING_HANDLE_HEIGHT_DP = 48
        const val FLOATING_HIDE_BUTTON_SIZE_DP = 48
        const val FLOATING_HIDE_BUTTON_OFFSET_DP = 12
        const val DESKTOP_OPERATION_HEIGHT_DP = 56
        const val DESKTOP_OPERATION_BUTTON_SIZE_DP = 56
        const val DESKTOP_OPERATION_ICON_SIZE_DP = 32
        const val DESKTOP_OPERATION_BUTTON_GAP_DP = 5
        const val DESKTOP_OPERATION_BUTTON_VERTICAL_MARGIN_DP = 0
        const val DESKTOP_PREEDIT_GAP_DP = 0
        const val DESKTOP_SIDE_PADDING_DP = 0
        const val DESKTOP_VERTICAL_INSET_DP = 20
        // Preserve the established input/candidate buffer above F1 and the fixed pointer header.
        // Reclaim only the unused strip above the complete desktop keyboard; the existing
        // six-row constraint chain distributes this height evenly without moving keys sideways.
        const val DESKTOP_TOUCHPAD_HEIGHT_DP = 272
        const val DESKTOP_TOP_REVEAL_DP = 8
        const val DESKTOP_ROW_COUNT = 6f
        const val DESKTOP_LAYOUT_WIDTH_UNITS = 15f
        const val DESKTOP_MIN_HEIGHT_PERCENT = 35
        const val DESKTOP_SURFACE_COLOR = 0xFF061827.toInt()
        const val DESKTOP_KEY_COLOR = 0xFF29465C.toInt()
        const val DESKTOP_ENTER_KEY_COLOR = 0xFF176B72.toInt()
        const val DESKTOP_ENTER_PRESSED_COLOR = 0xFF0F555D.toInt()
        const val DESKTOP_KEY_HIGHLIGHT_COLOR = 0xFF4EC7E8.toInt()
        const val DESKTOP_TOOLBAR_COLOR = 0xFF0A2232.toInt()
        const val INSETS_LOG_TAG = "KBoardInsets"
        const val HOME_GESTURE_PROBE_TAG = "KBoardHomeGestureProbe"
        const val HOME_GESTURE_MIN_DISTANCE_DP = 96
        const val FLOATING_KEYBOARD_RADIUS_DP = 24
        const val FLOATING_RESIZE_CORNER_SIZE_DP = 48
        const val FLOATING_RESIZE_CORNER_PADDING_DP = 8
        const val FLOATING_RESIZE_CORNER_OFFSET_DP = 24
        const val FLOATING_KEYBOARD_DOCK_THRESHOLD_DP = 28
        const val MINIMAL_KEYBOARD_WIDTH_PERCENT = 40
        const val MINIMAL_KEYBOARD_MIN_WIDTH_DP = 320
        const val MINIMAL_KEYBOARD_MAX_WIDTH_DP = 320
        const val MINIMAL_KEYBOARD_HEIGHT_DP = 112
        const val MINIMAL_STATUS_BAR_CLEARANCE_DP = 8

    }

}
