/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2021-2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import android.hardware.display.DisplayManager
import android.text.SpannableString
import android.text.Spanned
import android.text.InputType
import android.text.style.BackgroundColorSpan
import android.util.Log
import android.util.LruCache
import android.util.Size
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodSubtype
import android.widget.FrameLayout
import android.widget.Toast
import android.widget.inline.InlinePresentationSpec
import androidx.annotation.Keep
import androidx.annotation.RequiresApi
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.common.ImageViewStyle
import androidx.autofill.inline.common.TextViewStyle
import androidx.autofill.inline.common.ViewStyle
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.launch
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.core.CapabilityFlag
import org.fcitx.fcitx5.android.core.CapabilityFlags
import org.fcitx.fcitx5.android.core.FcitxAPI
import org.fcitx.fcitx5.android.core.FcitxEvent
import org.fcitx.fcitx5.android.core.FcitxKeyMapping
import org.fcitx.fcitx5.android.core.FormattedText
import org.fcitx.fcitx5.android.core.KeyState
import org.fcitx.fcitx5.android.core.KeyStates
import org.fcitx.fcitx5.android.core.KeySym
import org.fcitx.fcitx5.android.core.ScancodeMapping
import org.fcitx.fcitx5.android.core.SubtypeManager
import org.fcitx.fcitx5.android.daemon.FcitxConnection
import org.fcitx.fcitx5.android.daemon.FcitxDaemon
import org.fcitx.fcitx5.android.data.InputFeedbacks
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.data.prefs.ManagedPreference
import org.fcitx.fcitx5.android.data.prefs.ManagedPreferenceProvider
import org.fcitx.fcitx5.android.data.theme.Theme
import org.fcitx.fcitx5.android.data.theme.ThemeManager
import org.fcitx.fcitx5.android.input.cursor.CursorRange
import org.fcitx.fcitx5.android.input.cursor.CursorTracker
import org.fcitx.fcitx5.android.input.keyboard.DesktopKeyPolicy
import org.fcitx.fcitx5.android.input.keyboard.RemoteMouseInputProtocol
import org.fcitx.fcitx5.android.input.overlay.KBoardOverlaySession
import org.fcitx.fcitx5.android.input.overlay.KBoardOverlayService
import org.fcitx.fcitx5.android.input.voice.HardwareVoiceController
import org.fcitx.fcitx5.android.input.voice.VoiceShortcut
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutHint
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutMatcher
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutSettings
import org.fcitx.fcitx5.android.utils.InputMethodUtil
import org.fcitx.fcitx5.android.utils.alpha
import org.fcitx.fcitx5.android.utils.forceShowSelf
import org.fcitx.fcitx5.android.utils.inputMethodManager
import org.fcitx.fcitx5.android.utils.isTypeNull
import org.fcitx.fcitx5.android.utils.monitorCursorAnchor
import org.fcitx.fcitx5.android.utils.styledFloat
import org.fcitx.fcitx5.android.utils.withBatchEdit
import splitties.bitflags.hasFlag
import splitties.dimensions.dp
import splitties.resources.styledColor
import timber.log.Timber
import java.lang.ref.WeakReference
import kotlin.math.max

/** System BACK belongs to the focused application, never to the IME window. */
internal fun shouldConsumeImeNavigationBack(flags: Int, source: Int): Boolean = false

class FcitxInputMethodService : LifecycleInputMethodService() {

    override fun onSystemImeAttached() {
        KBoardOverlayService.onSystemImeBound()
        voiceShortcutHint?.refresh()
    }

    private lateinit var fcitx: FcitxConnection
    private val fcitxClientName =
        "${javaClass.name}@${System.identityHashCode(this)}"

    private var jobs = Channel<Job>(capacity = Channel.UNLIMITED)

    private val cachedKeyEvents = LruCache<Int, KeyEvent>(78)
    private var cachedKeyEventIndex = 0

    /** 实体键盘单独轻按 Shift 的候选状态；0 表示当前没有候选。 */
    private var shiftTapKeyCode = 0
    private var shiftTapDownTime = 0L

    /**
     * Saves MetaState produced by hardware keyboard with "sticky" modifier keys, to clear them in order.
     * See also [InputConnection#clearMetaKeyStates(int)](https://developer.android.com/reference/android/view/inputmethod/InputConnection#clearMetaKeyStates(int))
     */
    private var lastMetaState: Int = 0

    /** Modifier DOWN events already forwarded to the current remote InputConnection. */
    private val pressedDesktopModifiers = linkedMapOf<KeyState, Long>()

    /** Mouse button DOWN events accepted by the current remote InputConnection. */
    private val pressedDesktopMouseButtons = linkedSetOf<String>()
    /** HOME/BACK DOWN events sent to the remote editor, paired with their original connection. */
    private val pressedDesktopLocalNavigationKeys = linkedMapOf<Int, Int>()
    private val pressedDesktopRemoteNavigationKeys =
        linkedMapOf<Int, Pair<InputConnection, Long>>()

    /**
     * Bounded mouse-move handoff. Only one Binder call may be in flight; while it is blocked,
     * fresh deltas are accumulated into one capped slot instead of growing a main-thread queue.
     */
    private val desktopMouseMoveSignal = Channel<Unit>(capacity = Channel.CONFLATED)
    private val desktopMouseMoveLock = Any()
    private var pendingDesktopMouseDx = 0
    private var pendingDesktopMouseDy = 0
    private var pendingDesktopMouseConnection: InputConnection? = null
    private val systemMouseInjector by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SystemMouseInjector(applicationContext)
    }

    private var pendingTouchHideRequest: Runnable? = null
    private var pendingTouchHideHost: View? = null
    private var pendingTouchHideSource: View? = null
    private var floatingOutsideObserver: FloatingImeOutsideTouchObserver? = null
    private var floatingOutsideWindow: Window? = null
    private var floatingOutsideAddedFlags = 0

    private lateinit var pkgNameCache: PackageNameCache

    private var decorViewRef: View? = null
    private val decorView: View
        get() = checkNotNull(decorViewRef)
    private var contentViewRef: FrameLayout? = null
    private val contentView: FrameLayout
        get() = checkNotNull(contentViewRef)
    private var inputViewHost: FrameLayout? = null
    private var inputView: InputView? = null
    private var candidatesView: CandidatesView? = null
    private var inputViewGeneration = 0
    private var ownedResourcesReleased = false
    private var laptopMonitor: LaptopKeyboardMonitor? = null
    private var voiceShortcutHint: VoiceShortcutHint? = null
    private var candidateEditorVisible = false
    private var nativeInputBound = false
    private var voiceEditorActive = false
    internal val hardwareVoiceCursor = RectF(Float.NaN, Float.NaN, Float.NaN, Float.NaN)
    private val hardwareVoice by lazy { HardwareVoiceController(this) }
    private val voiceShortcutMatcher = VoiceShortcutMatcher()
    // Keep ownership of repeats and key-up even if the editor changes during a Space hold.
    private val heldVoiceSpaces = mutableMapOf<Int, KeyEvent>()
    private val voiceShortcutHandler = android.os.Handler(Looper.getMainLooper())
    private val voiceHoldTimeout = Runnable {
        if (VoiceShortcutSettings.enabled(this) &&
            VoiceShortcutSettings.read(this) == lastVoiceShortcut && canStartHardwareVoice() &&
            voiceShortcutMatcher.onHoldTimeout(SystemClock.uptimeMillis())) {
            shiftTapKeyCode = 0
            voiceShortcutHint?.onShortcutTriggered()
            hardwareVoice.start()
        } else resetVoiceShortcut()
    }

    private fun resetVoiceShortcut() {
        voiceShortcutHandler.removeCallbacks(voiceHoldTimeout)
        voiceShortcutMatcher.reset()
    }
    private var lastVoiceShortcut: VoiceShortcut? = VoiceShortcut.DEFAULT
    private var voiceEscapeDevice: Int? = null
    private var voiceOwner: Any? = null
        set(value) {
            val wasActive = field != null
            field = value
            if (wasActive != isVoiceInputActive) candidatesView?.onVoiceInputChanged()
        }
    private var voiceOwnerConnection: InputConnection? = null
    private var cancelVoiceOwner: (() -> Unit)? = null

    internal val isVoiceInputActive: Boolean get() = voiceOwner != null

    internal fun claimVoiceInput(owner: Any, cancel: () -> Unit) {
        if (voiceOwner !== owner) cancelCurrentVoiceInput()
        voiceOwner = owner
        voiceOwnerConnection = currentInputConnection
        cancelVoiceOwner = cancel
    }

    internal fun releaseVoiceInput(owner: Any) {
        if (voiceOwner !== owner) return
        voiceOwner = null
        voiceOwnerConnection = null
        cancelVoiceOwner = null
    }

    private fun cancelCurrentVoiceInput() {
        val cancel = cancelVoiceOwner
        // onStartInput may already expose the NEW connection; never erase its composing text.
        if (voiceOwnerConnection !== currentInputConnection) voiceComposingStart = -1
        voiceOwner = null
        voiceOwnerConnection = null
        cancelVoiceOwner = null
        cancel?.invoke()
    }

    internal fun canStartHardwareVoice(): Boolean = !ownedResourcesReleased && voiceEditorActive &&
        currentInputConnection != null && !capabilityFlags.has(CapabilityFlag.Password) &&
        !capabilityFlags.has(CapabilityFlag.Disable) && !KBoardOverlaySession.isPhysicalOverlayActive &&
        getSystemService(android.os.PowerManager::class.java)?.isInteractive == true &&
        getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked != true

    private fun handleVoiceShortcut(event: KeyEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_KEYBOARD) ||
            event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0) return false
        val down = event.action == KeyEvent.ACTION_DOWN
        val spaceDown = if (event.keyCode == KeyEvent.KEYCODE_SPACE) heldVoiceSpaces[event.deviceId] else null
        val ownsSpace = spaceDown != null && spaceDown.downTime == event.downTime
        if (ownsSpace && down) return true
        if (spaceDown != null && (ownsSpace || (down && event.repeatCount == 0))) {
            heldVoiceSpaces.remove(event.deviceId)
        }
        if (event.keyCode == KeyEvent.KEYCODE_ESCAPE) {
            if (down && voiceEscapeDevice == event.deviceId) return true
            if (!down && voiceEscapeDevice == event.deviceId) {
                voiceEscapeDevice = null
                return true
            }
            if (down && (hardwareVoice.active || voiceShortcutMatcher.pendingHold)) {
                voiceEscapeDevice = event.deviceId
                resetVoiceShortcut()
                hardwareVoice.cancel()
                return true
            }
        }
        if (!canStartHardwareVoice() && !hardwareVoice.active) {
            resetVoiceShortcut()
            return ownsSpace
        }
        val configured = if (VoiceShortcutSettings.enabled(this)) VoiceShortcutSettings.read(this) else null
        if (configured != lastVoiceShortcut) {
            resetVoiceShortcut()
            lastVoiceShortcut = configured
            hardwareVoice.cancel()
        }
        val result = voiceShortcutMatcher.onKey(configured, event.keyCode,
            VoiceShortcutSettings.modifiers(event), event.deviceId, down, event.repeatCount,
            event.eventTime, event.isCanceled)
        result.replaySpaceFrom?.let { device ->
            val original = if (ownsSpace && device == event.deviceId) spaceDown else heldVoiceSpaces.remove(device)
            if (original != null && !dispatchPhysicalKeyDown(original.keyCode, original)) {
                currentInputConnection?.sendKeyEvent(original)
            }
        }
        if (result.arm) {
            if (event.keyCode == KeyEvent.KEYCODE_SPACE) heldVoiceSpaces[event.deviceId] = KeyEvent(event)
            voiceShortcutHandler.removeCallbacks(voiceHoldTimeout)
            voiceShortcutHandler.postAtTime(voiceHoldTimeout, event.eventTime + VoiceShortcutMatcher.HOLD_MS)
        } else if (result.cancel) {
            voiceShortcutHandler.removeCallbacks(voiceHoldTimeout)
            hardwareVoice.cancel()
        } else if (result.release) {
            voiceShortcutHandler.removeCallbacks(voiceHoldTimeout)
            hardwareVoice.release()
        } else if (down && !result.consumed && !KeyEvent.isModifierKey(event.keyCode) && hardwareVoice.active) {
            // Typing/navigation supersedes dictation; never insert a late result after new input.
            hardwareVoice.cancel()
        }
        return result.consumed || (ownsSpace && result.replaySpaceFrom == null)
    }

    private fun onLaptopModeChanged(active: Boolean) {
        if (ownedResourcesReleased) return
        candidatesView?.setLaptopMode(active, candidateEditorVisible)
        inputDeviceMgr.setLaptopMode(active)
        Log.i("KBoardLaptop", "active=$active editorVisible=$candidateEditorVisible")
        if (candidateEditorVisible) {
            if (inputDeviceMgr.isVirtualKeyboard) {
                currentInputEditorInfo?.let { inputView?.startInput(it, capabilityFlags, true) }
            } else {
                updateDecorLocation()
                candidatesView?.updateCursorAnchor(contentSize)
                currentInputConnection?.monitorCursorAnchor()
            }
            decorView.requestLayout()
        }
    }

    private val navbarMgr = NavigationBarManager()
    private val inputDeviceMgr = InputDeviceManager { isVirtualKeyboard ->
        if (!isVirtualKeyboard) inputView?.cancelFloatingCursor()
        if (!LaptopKeyboardPolicy.canUpdateEngine(nativeInputBound, candidateEditorVisible,
                KBoardOverlaySession.isPhysicalOverlayActive)) return@InputDeviceManager
        postFcitxJob {
            setCandidatePagingMode(if (isVirtualKeyboard) 0 else 1)
        }
        currentInputConnection?.monitorCursorAnchor(!isVirtualKeyboard)
        if (isVirtualKeyboard) {
            hideStatusIcon()
        } else {
            showStatusIcon(StatusIconMapping.fromEntry(fcitx.runImmediately { inputMethodEntryCached }))
        }
        window.window?.let {
            navbarMgr.evaluate(it, isVirtualKeyboard)
        }
    }

    private var capabilityFlags = CapabilityFlags.DefaultFlags
    private var outputRouteRequestId: Long? = null

    internal fun selectOutputRoute(requestId: Long?) {
        outputRouteRequestId = requestId.takeIf(KBoardOverlaySession::ownsPhysical)
    }

    private val selection = CursorTracker()

    val currentInputSelection: CursorRange
        get() = selection.latest

    private val composing = CursorRange()
    private var composingText = FormattedText.Empty
    private var voiceComposingStart = -1

    private fun resetComposingState() {
        composing.clear()
        composingText = FormattedText.Empty
    }

    private var cursorUpdateIndex: Int = 0

    private var highlightColor: Int = 0x66008577 // material_deep_teal_500 with alpha 0.4

    private val prefs = AppPrefs.getInstance()
    private val inlineSuggestions by prefs.keyboard.inlineSuggestions
    private val ignoreSystemCursor by prefs.advanced.ignoreSystemCursor

    private val recreateInputViewPrefs: Array<ManagedPreference<*>> = arrayOf(
        prefs.keyboard.expandKeypressArea,
        prefs.advanced.disableAnimation,
        prefs.advanced.ignoreSystemWindowInsets,
    )

    private fun createInputView(theme: Theme): InputView {
        inputView?.dispose()
        inputViewHost?.removeAllViews()
        val newInputView = InputView(this, fcitx, theme)
        val newHost = FrameLayout(this).apply {
            addView(
                newInputView,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        inputDeviceMgr.setInputView(newInputView)
        inputViewHost = newHost
        inputView = newInputView
        inputViewGeneration += 1
        Log.i(IME_LIFECYCLE_TAG, "created input view generation=$inputViewGeneration")
        return newInputView
    }

    private fun replaceInputView(theme: Theme): InputView {
        val newInputView = createInputView(theme)
        setInputView(checkNotNull(inputViewHost))
        return newInputView
    }

    private fun replaceCandidateView(theme: Theme): CandidatesView {
        val newCandidatesView = CandidatesView(this, fcitx, theme)
        newCandidatesView.beginEditor(!capabilityFlags.has(CapabilityFlag.Password) &&
            !capabilityFlags.has(CapabilityFlag.Disable))
        // replace CandidatesView manually
        contentView.removeView(candidatesView)
        // put CandidatesView directly under content view
        contentView.addView(newCandidatesView)
        inputDeviceMgr.setCandidatesView(newCandidatesView)
        candidatesView = newCandidatesView
        newCandidatesView.setLaptopMode(inputDeviceMgr.laptopMode, candidateEditorVisible)
        return newCandidatesView
    }

    private fun replaceInputViews(theme: Theme) {
        navbarMgr.evaluate(window.window!!, inputDeviceMgr.isVirtualKeyboard)
        replaceInputView(theme)
        replaceCandidateView(theme)
    }

    @Keep
    private val recreateInputViewListener = ManagedPreference.OnChangeListener<Any> { _, _ ->
        replaceInputView(ThemeManager.activeTheme)
    }

    @Keep
    private val recreateCandidatesViewListener = ManagedPreferenceProvider.OnChangeListener {
        replaceCandidateView(ThemeManager.activeTheme)
    }

    @Keep
    private val onThemeChangeListener = ThemeManager.OnThemeChangeListener {
        replaceInputViews(it)
    }

    /**
     * Post a fcitx operation to [jobs] to be executed
     *
     * Unlike `fcitx.runOnReady` or `fcitx.launchOnReady` where
     * subsequent operations can start if the prior operation is not finished (suspended),
     * [postFcitxJob] ensures that operations are executed sequentially.
     */
    fun postFcitxJob(block: suspend FcitxAPI.() -> Unit): Job {
        val job = lifecycleScope.launch(start = CoroutineStart.LAZY) {
            try {
                fcitx.runOnReady(block)
            } catch (_: FcitxDaemon.DisconnectedException) {
                // A queued operation can lose ownership when Android 12 replaces this service
                // before the queue reaches it. It belongs to the retired generation and must not
                // be forwarded to the replacement connection or treated as an application crash.
                Timber.d("Drop queued fcitx operation from retired IME generation")
            }
        }
        if (ownedResourcesReleased || jobs.trySend(job).isFailure) {
            job.cancel()
        }
        return job
    }

    override fun onCreate() {
        // Initialize InputMethodService and its window before connecting the native daemon.
        // This minimizes the interval in which a vendor IME callback can observe partial state.
        super.onCreate()
        claimProcessImeInstance()
        fcitx = FcitxDaemon.connect(fcitxClientName)
        lifecycleScope.launch {
            jobs.consumeEach {
                // Be explicit: join() currently starts a LAZY coroutine, but relying on that
                // subtle contract makes the ownership/serialization guarantee easy to break.
                it.start()
                it.join()
            }
        }
        lifecycleScope.launch(Dispatchers.IO) {
            desktopMouseMoveSignal.consumeEach {
                dispatchPendingDesktopMouseMove()
            }
        }
        lifecycleScope.launch {
            fcitx.runImmediately { eventFlow }.collect {
                handleFcitxEvent(it)
            }
        }
        pkgNameCache = PackageNameCache(this)
        recreateInputViewPrefs.forEach {
            it.registerOnChangeListener(recreateInputViewListener)
        }
        prefs.candidates.registerOnChangeListener(recreateCandidatesViewListener)
        ThemeManager.addOnChangedListener(onThemeChangeListener)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            postFcitxJob {
                SubtypeManager.syncWith(enabledIme())
            }
        }
        decorViewRef = window.window!!.decorView
        contentViewRef = decorView.findViewById(android.R.id.content)
        lastKnownConfig = resources.configuration
        val hint = VoiceShortcutHint(this)
        voiceShortcutHint = hint
        laptopMonitor = LaptopKeyboardMonitor(this, ::onLaptopModeChanged, hint::keyboardsChanged)
        Log.i(IME_LIFECYCLE_TAG, "created service instance=${System.identityHashCode(this)}")
        KBoardOverlayService.onImeGenerationAvailable(this)
    }

    /**
     * Android 12 dual-display firmware can construct the next InputMethodService instance before
     * delivering onDestroy() to the previous one. Retire that stale in-process owner explicitly,
     * otherwise every remote keyboard show leaves a full keyboard tree and lifecycle collectors.
     */
    private fun claimProcessImeInstance() {
        val previous = synchronized(PROCESS_IME_INSTANCE_LOCK) {
            val old = processImeInstance?.get()
            processImeInstance = WeakReference(this)
            old
        }
        if (previous != null && previous !== this) {
            previous.releaseOwnedResources("superseded")
        }
    }

    private fun releaseOwnedResources(reason: String) {
        if (ownedResourcesReleased) return
        voiceEditorActive = false
        cancelCurrentVoiceInput()
        resetVoiceShortcut()
        laptopMonitor?.close()
        laptopMonitor = null
        voiceShortcutHint?.close()
        voiceShortcutHint = null
        removeFloatingOutsideObserver()
        retireImeWindow()
        ownedResourcesReleased = true
        Log.i(
            IME_LIFECYCLE_TAG,
            "release service instance=${System.identityHashCode(this)} reason=$reason"
        )
        cancelPendingTouchHideRequest()
        releaseDesktopInputStates()
        clearPendingDesktopMouseMove()
        desktopMouseMoveSignal.close()
        cachedKeyEvents.evictAll()
        showingDialog?.dismiss()
        showingDialog = null
        inputView?.dispose()
        inputViewHost?.removeAllViews()
        candidatesView?.handleEvents = false
        contentViewRef?.let { oldContentView ->
            try {
                // Replace the private framework mInputView as well as our own reference so an
                // obsolete IME window cannot retain the heavyweight hierarchy.
                super.setInputView(View(applicationContext))
            } catch (error: RuntimeException) {
                Log.w(IME_LIFECYCLE_TAG, "failed to detach superseded input view", error)
            }
            oldContentView.removeView(candidatesView)
        }
        inputView = null
        inputViewHost = null
        candidatesView = null
        inputDeviceMgr.clearViews()
        jobs.close()
        lifecycleScope.coroutineContext.cancelChildren()
        recreateInputViewPrefs.forEach {
            it.unregisterOnChangeListener(recreateInputViewListener)
        }
        prefs.candidates.unregisterOnChangeListener(recreateCandidatesViewListener)
        ThemeManager.removeOnChangedListener(onThemeChangeListener)
        FcitxDaemon.disconnect(fcitxClientName)
    }

    private fun handleFcitxEvent(event: FcitxEvent<*>) {
        when (event) {
            is FcitxEvent.CommitStringEvent -> {
                commitText(event.data.text, event.data.cursor)
            }
            is FcitxEvent.KeyEvent -> event.data.let event@{
                if (it.states.virtual) {
                    // KeyEvent from virtual keyboard
                    val overlayKeyCode = it.sym.keyCode
                    val overlayFunctionalKey = it.sym.sym in setOf(
                        FcitxKeyMapping.FcitxKey_BackSpace,
                        FcitxKeyMapping.FcitxKey_Return,
                        FcitxKeyMapping.FcitxKey_Left,
                        FcitxKeyMapping.FcitxKey_Right
                    )
                    val overlayChord = it.states.ctrl || it.states.alt || it.states.meta
                    if (KBoardOverlaySession.ownsPhysical(outputRouteRequestId) &&
                        overlayKeyCode != KeyEvent.KEYCODE_UNKNOWN &&
                        (overlayFunctionalKey || overlayChord)
                    ) {
                        sendOverlayKey(overlayKeyCode, KeyEvent.ACTION_DOWN, it.states.metaState)
                        sendOverlayKey(overlayKeyCode, KeyEvent.ACTION_UP, it.states.metaState)
                        return@event
                    }
                    when (it.sym.sym) {
                        FcitxKeyMapping.FcitxKey_BackSpace -> handleBackspaceKey()
                        FcitxKeyMapping.FcitxKey_Return -> handleReturnKey()
                        FcitxKeyMapping.FcitxKey_Left -> handleArrowKey(KeyEvent.KEYCODE_DPAD_LEFT)
                        FcitxKeyMapping.FcitxKey_Right -> handleArrowKey(KeyEvent.KEYCODE_DPAD_RIGHT)
                        else -> if (it.unicode > 0) {
                            commitText(Character.toString(it.unicode))
                        } else {
                            Timber.w("Unhandled Virtual KeyEvent: $it")
                        }
                    }
                } else {
                    // KeyEvent from physical keyboard (or input method engine forwardKey)
                    // use cached event if available
                    cachedKeyEvents.remove(it.timestamp)?.let { keyEvent ->
                        /**
                         * intercept the KeyEvent which would cause the default [android.text.method.QwertyKeyListener]
                         * to show a Gingerbread-style CharacterPickerDialog
                         */
                        if (keyEvent.unicodeChar == KeyCharacterMap.PICKER_DIALOG_INPUT.code) {
                            currentInputConnection?.sendKeyEvent(
                                KeyEvent(
                                    keyEvent.downTime, keyEvent.eventTime,
                                    keyEvent.action, keyEvent.keyCode,
                                    keyEvent.repeatCount, keyEvent.metaState, -1,
                                    keyEvent.scanCode, keyEvent.flags, keyEvent.source
                                )
                            )
                            return@event
                        }
                        currentInputConnection?.sendKeyEvent(keyEvent)
                        if (KeyEvent.isModifierKey(keyEvent.keyCode)) {
                            when (keyEvent.action) {
                                KeyEvent.ACTION_DOWN -> {
                                    // save current metaState when modifier key down
                                    lastMetaState = keyEvent.metaState
                                }
                                KeyEvent.ACTION_UP -> {
                                    // only clear metaState that would be missing when this modifier key up
                                    currentInputConnection?.clearMetaKeyStates(lastMetaState xor keyEvent.metaState)
                                    lastMetaState = keyEvent.metaState
                                }
                            }
                        }
                        return@event
                    }
                    // simulate key event
                    val keyCode = it.sym.keyCode
                    if (keyCode != KeyEvent.KEYCODE_UNKNOWN) {
                        // recognized keyCode
                        val eventTime = SystemClock.uptimeMillis()
                        if (KBoardOverlaySession.ownsPhysical(outputRouteRequestId)) {
                            sendOverlayKey(
                                keyCode,
                                if (it.up) KeyEvent.ACTION_UP else KeyEvent.ACTION_DOWN,
                                it.states.metaState
                            )
                            return@event
                        }
                        if (it.up) {
                            sendUpKeyEvent(eventTime, keyCode, it.states.metaState)
                        } else {
                            sendDownKeyEvent(eventTime, keyCode, it.states.metaState)
                        }
                    } else {
                        // no matching keyCode, commit character once on key down
                        if (!it.up && it.unicode > 0) {
                            commitText(Character.toString(it.unicode))
                        } else {
                            Timber.w("Unhandled Fcitx KeyEvent: $it")
                        }
                    }
                }
            }
            is FcitxEvent.ClientPreeditEvent -> {
                updateComposingText(event.data)
            }
            is FcitxEvent.DeleteSurroundingEvent -> {
                val (before, after) = event.data
                handleDeleteSurrounding(before, after)
            }
            is FcitxEvent.IMChangeEvent -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    val im = event.data.uniqueName
                    val subtype = SubtypeManager.subtypeOf(im) ?: return
                    skipNextSubtypeChange = im
                    // [^1]: notify system that input method subtype has changed
                    switchInputMethod(InputMethodUtil.componentName, subtype)
                }
                if (inputDeviceMgr.evaluateOnInputMethodActivate()) {
                    showStatusIcon(StatusIconMapping.fromEntry(event.data))
                }
            }
            is FcitxEvent.SwitchInputMethodEvent -> {
                val (reason) = event.data
                if (reason != FcitxEvent.SwitchInputMethodEvent.Reason.CapabilityChanged &&
                    reason != FcitxEvent.SwitchInputMethodEvent.Reason.Other
                ) {
                    if (inputDeviceMgr.evaluateOnInputMethodSwitch()) {
                        // show inputView for [CandidatesView] when input method switched by user
                        forceShowSelf()
                    }
                }
                if (InputLanguagePolicy.shouldPersist(reason)) {
                    rememberUserInputLanguage()
                }
            }
            else -> {}
        }
    }

    private fun handleDeleteSurrounding(before: Int, after: Int) {
        val ic = currentInputConnection ?: return
        if (before > 0) {
            selection.predictOffset(-before)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ic.deleteSurroundingTextInCodePoints(before, after)
        } else {
            ic.deleteSurroundingText(before, after)
        }
    }

    private fun handleBackspaceKey() {
        val lastSelection = selection.latest
        if (lastSelection.isNotEmpty()) {
            selection.predict(lastSelection.start)
        } else if (lastSelection.start > 0) {
            selection.predictOffset(-1)
        }
        // In practice nobody (apart from ourselves) would set `privateImeOptions` to our
        // `DeleteSurroundingFlag`, leading to a behavior of simulating backspace key pressing
        // in almost every EditText.
        if (currentInputEditorInfo.privateImeOptions != DeleteSurroundingFlag ||
            currentInputEditorInfo.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_NULL
        ) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        if (lastSelection.isEmpty()) {
            if (lastSelection.start <= 0) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                currentInputConnection.deleteSurroundingTextInCodePoints(1, 0)
            } else {
                currentInputConnection.deleteSurroundingText(1, 0)
            }
        } else {
            currentInputConnection.commitText("", 0)
        }
    }

    private fun handleReturnKey() {
        currentInputEditorInfo.run {
            // RustDesk's Android text proxy forwards Enter through its key-event path. Its
            // editor-action path can report success even when a Windows peer receives nothing.
            // Use an explicit down/up pair for this package so the peer gets VK_ENTER exactly
            // once; keep standard editor actions for ordinary Android applications.
            if (packageName == KEMI_REMOTE_PACKAGE) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                return
            }
            if (inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_NULL ||
                imeOptions.hasFlag(EditorInfo.IME_FLAG_NO_ENTER_ACTION)
            ) {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                return
            }
            if (actionLabel?.isNotEmpty() == true && actionId != EditorInfo.IME_ACTION_UNSPECIFIED) {
                performEditorActionOrEnter(actionId)
                return
            }
            when (val action = imeOptions and EditorInfo.IME_MASK_ACTION) {
                EditorInfo.IME_ACTION_UNSPECIFIED,
                EditorInfo.IME_ACTION_NONE -> sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                else -> performEditorActionOrEnter(action)
            }
        }
    }

    /**
     * Some editors advertise an IME action but reject it at runtime. In that case the return
     * key must still behave like a physical Enter instead of becoming a silent no-op.
     */
    private fun performEditorActionOrEnter(action: Int) {
        if (!currentInputConnection.performEditorAction(action)) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun handleArrowKey(keyCode: Int) {
        val type = currentInputEditorInfo.inputType and InputType.TYPE_MASK_CLASS
        val variation = currentInputEditorInfo.inputType and InputType.TYPE_MASK_VARIATION
        if (type == InputType.TYPE_NULL ||
            // confirm URL suggestion in browser location bar, see also https://bugzilla.mozilla.org/show_bug.cgi?id=1999915
            type == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI
        ) {
            sendDownUpKeyEvents(keyCode)
            return
        }
        val (start, end) = currentInputSelection
        val offset = if (start == end) 1 else 0
        val target = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> start - offset
            KeyEvent.KEYCODE_DPAD_RIGHT -> end + offset
            else -> return
        }
        currentInputConnection.setSelection(target, target)
    }

    fun commitText(text: String, cursor: Int = -1) {
        if (KBoardOverlaySession.ownsPhysical(outputRouteRequestId)) {
            KBoardOverlaySession.input("commit", text, cursor)
            return
        }
        val ic = currentInputConnection ?: return
        // when composing text equals commit content, finish composing text as-is
        if (composing.isNotEmpty() && composingText.toString() == text) {
            val c = if (cursor == -1) text.length else cursor
            val target = composing.start + c
            resetComposingState()
            ic.withBatchEdit {
                if (selection.current.start != target) {
                    selection.predict(target)
                    ic.setSelection(target, target)
                }
                ic.finishComposingText()
            }
            return
        }
        // committed text should replace composing (if any), replace selected range (if any),
        // or simply prepend before cursor
        val start = if (composing.isEmpty()) selection.latest.start else composing.start
        resetComposingState()
        if (cursor == -1) {
            selection.predict(start + text.length)
            ic.commitText(text, 1)
        } else {
            val target = start + cursor
            selection.predict(target)
            ic.withBatchEdit {
                commitText(text, 1)
                setSelection(target, target)
            }
        }
    }

    fun commitTextFrom(requestId: Long?, text: String, cursor: Int = -1) {
        selectOutputRoute(requestId)
        commitText(text, cursor)
    }

    fun beginVoiceComposing() {
        cancelVoiceComposing()
        finishComposing()
        voiceComposingStart = selection.latest.start
        postFcitxJob { reset() }
    }

    fun updateVoiceComposing(text: String) {
        if (voiceComposingStart < 0) return
        val ic = currentInputConnection ?: return
        if (text.isEmpty()) {
            selection.predict(voiceComposingStart)
            ic.setComposingText("", 1)
            return
        }
        val styledText = SpannableString(text).apply {
            setSpan(
                BackgroundColorSpan(highlightColor),
                0,
                length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        selection.predict(voiceComposingStart + text.length)
        ic.setComposingText(styledText, 1)
    }

    fun commitVoiceComposing(text: String) {
        if (voiceComposingStart < 0) {
            commitText(text)
            return
        }
        val ic = currentInputConnection ?: return
        val start = voiceComposingStart
        voiceComposingStart = -1
        selection.predict(start + text.length)
        ic.commitText(text, 1)
    }

    fun cancelVoiceComposing() {
        if (voiceComposingStart < 0) return
        val ic = currentInputConnection
        val start = voiceComposingStart
        voiceComposingStart = -1
        selection.predict(start)
        ic?.withBatchEdit {
            setComposingText("", 1)
            finishComposingText()
        }
    }

    private fun sendDownKeyEvent(
        eventTime: Long,
        keyEventCode: Int,
        metaState: Int = 0,
        connection: InputConnection? = currentInputConnection
    ): Boolean = connection?.sendKeyEvent(
        KeyEvent(
            eventTime,
            eventTime,
            KeyEvent.ACTION_DOWN,
            keyEventCode,
            0,
            metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            ScancodeMapping.keyCodeToScancode(keyEventCode),
            KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        )
    ) == true

    private fun sendOverlayKey(keyCode: Int, action: Int, metaState: Int = 0) {
        KBoardOverlaySession.input(
            "key", arg1 = keyCode, arg2 = action,
            extras = Bundle().apply { putInt("metaState", metaState) }
        )
    }

    private fun sendUpKeyEvent(
        eventTime: Long,
        keyEventCode: Int,
        metaState: Int = 0,
        connection: InputConnection? = currentInputConnection
    ): Boolean = connection?.sendKeyEvent(
        KeyEvent(
            eventTime,
            SystemClock.uptimeMillis(),
            KeyEvent.ACTION_UP,
            keyEventCode,
            0,
            metaState,
            KeyCharacterMap.VIRTUAL_KEYBOARD,
            ScancodeMapping.keyCodeToScancode(keyEventCode),
            KeyEvent.FLAG_SOFT_KEYBOARD or KeyEvent.FLAG_KEEP_TOUCH_MODE
        )
    ) == true

    /**
     * Forward a desktop modifier edge without entering Fcitx or collapsing it into a chord.
     * The remote mouse channel can operate between this DOWN and the matching UP.
     */
    fun sendDesktopModifierKeyState(
        state: KeyState,
        down: Boolean,
        overlayRequestId: Long? = null
    ) {
        val keyCode = when (state) {
            KeyState.Ctrl -> KeyEvent.KEYCODE_CTRL_LEFT
            KeyState.Alt -> KeyEvent.KEYCODE_ALT_LEFT
            KeyState.Shift -> KeyEvent.KEYCODE_SHIFT_LEFT
            KeyState.Meta -> KeyEvent.KEYCODE_META_LEFT
            else -> return
        }
        if (KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            KBoardOverlaySession.input(
                "key", arg1 = keyCode,
                arg2 = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
            )
            return
        }
        if (down) {
            if (state in pressedDesktopModifiers || currentInputConnection == null) return
            val downTime = SystemClock.uptimeMillis()
            pressedDesktopModifiers[state] = downTime
            val metaState = KeyStates(*pressedDesktopModifiers.keys.toTypedArray()).metaState
            sendDownKeyEvent(downTime, keyCode, metaState)
        } else {
            val downTime = pressedDesktopModifiers[state] ?: return
            // Build meta state before removal so the UP still identifies the released modifier.
            val metaState = KeyStates(*pressedDesktopModifiers.keys.toTypedArray()).metaState
            sendUpKeyEvent(downTime, keyCode, metaState)
            pressedDesktopModifiers.remove(state)
        }
    }

    private fun releaseDesktopModifierKeys() {
        pressedDesktopModifiers.keys.toList().asReversed().forEach { state ->
            sendDesktopModifierKeyState(state, down = false)
        }
    }

    fun sendDesktopKeyPress(
        keyCode: Int,
        requestedMetaState: Int = 0,
        overlayRequestId: Long? = null
    ) {
        if (keyCode == KeyEvent.KEYCODE_UNKNOWN || ownedResourcesReleased) return
        if (KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            sendOverlayKey(keyCode, KeyEvent.ACTION_DOWN, requestedMetaState)
            sendOverlayKey(keyCode, KeyEvent.ACTION_UP, requestedMetaState)
            return
        }
        val connection = currentInputConnection ?: return
        val downTime = SystemClock.uptimeMillis()
        val metaState = KeyStates(*pressedDesktopModifiers.keys.toTypedArray()).metaState or
            requestedMetaState
        sendDownKeyEvent(downTime, keyCode, metaState, connection)
        sendUpKeyEvent(downTime, keyCode, metaState, connection)
    }

    fun sendDesktopMouseMove(dx: Int, dy: Int, overlayRequestId: Long? = null) {
        if (dx == 0 && dy == 0 || ownedResourcesReleased) return
        if (KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            KBoardOverlaySession.input("privateCommand", extras = Bundle().apply {
                putString("action", RemoteMouseInputProtocol.ACTION)
                putString(RemoteMouseInputProtocol.EXTRA_TYPE, RemoteMouseInputProtocol.TYPE_MOVE)
                putInt(RemoteMouseInputProtocol.EXTRA_DX, dx)
                putInt(RemoteMouseInputProtocol.EXTRA_DY, dy)
            })
            return
        }
        val connection = currentInputConnection ?: return
        synchronized(desktopMouseMoveLock) {
            if (pendingDesktopMouseConnection !== connection) {
                pendingDesktopMouseDx = 0
                pendingDesktopMouseDy = 0
                pendingDesktopMouseConnection = connection
            }
            pendingDesktopMouseDx = (pendingDesktopMouseDx + dx)
                .coerceIn(-MAX_PENDING_MOUSE_DELTA, MAX_PENDING_MOUSE_DELTA)
            pendingDesktopMouseDy = (pendingDesktopMouseDy + dy)
                .coerceIn(-MAX_PENDING_MOUSE_DELTA, MAX_PENDING_MOUSE_DELTA)
        }
        desktopMouseMoveSignal.trySend(Unit)
    }

    private fun dispatchPendingDesktopMouseMove() {
        val command = synchronized(desktopMouseMoveLock) {
            val connection = pendingDesktopMouseConnection ?: return
            val dx = pendingDesktopMouseDx
            val dy = pendingDesktopMouseDy
            pendingDesktopMouseDx = 0
            pendingDesktopMouseDy = 0
            Triple(connection, dx, dy)
        }
        if (command.second == 0 && command.third == 0) return
        val targetDisplayId = desktopMouseTargetDisplayId()
        if (systemMouseInjector.move(targetDisplayId, command.second, command.third)) {
            if (Log.isLoggable(REMOTE_MOUSE_LOG_TAG, Log.DEBUG)) {
                Log.d(
                    REMOTE_MOUSE_LOG_TAG,
                    "system move display=$targetDisplayId dx=${command.second} dy=${command.third}"
                )
            }
            return
        }
        val accepted = runCatching {
            command.first.performPrivateCommand(
                RemoteMouseInputProtocol.ACTION,
                Bundle().apply {
                    putString(RemoteMouseInputProtocol.EXTRA_TYPE, RemoteMouseInputProtocol.TYPE_MOVE)
                    putInt(RemoteMouseInputProtocol.EXTRA_DX, command.second)
                    putInt(RemoteMouseInputProtocol.EXTRA_DY, command.third)
                }
            )
        }.getOrElse { error ->
            Log.w(REMOTE_MOUSE_LOG_TAG, "mouse move dispatch failed", error)
            false
        }
        if (Log.isLoggable(REMOTE_MOUSE_LOG_TAG, Log.DEBUG)) {
            Log.d(
                REMOTE_MOUSE_LOG_TAG,
                "move dx=${command.second} dy=${command.third} accepted=$accepted"
            )
        }
    }

    private fun clearPendingDesktopMouseMove() {
        synchronized(desktopMouseMoveLock) {
            pendingDesktopMouseDx = 0
            pendingDesktopMouseDy = 0
            pendingDesktopMouseConnection = null
        }
    }

    fun sendDesktopMouseButtonState(
        button: String,
        down: Boolean,
        overlayRequestId: Long? = null
    ) {
        if (button !in RemoteMouseInputProtocol.BUTTONS) return
        if (KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            KBoardOverlaySession.input("privateCommand", extras = Bundle().apply {
                putString("action", RemoteMouseInputProtocol.ACTION)
                putString(RemoteMouseInputProtocol.EXTRA_TYPE, RemoteMouseInputProtocol.TYPE_BUTTON)
                putString(RemoteMouseInputProtocol.EXTRA_BUTTON, button)
                putBoolean(RemoteMouseInputProtocol.EXTRA_DOWN, down)
            })
            return
        }
        if (down && button in pressedDesktopMouseButtons) return
        if (!down && button !in pressedDesktopMouseButtons) return
        val targetDisplayId = desktopMouseTargetDisplayId()
        val systemAccepted = systemMouseInjector.button(targetDisplayId, button, down)
        val accepted = systemAccepted || currentInputConnection?.performPrivateCommand(
            RemoteMouseInputProtocol.ACTION,
            Bundle().apply {
                putString(RemoteMouseInputProtocol.EXTRA_TYPE, RemoteMouseInputProtocol.TYPE_BUTTON)
                putString(RemoteMouseInputProtocol.EXTRA_BUTTON, button)
                putBoolean(RemoteMouseInputProtocol.EXTRA_DOWN, down)
            }
        ) == true
        if (Log.isLoggable(REMOTE_MOUSE_LOG_TAG, Log.DEBUG)) {
            Log.d(REMOTE_MOUSE_LOG_TAG, "button=$button down=$down accepted=$accepted")
        }
        if (down) {
            if (accepted) pressedDesktopMouseButtons.add(button)
        } else {
            // A retired InputConnection may reject the final UP. The receiver independently
            // releases held buttons when its keyboard session closes, so never retain stale
            // local state and retry an old UP against a future editor.
            pressedDesktopMouseButtons.remove(button)
        }
    }

    fun sendDesktopSystemKeyState(
        keyCode: Int,
        down: Boolean,
        overlayRequestId: Long? = null
    ) {
        if (keyCode !in DESKTOP_REMOTE_NAVIGATION_KEY_CODES) return
        if (KBoardOverlaySession.ownsPhysical(overlayRequestId)) {
            KBoardOverlaySession.input(
                "key", arg1 = keyCode,
                arg2 = if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
            )
            return
        }
        val editorPackage = currentInputEditorInfo?.packageName
        if (!editorPackage.isNullOrEmpty() && editorPackage !in CROSS_DISPLAY_EDITOR_PACKAGES) {
            // Keep remote navigation on its original transport. Local editor connections
            // cannot execute system HOME; dispatch a balanced pair on the local button release.
            if (down) {
                DesktopNavigationHideBridge.editorDisplayId(applicationContext, editorPackage)
                    ?.let { pressedDesktopLocalNavigationKeys[keyCode] = it }
            } else {
                val editorDisplay = pressedDesktopLocalNavigationKeys.remove(keyCode) ?: return
                if (systemMouseInjector.navigationKeyPress(editorDisplay, keyCode) &&
                    keyCode == KeyEvent.KEYCODE_HOME) {
                    hideFromNavigationBridge()
                }
            }
            return
        }
        if (down) {
            if (keyCode in pressedDesktopRemoteNavigationKeys) return
            val connection = currentInputConnection ?: return
            val downTime = SystemClock.uptimeMillis()
            if (sendDownKeyEvent(downTime, keyCode, connection = connection)) {
                pressedDesktopRemoteNavigationKeys[keyCode] = connection to downTime
            }
        } else {
            val state = pressedDesktopRemoteNavigationKeys.remove(keyCode) ?: return
            sendUpKeyEvent(state.second, keyCode, connection = state.first)
        }
    }

    private fun releaseDesktopSystemKeys() {
        pressedDesktopLocalNavigationKeys.clear()
        pressedDesktopRemoteNavigationKeys.keys.toList().asReversed().forEach { keyCode ->
            sendDesktopSystemKeyState(keyCode, down = false)
        }
    }

    private fun releaseDesktopMouseButtons() {
        pressedDesktopMouseButtons.toList().asReversed().forEach { button ->
            sendDesktopMouseButtonState(button, down = false)
        }
    }

    private fun releaseDesktopInputStates() {
        releaseDesktopSystemKeys()
        releaseDesktopMouseButtons()
        releaseDesktopModifierKeys()
    }

    /**
     * A normal editor owns the same display as its IME. RustDesk deliberately hosts its proxy
     * editor on the opposite display, so route the physical mouse back to the source display that
     * requested the keyboard.
     */
    private fun currentImeDisplayId(): Int {
        val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            window.window?.decorView?.display
        }
        return currentDisplay?.displayId ?: android.view.Display.DEFAULT_DISPLAY
    }

    private fun desktopMouseTargetDisplayId(): Int {
        val imeDisplayId = currentImeDisplayId()
        if (currentInputEditorInfo.packageName !in CROSS_DISPLAY_EDITOR_PACKAGES) {
            return imeDisplayId
        }
        val requestedDisplayId = when (imeDisplayId) {
            android.view.Display.DEFAULT_DISPLAY -> SECONDARY_IME_DISPLAY_ID
            SECONDARY_IME_DISPLAY_ID -> android.view.Display.DEFAULT_DISPLAY
            else -> android.view.Display.DEFAULT_DISPLAY
        }
        val requestedDisplay = getSystemService(DisplayManager::class.java)
            ?.getDisplay(requestedDisplayId)
        return requestedDisplayId.takeIf {
            requestedDisplay?.isValid == true && requestedDisplay.state != android.view.Display.STATE_OFF
        } ?: imeDisplayId
    }

    /**
     * Defer IME window removal until the click's ACTION_UP has left the current dispatch stack.
     * This avoids the V900 ROM retargeting the tail of the gesture to KEMI's button underneath.
     */
    fun requestHideSelfAfterTouch(source: View) {
        if (KBoardOverlaySession.isPhysicalOverlayActive) {
            KBoardOverlaySession.requestClosePhysical()
            return
        }
        cancelPendingShow()
        if (pendingTouchHideRequest != null) return
        source.isEnabled = false
        val host = source.rootView
        val request = Runnable {
            pendingTouchHideRequest = null
            pendingTouchHideHost = null
            pendingTouchHideSource = null
            source.isEnabled = true
            releaseDesktopInputStates()
            // The desktop keyboard can be hosted on D0 while its editor/input connection remains
            // on D2. In that state requestHideSelf() updates the editor display's IME state, but
            // the SoftInputWindow currently attached to D0 can remain visible. Close the window
            // owned by this service generation as well; the delayed callback still guarantees
            // ACTION_UP has left the button before the hierarchy is detached.
            hideWindow()
            requestHideSelf(0)
        }
        pendingTouchHideRequest = request
        pendingTouchHideHost = host
        pendingTouchHideSource = source
        host.postDelayed(request, TOUCH_HIDE_DELAY_MS)
    }

    fun cancelPendingTouchHideRequest() {
        val request = pendingTouchHideRequest ?: return
        pendingTouchHideHost?.removeCallbacks(request)
        pendingTouchHideSource?.isEnabled = true
        pendingTouchHideRequest = null
        pendingTouchHideHost = null
        pendingTouchHideSource = null
    }

    fun deleteSelection() {
        val lastSelection = selection.latest
        if (lastSelection.isEmpty()) return
        selection.predict(lastSelection.start)
        currentInputConnection?.commitText("", 1)
    }

    fun sendCombinationKeyEvents(
        keyEventCode: Int,
        alt: Boolean = false,
        ctrl: Boolean = false,
        shift: Boolean = false
    ) {
        var metaState = 0
        if (alt) metaState = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
        if (ctrl) metaState = metaState or KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
        if (shift) metaState = metaState or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
        val eventTime = SystemClock.uptimeMillis()
        if (alt) sendDownKeyEvent(eventTime, KeyEvent.KEYCODE_ALT_LEFT)
        if (ctrl) sendDownKeyEvent(eventTime, KeyEvent.KEYCODE_CTRL_LEFT)
        if (shift) sendDownKeyEvent(eventTime, KeyEvent.KEYCODE_SHIFT_LEFT)
        sendDownKeyEvent(eventTime, keyEventCode, metaState)
        sendUpKeyEvent(eventTime, keyEventCode, metaState)
        if (shift) sendUpKeyEvent(eventTime, KeyEvent.KEYCODE_SHIFT_LEFT)
        if (ctrl) sendUpKeyEvent(eventTime, KeyEvent.KEYCODE_CTRL_LEFT)
        if (alt) sendUpKeyEvent(eventTime, KeyEvent.KEYCODE_ALT_LEFT)
    }

    fun applySelectionOffset(offsetStart: Int, offsetEnd: Int = 0) {
        val lastSelection = selection.latest
        currentInputConnection?.also {
            val start = max(lastSelection.start + offsetStart, 0)
            val end = max(lastSelection.end + offsetEnd, 0)
            if (start > end) return
            selection.predict(start, end)
            it.setSelection(start, end)
        }
    }

    fun cancelSelection() {
        val lastSelection = selection.latest
        if (lastSelection.isEmpty()) return
        val end = lastSelection.end
        selection.predict(end)
        currentInputConnection?.setSelection(end, end)
    }

    private lateinit var lastKnownConfig: Configuration

    override fun onConfigurationChanged(newConfig: Configuration) {
        val wasLaptop = inputDeviceMgr.laptopMode
        laptopMonitor?.refresh()
        /**
         * skip keyboard|keyboardHidden changes, because we have [inputDeviceMgr]
         * skip uiMode (system light/dark mode) changes, because we have [onThemeChangeListener]
         * to replace InputView(s) when needed
         * [android.inputmethodservice.InputMethodService.onConfigurationChanged] would call
         * resetStateForNewConfiguration() which calls initViews() causes InputView(s) to be replaced again
         * https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r36/core/java/android/inputmethodservice/InputMethodService.java#1984
         */
        val f = ActivityInfo.CONFIG_KEYBOARD or
                ActivityInfo.CONFIG_KEYBOARD_HIDDEN or
                ActivityInfo.CONFIG_UI_MODE
        val diff = lastKnownConfig.diff(newConfig)
        val hardwareMask = ActivityInfo.CONFIG_KEYBOARD or ActivityInfo.CONFIG_KEYBOARD_HIDDEN or
            ActivityInfo.CONFIG_NAVIGATION
        if (LaptopKeyboardPolicy.shouldResetForConfiguration(
                wasLaptop || inputDeviceMgr.laptopMode, diff, hardwareMask)) postFcitxJob { reset() }
        Timber.d("onConfigurationChanged diff=$diff")
        /**
         * perform `super.onConfigurationChanged` only when `newConfig` diff fall outside "skipped" flags
         * we have to calculate the mask ourselves because nobody knows how `handledConfigChanges` works
         * https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r36/core/java/android/inputmethodservice/InputMethodService.java#1876
         */
        if (diff and f != diff) {
            super.onConfigurationChanged(newConfig)
        }
        lastKnownConfig = newConfig
        inputView?.requestCurrentDisplayInsets("configuration")
    }

    override fun onWindowShown() {
        super.onWindowShown()
        voiceShortcutHint?.inputVisibilityChanged(voiceEditorActive)
        removeFloatingOutsideObserver()
        DesktopNavigationHideBridge.onImeWindowShown(
            applicationContext,
            currentImeDisplayId(),
            currentInputEditorInfo?.packageName
        )
        window.window?.let { imeWindow ->
            if (imeWindow.callback !is CrossDisplayNavigationObserver) {
                imeWindow.callback = CrossDisplayNavigationObserver(
                    imeWindow.callback, imeWindow.decorView,
                    { DesktopNavigationHideBridge.isCrossDisplayWindowShown },
                    { hideFromNavigationBridge() }
                )
            }
        }
        inputView?.onImeWindowShown()
        syncFloatingOutsideObserver()
        inputView?.requestCurrentDisplayInsets("window_shown")
        try {
            highlightColor = styledColor(android.R.attr.colorAccent).alpha(0.4f)
        } catch (_: Exception) {
            Timber.w("Device does not support android.R.attr.colorAccent which it should have.")
        }
        InputFeedbacks.syncSystemPrefs()
    }

    override fun onWindowHidden() {
        voiceShortcutHint?.inputVisibilityChanged(false)
        resetVoiceShortcut()
        cancelCurrentVoiceInput()
        Log.i("KBoardNavTrace", "window hidden display=${currentImeDisplayId()}")
        removeFloatingOutsideObserver()
        cancelPendingTouchHideRequest()
        releaseDesktopInputStates()
        DesktopNavigationHideBridge.onImeWindowHidden()
        inputView?.onImeWindowHidden()
        super.onWindowHidden()
    }

    override fun onCreateInputView(): View? {
        inputView?.takeIf { it.reusableForImeShow }?.let {
            Log.i(IME_LIFECYCLE_TAG, "reused input view generation=$inputViewGeneration")
            // This Android 12 dual-display firmware requires the legacy/manual installation
            // contract used by KBoard: setInputView() is called by replaceInputView() and this
            // callback returns null. Returning the View makes the firmware repeatedly tear down
            // and rebind the whole InputMethodService. If the installed view is still reusable,
            // there is nothing to rebuild or reinstall here.
            return null
        }
        replaceInputViews(ThemeManager.activeTheme)
        return null
    }

    /** Builds the same complete view graph used by the stable system IME. */
    internal fun createPhysicalOverlayInputView(
        displayContext: Context,
        requestId: Long,
        layoutName: String? = null,
        callerUid: Int
    ): InputView {
        check(Looper.myLooper() == Looper.getMainLooper())
        capabilityFlags = CapabilityFlags.DefaultFlags
        val view = InputView(
            this, fcitx, ThemeManager.activeTheme, displayContext, requestId
        ).also { view ->
            view.handleEvents = true
            view.startInput(
                EditorInfo().apply {
                    packageName = KEMI_REMOTE_PACKAGE
                    inputType = android.text.InputType.TYPE_CLASS_TEXT
                    imeOptions = EditorInfo.IME_ACTION_NONE
                },
                CapabilityFlags.DefaultFlags
            )
            view.showDesktopKeyboardForPhysicalOverlay(layoutName)
            view.onImeWindowShown()
        }
        postFcitxJob {
            activate(callerUid, KEMI_REMOTE_PACKAGE)
            if (!KBoardOverlaySession.ownsPhysical(requestId)) {
                deactivate(callerUid)
                return@postFcitxJob
            }
            setCapFlags(CapabilityFlags.DefaultFlags)
            focus(true)
            applySavedInputLanguage(allowsInputMethod = true)
            // Physical Overlay renders the full virtual keyboard but never enters
            // onStartInputView(). Reapply bulk candidates for this native frontend
            // generation; otherwise a retained paged mode emits no horizontal list.
            setCandidatePagingMode(0)
            val entry = currentIme()
            view.post { view.refreshPhysicalOverlayInputMethod(entry) }
        }
        return view
    }

    internal fun disposePhysicalOverlayInputView(view: InputView) {
        check(Looper.myLooper() == Looper.getMainLooper())
        view.handleEvents = false
        view.onImeWindowHidden()
        view.dispose()
    }

    internal fun finishPhysicalOverlayInput(callerUid: Int) {
        postFcitxJob {
            if (KBoardOverlaySession.isPhysicalOverlayActive) return@postFcitxJob
            val boundUid = this@FcitxInputMethodService.currentInputBinding?.uid
            if (boundUid == null) {
                focus(false)
            }
            if (boundUid != callerUid) {
                deactivate(callerUid)
            }
        }
    }

    override fun setInputView(view: View) {
        // KBoard installs its input view manually and onCreateInputView() returns null. Keep the
        // framework call centralized here; onCreateInputView() avoids calling us again while the
        // current hierarchy remains reusable.
        super.setInputView(view)
        // input method layout has not changed in 11 years:
        // https://android.googlesource.com/platform/frameworks/base/+/ae3349e1c34f7aceddc526cd11d9ac44951e97b6/core/res/res/layout/input_method.xml
        // expand inputArea to fullscreen
        contentView.findViewById<FrameLayout>(android.R.id.inputArea)
            .updateLayoutParams<ViewGroup.LayoutParams> {
                height = ViewGroup.LayoutParams.MATCH_PARENT
            }
        /**
         * expand InputView to fullscreen, since [android.inputmethodservice.InputMethodService.setInputView]
         * would set InputView's height to [ViewGroup.LayoutParams.WRAP_CONTENT]
         */
        view.updateLayoutParams<ViewGroup.LayoutParams> {
            height = ViewGroup.LayoutParams.MATCH_PARENT
        }
    }

    override fun onConfigureWindow(win: Window, isFullscreen: Boolean, isCandidatesOnly: Boolean) {
        win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private var inputViewLocation = intArrayOf(0, 0)

    private fun syncFloatingOutsideObserver() {
        val imeWindow = window.window ?: return
        val enabled = !ownedResourcesReleased && isInputViewShown &&
            !inputDeviceMgr.laptopMode && inputView?.usesFloatingImeInsets == true && !KBoardOverlaySession.isPhysicalOverlayActive
        if (!enabled) {
            removeFloatingOutsideObserver()
            return
        }
        if (floatingOutsideWindow === imeWindow && imeWindow.callback === floatingOutsideObserver) return
        removeFloatingOutsideObserver()
        val observer = FloatingImeOutsideTouchObserver(imeWindow.callback, {
            !ownedResourcesReleased && floatingOutsideWindow === imeWindow &&
                isInputViewShown && inputView?.usesFloatingImeInsets == true &&
                !KBoardOverlaySession.isPhysicalOverlayActive && showingDialog?.isShowing != true
        }, {
            cancelPendingShow()
            cancelPendingTouchHideRequest()
            releaseDesktopInputStates()
            Timber.tag("KBoardOutsideTouch").i("hide ordinary IME display=%d", currentImeDisplayId())
            hideWindow()
            requestHideSelf(0)
        })
        floatingOutsideObserver = observer
        floatingOutsideWindow = imeWindow
        observer.restartSession()
        imeWindow.callback = observer
        val flags = WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        floatingOutsideAddedFlags = flags and imeWindow.attributes.flags.inv()
        if (floatingOutsideAddedFlags != 0) imeWindow.addFlags(floatingOutsideAddedFlags)
    }

    private fun removeFloatingOutsideObserver() {
        val observer = floatingOutsideObserver ?: return
        observer.stop()
        floatingOutsideWindow?.let { imeWindow ->
            if (imeWindow.callback === observer) imeWindow.callback = observer.original
            if (floatingOutsideAddedFlags != 0) imeWindow.clearFlags(floatingOutsideAddedFlags)
        }
        floatingOutsideObserver = null
        floatingOutsideWindow = null
        floatingOutsideAddedFlags = 0
    }

    override fun onComputeInsets(outInsets: Insets) {
        syncFloatingOutsideObserver()
        if (inputDeviceMgr.laptopMode) {
            // The panel remains allocated but hidden. It must not leave a stale touch region.
            outInsets.contentTopInsets = decorView.height
            outInsets.visibleTopInsets = decorView.height
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.setEmpty()
            return
        }
        inputView?.ordinaryFloatingTouchableRegion()?.let { region ->
            outInsets.contentTopInsets = decorView.height
            outInsets.visibleTopInsets = decorView.height
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(region)
            return
        }
        inputView?.minimalTouchableBounds()?.let { bounds ->
            outInsets.contentTopInsets = decorView.height
            outInsets.visibleTopInsets = decorView.height
            outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_REGION
            outInsets.touchableRegion.set(bounds)
            return
        }
        if (inputDeviceMgr.isVirtualKeyboard) {
            inputView?.keyboardView?.getLocationInWindow(inputViewLocation)
            val touchableTop = inputViewLocation[1] - (inputView?.floatingResizeTouchInset ?: 0)
            outInsets.apply {
                contentTopInsets = inputViewLocation[1]
                visibleTopInsets = touchableTop
                touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
            }
        } else {
            val n = decorView.findViewById<View>(android.R.id.navigationBarBackground)?.height ?: 0
            val h = decorView.height - n
            outInsets.apply {
                contentTopInsets = h
                visibleTopInsets = h
                touchableInsets = Insets.TOUCHABLE_INSETS_VISIBLE
            }
        }
    }

    // always show InputView since we delegate CandidatesView's visibility to it
    @SuppressLint("MissingSuperCall")
    override fun onEvaluateInputViewShown() = true

    fun superEvaluateInputViewShown() = super.onEvaluateInputViewShown()

    override fun onEvaluateFullscreenMode() = false

    fun toggleFloatingKeyboard(): Boolean = inputView?.toggleFloatingKeyboard() ?: false

    fun toggleImeDisplay() {
        // The expanded embedded editor uses the same package as older proxies but
        // has no proxy request extras. Handle its explicit marker first.
        if (ExpandedKeyboardSwitchPolicy.shouldRequestHostRehome(
                currentInputEditorInfo?.privateImeOptions
            )
        ) {
            val request = Intent(ExpandedKeyboardSwitchPolicy.SWITCH_ACTION)
                .setPackage(KEMI_REMOTE_PACKAGE)
            sendOrderedBroadcast(
                request,
                null,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context?, intent: Intent?) {
                        if (!ownedResourcesReleased) toggleImeDisplaySystem()
                    }
                },
                null,
                Activity.RESULT_CANCELED,
                null,
                null
            )
            return
        }
        // Newer remote proxies migrate their editor Activity together with the IME.
        // Keep the older overlay/host-rehome handshake below for older deployments.
        if (currentInputEditorInfo?.packageName in CROSS_DISPLAY_EDITOR_PACKAGES) {
            val extras = currentInputEditorInfo?.extras
            val requestId = extras?.getLong("com.newlink.kemi.kboard.DISPLAY_SWITCH_REQUEST", -1L) ?: -1L
            val supported = extras?.getInt("com.newlink.kemi.kboard.DISPLAY_SWITCH_VERSION", 0) == 1
            val current = currentImeDisplayId()
            val handled = supported && requestId > 0 && runCatching {
                currentInputConnection?.performPrivateCommand(
                    "com.newlink.kemi.kboard.SWITCH_PROXY_DISPLAY",
                    android.os.Bundle().apply {
                        putLong("request_id", requestId)
                        putInt("target_display_id", if (current == SECONDARY_IME_DISPLAY_ID) 0 else SECONDARY_IME_DISPLAY_ID)
                    }
                ) == true
            }.getOrDefault(false)
            Timber.i("KBoard remote display switch delegated=%s supported=%s", handled, supported)
            if (!handled) Toast.makeText(this, R.string.remote_screen_switch_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        toggleImeDisplaySystem()
    }

    private fun toggleImeDisplaySystem() {
        val secondaryDisplay = getSystemService(DisplayManager::class.java)
            ?.getDisplay(SECONDARY_IME_DISPLAY_ID)
        if (secondaryDisplay == null) {
            Toast.makeText(this, R.string.secondary_display_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val relayIme = ComponentName(this, DisplaySwitchInputMethodService::class.java)
            .flattenToShortString()
        if (inputMethodManager.enabledInputMethodList.none { it.id == relayIme }) {
            Timber.e("Display-switch IME relay is not enabled")
            Toast.makeText(this, R.string.screen_switch_relay_unavailable, Toast.LENGTH_SHORT).show()
            return
        }

        val currentDisplayId = currentImeDisplayId()
        val moveToSecondary = currentDisplayId != SECONDARY_IME_DISPLAY_ID
        DesktopNavigationHideBridge.setCrossDisplayRoute(!moveToSecondary)
        if (moveToSecondary) {
            DesktopNavigationHideBridge.disarm()
        } else {
            DesktopNavigationHideBridge.arm(applicationContext)
        }
        val mode = if (moveToSecondary) DISPLAY_IME_MODE_LOCAL else DISPLAY_IME_MODE_FALLBACK
        val policyIntent = Intent(ACTION_SET_DISPLAY_IME_POLICY)
            .setPackage(DISPLAY_IME_POLICY_PACKAGE)
            .putExtra(EXTRA_DISPLAY_ID, SECONDARY_IME_DISPLAY_ID)
            .putExtra(EXTRA_MODE, mode)
        Timber.i(
            "Requested IME display switch: current=%d target=%d mode=%s",
            currentDisplayId,
            if (moveToSecondary) SECONDARY_IME_DISPLAY_ID else android.view.Display.DEFAULT_DISPLAY,
            mode
        )

        // Android 12 applies this vendor policy when it creates a new IME token. Wait until the
        // ordered vendor receiver has finished, then bind the one-shot KBoard relay. This avoids
        // racing token creation against the policy update.
        sendOrderedBroadcast(
            policyIntent,
            null,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    // The ordered vendor policy callback can arrive after the dual-display
                    // firmware has already replaced this service generation.
                    if (!ownedResourcesReleased) switchInputMethod(relayIme)
                }
            },
            null,
            Activity.RESULT_OK,
            null,
            null
        )
    }

    private fun forwardKeyEvent(event: KeyEvent): Boolean {
        // reason to use a self increment index rather than timestamp:
        // KeyUp and KeyDown events actually can happen on the same time
        val timestamp = cachedKeyEventIndex++
        cachedKeyEvents.put(timestamp, event)
        val sym = KeySym.fromKeyEvent(event)
        if (sym != null) {
            val states = KeyStates.fromKeyEvent(event)
            val up = event.action == KeyEvent.ACTION_UP
            postFcitxJob {
                sendKey(sym, states, event.scanCode, up, timestamp)
            }
            return true
        }
        Timber.d("Skipped KeyEvent: $event")
        return false
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        laptopMonitor?.refresh()
        if (handleVoiceShortcut(event)) return true
        return dispatchPhysicalKeyDown(keyCode, event)
    }

    private fun dispatchPhysicalKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // PAD firmware represents the physical mouse right button as BACK.
        // Leave both edges to the focused application, including when IME is hidden.
        if (keyCode == KeyEvent.KEYCODE_BACK && isMouseBackEvent(event)) return false
        // Never consume system BACK from the IME. Android 12 gesture navigation can mark an
        // edge-back event as FLAG_VIRTUAL_HARD_KEY, so filtering on that flag also swallows the
        // focused application's normal right-edge back gesture. The desktop keyboard's explicit
        // BACK button uses sendDesktopSystemKeyState() and remains unaffected.
        if (keyCode == KeyEvent.KEYCODE_BACK && shouldConsumeImeNavigationBack(event.flags, event.source)) {
            return true
        }
        // Physical key events must reach the engine even when the previous key was
        // released less than 12 ms ago. That interval is valid during fast typing.
        // On-screen touch/voice gesture handling belongs to the keyboard views.
        // request to show floating CandidatesView when pressing physical keyboard
        if (inputDeviceMgr.evaluateOnKeyDown(event, this)) {
            postFcitxJob {
                focus(true)
            }
            forceShowSelf()
        }
        if (isShiftKeyCode(keyCode)) {
            if (event.repeatCount == 0) {
                val chord = event.isCtrlPressed || event.isAltPressed || event.isMetaPressed
                shiftTapKeyCode = if (chord) 0 else keyCode
                shiftTapDownTime = event.eventTime
            }
            // Shift 不进入 Fcitx，避免内置 AltTriggerKeys(Shift_L) 与轻按切换重复触发；
            // 原事件交还目标应用，Shift+字母的状态由字母事件自身的 metaState 携带。
            return super.onKeyDown(keyCode, event)
        }
        shiftTapKeyCode = 0
        return forwardKeyEvent(event) || super.onKeyDown(keyCode, event)
    }

    private fun isShiftKeyCode(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (handleVoiceShortcut(event)) return true
        // PAD firmware represents the physical mouse right button as BACK.
        // Leave both edges to the focused application, including when IME is hidden.
        if (keyCode == KeyEvent.KEYCODE_BACK && isMouseBackEvent(event)) return false
        // System BACK must reach the focused application; see onKeyDown above.
        if (keyCode == KeyEvent.KEYCODE_BACK && shouldConsumeImeNavigationBack(event.flags, event.source)) {
            return true
        }
        if (isShiftKeyCode(keyCode)) {
            val tap = shiftTapKeyCode == keyCode &&
                event.eventTime - shiftTapDownTime <= DesktopKeyPolicy.SHIFT_TAP_MAX_MS
            shiftTapKeyCode = 0
            if (tap) {
                postFcitxJob { toggleIme() }
            }
            return super.onKeyUp(keyCode, event)
        }
        return forwardKeyEvent(event) || super.onKeyUp(keyCode, event)
    }

    private fun isMouseBackEvent(event: KeyEvent): Boolean =
        event.isFromSource(InputDevice.SOURCE_MOUSE) ||
            (android.os.Build.VERSION.SDK_INT >= 26 &&
                event.isFromSource(InputDevice.SOURCE_MOUSE_RELATIVE))

    // Added in API level 14, deprecated in 29
    // it's needed because editors still use it even on API 36
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onViewClicked(focusChanged: Boolean) {
        super.onViewClicked(focusChanged)
        inputDeviceMgr.evaluateOnViewClicked(this)
    }

    @RequiresApi(34)
    override fun onUpdateEditorToolType(toolType: Int) {
        super.onUpdateEditorToolType(toolType)
        inputDeviceMgr.evaluateOnUpdateEditorToolType(toolType, this)
    }

    private var firstBindInput = true

    override fun onBindInput() {
        val uid = currentInputBinding.uid
        val pkgName = pkgNameCache.forUid(uid)
        Timber.d("onBindInput: uid=$uid pkg=$pkgName")
        postFcitxJob {
            // ensure InputContext has been created before focusing it
            activate(uid, pkgName)
        }
        nativeInputBound = true
        if (firstBindInput) {
            firstBindInput = false
            // only use input method from subtype for the first `onBindInput`, because
            // 1. fcitx has `ShareInputState` option, thus reading input method from subtype
            //    everytime would ruin `ShareInputState=Program`
            // 2. im from subtype should be read once, when user changes input method from other
            //    app to a subtype of ours via system input method picker (on 34+)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val subtype = inputMethodManager.currentInputMethodSubtype ?: return
                val im = SubtypeManager.inputMethodOf(subtype)
                postFcitxJob {
                    activateIme(im)
                }
            }
        }
    }

    /**
     * When input method changes internally (eg. via language switch key or keyboard shortcut),
     * we want to notify system that subtype has changed (see [^1]), then ignore the incoming
     * [onCurrentInputMethodSubtypeChanged] callback.
     * Input method should only be changed when user changes subtype in system input method picker
     * manually.
     */
    private var skipNextSubtypeChange: String? = null

    override fun onCurrentInputMethodSubtypeChanged(newSubtype: InputMethodSubtype) {
        super.onCurrentInputMethodSubtypeChanged(newSubtype)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val im = SubtypeManager.inputMethodOf(newSubtype)
            Timber.d("onCurrentInputMethodSubtypeChanged: im=$im")
            // don't change input method if this "subtype change" was our notify to system
            // see [^1]
            if (skipNextSubtypeChange == im) {
                skipNextSubtypeChange = null
                return
            }
            postFcitxJob {
                activateIme(im)
            }
        }
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        inputView?.cancelFloatingCursor()
        cancelCurrentVoiceInput()
        resetVoiceShortcut()
        voiceEscapeDevice = null
        hardwareVoiceCursor.set(Float.NaN, Float.NaN, Float.NaN, Float.NaN)
        voiceEditorActive = !attribute.isTypeNull()
        super.onStartInput(attribute, restarting)
        laptopMonitor?.refresh()
        voiceShortcutHint?.inputVisibilityChanged(voiceEditorActive && isInputViewShown)
        floatingOutsideObserver?.restartSession()
        if (!KBoardOverlaySession.isOverlayEditor(attribute)) {
            window.window?.decorView?.display?.displayId?.let(
                KBoardOverlaySession::closeForRegularInput
            )
        }
        // update selection as soon as possible
        // sometimes when restarting input, onUpdateSelection happens before onStartInput, and
        // initialSel{Start,End} is outdated. but it's the client app's responsibility to send
        // right cursor position, try to workaround this would simply introduce more bugs.
        selection.resetTo(attribute.initialSelStart, attribute.initialSelEnd)
        resetComposingState()
        val flags = CapabilityFlags.fromEditorInfo(attribute)
        capabilityFlags = flags
        candidatesView?.beginEditor(
            !flags.has(CapabilityFlag.Password) && !flags.has(CapabilityFlag.Disable))
        // EditorInfo may change between onStartInput and onStartInputView
        inputDeviceMgr.notifyOnStartInput(attribute)
        Timber.d("onStartInput: initialSel=${selection.current}, restarting=$restarting")
        val isNullType = attribute.isTypeNull()
        // wait until InputContext created/activated
        postFcitxJob {
            if (restarting) {
                // when input restarts in the same editor, focus out to clear previous state
                focus(false)
                // try focus out before changing CapabilityFlags,
                // to avoid confusing state of different text fields
            }
            // EditorInfo can be different in onStartInput and onStartInputView,
            // especially in browsers
            setCapFlags(flags)
            // for hardware keyboard, focus to allow switching input methods before onStartInputView
            if (!isNullType) {
                focus(true)
            }
            applySavedInputLanguage(
                InputLanguagePolicy.allowsRestore(
                    hasTextField = !isNullType,
                    blocksInputMethod = flags.has(CapabilityFlag.Password) ||
                        flags.has(CapabilityFlag.Disable)
                )
            )
        }
    }

    /**
     * 每个进程只对齐一次本地记录。没有记录时激活拼音；已经是目标语言时不再调用引擎。
     * 密码框会暂时禁用输入法，留到下一个普通输入框再恢复，避免把英文写回本地。
     */
    private suspend fun FcitxAPI.applySavedInputLanguage(allowsInputMethod: Boolean) {
        if (InputLanguageSession.applied || !allowsInputMethod) return
        val enabled = enabledIme().map { it.uniqueName }.toSet()
        val target = InputLanguagePolicy.resolve(
            InputLanguageSession.choice ?: InputLanguageStore.read(this@FcitxInputMethodService),
            enabled
        ) ?: return
        if (!InputLanguageSession.tryMarkApplied()) return
        val current = currentIme().uniqueName
        if (!InputLanguagePolicy.shouldApply(current, target)) return
        InputLanguageSession.restoreTarget = target
        activateIme(target)
    }

    private fun rememberUserInputLanguage() {
        postFcitxJob {
            val selected = currentIme().uniqueName
            val stored = InputLanguageStore.read(this@FcitxInputMethodService)
            if (!InputLanguagePolicy.shouldSave(InputLanguageSession.restoreTarget, selected, stored)) {
                if (InputLanguageSession.restoreTarget == selected) {
                    InputLanguageSession.restoreTarget = null
                }
                return@postFcitxJob
            }
            InputLanguageSession.restoreTarget = null
            InputLanguageSession.choice = selected
            InputLanguageStore.saveIfChanged(this@FcitxInputMethodService, selected)
        }
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        Timber.d("onStartInputView: restarting=$restarting")
        val newShowOrEditor = shouldAvoidOnStart(candidateEditorVisible, restarting)
        inputView?.cancelFloatingCursor()
        candidateEditorVisible = !info.isTypeNull()
        laptopMonitor?.refresh()
        candidatesView?.setLaptopMode(inputDeviceMgr.laptopMode, candidateEditorVisible)
        inputView?.requestCurrentDisplayInsets("start_input_view")
        postFcitxJob {
            focus(true)
        }
        val useVirtualKeyboard = inputDeviceMgr.evaluateOnStartInputView(info, this)
        // A new Service starts in virtual mode, while the shared native frontend may still
        // be in paged (physical keyboard) mode from the previous Service generation.
        // Reapply the mode even when InputDeviceManager's value did not change.
        postFcitxJob {
            setCandidatePagingMode(if (inputDeviceMgr.isVirtualKeyboard) 0 else 1)
        }
        if (useVirtualKeyboard) {
            // because onStartInputView will always be called after onStartInput,
            // editorInfo and capFlags should be up-to-date
            inputView?.startInput(info, capabilityFlags, restarting)
            if (newShowOrEditor && candidateEditorVisible && !inputDeviceMgr.laptopMode) {
                inputView?.beginFloatingCursor(info) {
                    currentInputConnection?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE) == true
                }
            }
        } else {
            if (currentInputConnection?.monitorCursorAnchor() != true) {
                if (!decorLocationUpdated) {
                    updateDecorLocation()
                }
                // anchor CandidatesView to bottom-left corner in case InputConnection does not
                // support monitoring CursorAnchorInfo
                candidatesView?.updateCursorAnchor(contentSize)
            }
            showStatusIcon(StatusIconMapping.fromEntry(fcitx.runImmediately { inputMethodEntryCached }))
        }
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        // onUpdateSelection can left behind when user types quickly enough, eg. long press backspace
        if (oldSelStart != newSelStart || oldSelEnd != newSelEnd) inputView?.cancelFloatingCursor()
        cursorUpdateIndex += 1
        Timber.d("onUpdateSelection: old=[$oldSelStart,$oldSelEnd] new=[$newSelStart,$newSelEnd] cand=[$candidatesStart,$candidatesEnd]")
        handleCursorUpdate(
            newSelStart,
            newSelEnd,
            candidatesStart,
            candidatesEnd,
            cursorUpdateIndex
        )
        inputView?.updateSelection(newSelStart, newSelEnd)
    }

    private val contentSize = floatArrayOf(0f, 0f)
    private val decorLocation = floatArrayOf(0f, 0f)
    private val decorLocationInt = intArrayOf(0, 0)
    private var decorLocationUpdated = false

    private fun updateDecorLocation(): Boolean {
        if (ownedResourcesReleased) return false
        val contentView = contentViewRef ?: return false
        val decorView = decorViewRef ?: return false
        contentSize[0] = contentView.width.toFloat()
        contentSize[1] = contentView.height.toFloat()
        decorView.getLocationOnScreen(decorLocationInt)
        decorLocation[0] = decorLocationInt[0].toFloat()
        decorLocation[1] = decorLocationInt[1].toFloat()
        // contentSize and decorLocation can be completely wrong,
        // when measuring right after the very first onStartInputView() of an IMS' lifecycle
        if (contentSize[0] > 0 && contentSize[1] > 0) {
            decorLocationUpdated = true
        }
        return true
    }

    private val anchorPosition = floatArrayOf(0f, 0f, 0f, 0f)

    override fun onUpdateCursorAnchorInfo(info: CursorAnchorInfo) {
        // Android 12 may deliver queued session callbacks after replacement or onDestroy().
        // Retired services no longer own a candidate window; do not read anchor/window state.
        if (ownedResourcesReleased || contentViewRef == null || decorViewRef == null) return
        if (inputDeviceMgr.isVirtualKeyboard) inputView?.onFloatingCursor(info)
        val bounds = info.getCharacterBounds(0)
        if (bounds != null) {
            // anchor to start of composing span instead of insertion mark if available
            val horizontal =
                if (candidatesView?.layoutDirection == View.LAYOUT_DIRECTION_RTL) bounds.right else bounds.left
            anchorPosition[0] = horizontal
            anchorPosition[1] = bounds.bottom
            anchorPosition[2] = horizontal
            anchorPosition[3] = bounds.top
        } else {
            anchorPosition[0] = info.insertionMarkerHorizontal
            anchorPosition[1] = info.insertionMarkerBottom
            anchorPosition[2] = info.insertionMarkerHorizontal
            anchorPosition[3] = info.insertionMarkerTop
        }
        // avoid calling `decorView.getLocationOnScreen` repeatedly
        if (!decorLocationUpdated && !updateDecorLocation()) return
        if (anchorPosition.any(Float::isNaN)) {
            hardwareVoiceCursor.set(Float.NaN, Float.NaN, Float.NaN, Float.NaN)
            // anchor candidates view to bottom-left corner in case CursorAnchorInfo is invalid
            candidatesView?.updateCursorAnchor(contentSize)
            return
        }
        // params of `Matrix.mapPoints` must be [x0, y0, x1, y1]
        info.matrix.mapPoints(anchorPosition)
        hardwareVoiceCursor.set(
            minOf(anchorPosition[0], anchorPosition[2]), minOf(anchorPosition[1], anchorPosition[3]),
            maxOf(anchorPosition[0], anchorPosition[2]), maxOf(anchorPosition[1], anchorPosition[3])
        )
        val (xOffset, yOffset) = decorLocation
        anchorPosition[0] -= xOffset
        anchorPosition[1] -= yOffset
        anchorPosition[2] -= xOffset
        anchorPosition[3] -= yOffset
        candidatesView?.updateCursorAnchor(anchorPosition, contentSize)
    }

    private fun handleCursorUpdate(
        newSelStart: Int,
        newSelEnd: Int,
        newComposingStart: Int,
        newComposingEnd: Int,
        updateIndex: Int
    ) {
        if (selection.consume(newSelStart, newSelEnd)) {
            // try restore composing range in case it was dropped by InputFilter
            // but only when prediction matches, since InputFilter can also change editor content
            // ref:
            // https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r36/core/java/android/widget/Editor.java#2083
            // https://android.googlesource.com/platform/frameworks/base/+/refs/tags/android-15.0.0_r36/core/java/android/widget/TextView.java#7351
            if (newComposingStart == -1 && newComposingEnd == -1 && composing.isNotEmpty()) {
                currentInputConnection?.setComposingRegion(composing.start, composing.end)
            }
            return // do nothing if prediction matches
        } else {
            // cursor update can't match any prediction: it's treated as a user input
            selection.resetTo(newSelStart, newSelEnd)
        }
        // skip selection range update, we only care about selection cursor (zero width) here
        if (newSelStart != newSelEnd) return
        // do reset if composing is empty && input panel is not empty
        if (composing.isEmpty()) {
            postFcitxJob {
                if (!isEmpty()) {
                    Timber.d("handleCursorUpdate: reset")
                    reset()
                }
            }
            return
        }
        // check if cursor inside composing text
        if (composing.contains(newSelStart)) {
            if (ignoreSystemCursor) return
            // fcitx cursor position is relative to client preedit (composing text)
            val position = newSelStart - composing.start
            // move fcitx cursor when cursor position changed
            if (position != composingText.cursor) {
                // cursor in InvokeActionEvent counts by "UTF-8 characters"
                val codePointPosition = composingText.codePointCountUntil(position)
                postFcitxJob {
                    if (updateIndex != cursorUpdateIndex) return@postFcitxJob
                    Timber.d("handleCursorUpdate: move fcitx cursor to $codePointPosition")
                    moveCursor(codePointPosition)
                }
            }
        } else {
            Timber.d("handleCursorUpdate: focus out/in")
            resetComposingState()
            // cursor outside composing range, finish composing as-is
            currentInputConnection?.finishComposingText()
            // `fcitx.reset()` here would commit preedit after new cursor position
            // since we have `ClientUnfocusCommit`, focus out and in would do the trick
            postFcitxJob {
                focusOutIn()
            }
        }
    }

    // because setComposingText(text, cursor) can only put cursor at end of composing,
    // sometimes onUpdateSelection would receive event with wrong cursor position.
    // those events need to be filtered.
    // because of https://android.googlesource.com/platform/frameworks/base.git/+/refs/tags/android-11.0.0_r45/core/java/android/view/inputmethod/BaseInputConnection.java#851
    // it's not possible to set cursor inside composing text
    private fun updateComposingText(text: FormattedText) {
        val ic = currentInputConnection ?: return
        val lastSelection = selection.latest
        ic.beginBatchEdit()
        if (composingText.spanEquals(text)) {
            // composing text content is up-to-date
            // update cursor only when it's not empty AND cursor position is valid
            if (text.length > 0 && text.cursor >= 0) {
                val p = text.cursor + composing.start
                if (p != lastSelection.start) {
                    Timber.d("updateComposingText: set Android selection ($p, $p)")
                    ic.setSelection(p, p)
                    selection.predict(p)
                }
            }
        } else {
            // composing text content changed
            Timber.d("updateComposingText: '$text' lastSelection=$lastSelection")
            if (text.isEmpty()) {
                if (composing.isEmpty()) {
                    // do not reset saved selection range when incoming composing
                    // and saved composing range are both empty:
                    // composing.start is invalid when it's empty.
                    selection.predict(lastSelection.start)
                } else {
                    // clear composing text, put cursor at start of original composing
                    selection.predict(composing.start)
                    composing.clear()
                }
                ic.setComposingText("", 1)
            } else {
                val start = if (composing.isEmpty()) lastSelection.start else composing.start
                composing.update(start, start + text.length)
                // skip cursor reposition when:
                // - preedit cursor is at the end
                // - cursor position is invalid
                if (text.cursor == text.length || text.cursor < 0) {
                    selection.predict(composing.end)
                    ic.setComposingText(text.toSpannedString(highlightColor), 1)
                } else {
                    val p = text.cursor + composing.start
                    selection.predict(p)
                    ic.setComposingText(text.toSpannedString(highlightColor), 1)
                    ic.setSelection(p, p)
                }
            }
            Timber.d("updateComposingText: composing=$composing")
        }
        composingText = text
        ic.endBatchEdit()
    }

    /**
     * Finish composing text and leave cursor position as-is.
     * Also updates internal composing state of [FcitxInputMethodService].
     */
    fun finishComposing() {
        val ic = currentInputConnection ?: return
        if (composing.isEmpty()) return
        composing.clear()
        composingText = FormattedText.Empty
        ic.finishComposingText()
    }

    @SuppressLint("RestrictedApi")
    @RequiresApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        // ignore inline suggestion when disabled by user || using physical keyboard with floating candidates view
        if (!inlineSuggestions || !inputDeviceMgr.isVirtualKeyboard) return null
        val theme = ThemeManager.activeTheme
        val chipDrawable =
            if (theme.isDark) R.drawable.bkg_inline_suggestion_dark else R.drawable.bkg_inline_suggestion_light
        val chipBg = Icon.createWithResource(this, chipDrawable).setTint(theme.keyTextColor)
        val style = InlineSuggestionUi.newStyleBuilder()
            .setSingleIconChipStyle(
                ViewStyle.Builder()
                    .setBackgroundColor(Color.TRANSPARENT)
                    .setPadding(0, 0, 0, 0)
                    .build()
            )
            .setChipStyle(
                ViewStyle.Builder()
                    .setBackground(chipBg)
                    .setPadding(dp(10), 0, dp(10), 0)
                    .build()
            )
            .setTitleStyle(
                TextViewStyle.Builder()
                    .setLayoutMargin(dp(4), 0, dp(4), 0)
                    .setTextColor(theme.keyTextColor)
                    .setTextSize(14f)
                    .build()
            )
            .setSubtitleStyle(
                TextViewStyle.Builder()
                    .setTextColor(theme.altKeyTextColor)
                    .setTextSize(12f)
                    .build()
            )
            .setStartIconStyle(
                ImageViewStyle.Builder()
                    .setTintList(ColorStateList.valueOf(theme.altKeyTextColor))
                    .build()
            )
            .setEndIconStyle(
                ImageViewStyle.Builder()
                    .setTintList(ColorStateList.valueOf(theme.altKeyTextColor))
                    .build()
            )
            .build()
        val styleBundle = UiVersions.newStylesBuilder()
            .addStyle(style)
            .build()
        val spec = InlinePresentationSpec
            .Builder(Size(0, 0), Size(Int.MAX_VALUE, Int.MAX_VALUE))
            .setStyle(styleBundle)
            .build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(InlineSuggestionsRequest.SUGGESTION_COUNT_UNLIMITED)
            .build()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        if (!inlineSuggestions || !inputDeviceMgr.isVirtualKeyboard) return false
        return inputView?.handleInlineSuggestions(response) == true
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        resetVoiceShortcut()
        cancelCurrentVoiceInput()
        candidateEditorVisible = false
        candidatesView?.setLaptopMode(inputDeviceMgr.laptopMode, false)
        removeFloatingOutsideObserver()
        cancelPendingShow()
        Timber.d("onFinishInputView: finishingInput=$finishingInput")
        cancelPendingTouchHideRequest()
        releaseDesktopInputStates()
        inputView?.onImeWindowHidden()
        decorLocationUpdated = false
        inputDeviceMgr.onFinishInputView()
        currentInputConnection?.apply {
            finishComposingText()
            monitorCursorAnchor(false)
        }
        resetComposingState()
        postFcitxJob {
            focusOutIn()
        }
        hideStatusIcon()
        showingDialog?.dismiss()
    }

    override fun onFinishInput() {
        inputView?.cancelFloatingCursor()
        voiceShortcutHint?.inputVisibilityChanged(false)
        voiceEditorActive = false
        cancelCurrentVoiceInput()
        resetVoiceShortcut()
        candidateEditorVisible = false
        candidatesView?.setLaptopMode(inputDeviceMgr.laptopMode, false)
        removeFloatingOutsideObserver()
        super.onFinishInput()
        Timber.d("onFinishInput")
        cancelPendingTouchHideRequest()
        clearPendingDesktopMouseMove()
        releaseDesktopInputStates()
        if (!KBoardOverlaySession.isPhysicalOverlayActive) {
            postFcitxJob {
                focus(false)
            }
        }
        capabilityFlags = CapabilityFlags.DefaultFlags
    }

    override fun onUnbindInput() {
        voiceShortcutHint?.inputVisibilityChanged(false)
        voiceEditorActive = false
        cancelCurrentVoiceInput()
        resetVoiceShortcut()
        nativeInputBound = false
        removeFloatingOutsideObserver()
        // InputMethodService clears currentInputBinding during super.onUnbindInput(). Capture
        // the editor uid first so the native context is always deactivated for this session.
        val uid = currentInputBinding?.uid
        super.onUnbindInput()
        cancelPendingTouchHideRequest()
        clearPendingDesktopMouseMove()
        releaseDesktopInputStates()
        cachedKeyEvents.evictAll()
        cachedKeyEventIndex = 0
        cursorUpdateIndex = 0
        // currentInputBinding can be null on some devices under some special Multi-screen mode
        if (uid == null) return
        Timber.d("onUnbindInput: uid=$uid")
        if (!KBoardOverlaySession.isPhysicalOverlayActive) {
            postFcitxJob {
                deactivate(uid)
            }
        }
    }

    override fun onDestroy() {
        releaseOwnedResources("framework_destroy")
        synchronized(PROCESS_IME_INSTANCE_LOCK) {
            if (processImeInstance?.get() === this) {
                processImeInstance = null
            }
        }
        super.onDestroy()
        // Android 12 dual-display firmware may keep an obsolete IInputMethodSessionWrapper and
        // deliver hide/update callbacks after onDestroy(). Keep the framework-owned window and
        // its lightweight internal Views intact: nulling private fields (or tearing down their
        // hierarchy reflectively) makes those valid late callbacks crash in
        // InputMethodService.updateFullscreenMode(). The heavyweight KBoard hierarchy was
        // already disposed and replaced with an application-context placeholder above.
        contentViewRef = null
        decorViewRef = null
    }

    private var showingDialog: Dialog? = null

    fun showDialog(dialog: Dialog) {
        if (ownedResourcesReleased) {
            dialog.dismiss()
            return
        }
        showingDialog?.dismiss()
        dialog.window?.also {
            it.attributes.apply {
                token = decorView.windowToken
                type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            }
            it.addFlags(
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            )
            it.setDimAmount(styledFloat(android.R.attr.backgroundDimAmount))
        }
        dialog.setOnDismissListener {
            showingDialog = null
        }
        dialog.show()
        showingDialog = dialog
    }

    @Suppress("ConstPropertyName")
    companion object {
        private const val IME_LIFECYCLE_TAG = "KBoardImeLifecycle"
        private const val REMOTE_MOUSE_LOG_TAG = "KBoardRemoteMouse"
        private val DESKTOP_REMOTE_NAVIGATION_KEY_CODES = setOf(
            KeyEvent.KEYCODE_HOME,
            KeyEvent.KEYCODE_BACK
        )
        private const val MAX_PENDING_MOUSE_DELTA = 240
        private val PROCESS_IME_INSTANCE_LOCK = Any()
        private var processImeInstance: WeakReference<FcitxInputMethodService>? = null

        internal fun currentProcessInstance(): FcitxInputMethodService? =
            synchronized(PROCESS_IME_INSTANCE_LOCK) {
                processImeInstance?.get()?.takeUnless { it.ownedResourcesReleased }
            }

        internal fun requestOverlayImeTokenRefresh(): Boolean {
            val instance = synchronized(PROCESS_IME_INSTANCE_LOCK) {
                processImeInstance?.get()?.takeUnless { it.ownedResourcesReleased }
            } ?: return false
            instance.window.window?.decorView?.post {
                if (!instance.ownedResourcesReleased &&
                    KBoardOverlaySession.virtualDisplayId != android.view.Display.INVALID_DISPLAY
                ) {
                    val relay = ComponentName(
                        instance,
                        DisplaySwitchInputMethodService::class.java
                    ).flattenToShortString()
                    runCatching { instance.switchInputMethod(relay) }
                        .onFailure { Timber.e(it, "Failed to refresh Overlay IME token") }
                }
            }
            return true
        }

        internal fun hideFromNavigationBridge() {
            val service = synchronized(PROCESS_IME_INSTANCE_LOCK) {
                processImeInstance?.get()
            } ?: return
            if (service.ownedResourcesReleased) return
            service.releaseDesktopInputStates()
            service.hideWindow()
            service.requestHideSelf(0)
        }

        const val DeleteSurroundingFlag = "org.fcitx.fcitx5.android.DELETE_SURROUNDING"
        private const val ACTION_SET_DISPLAY_IME_POLICY =
            "com.newlink.action.SET_DISPLAY_IME_POLICY"
        private const val DISPLAY_IME_POLICY_PACKAGE = "com.newlink.device.ime"
        private const val KEMI_REMOTE_PACKAGE = "com.newlinksz.kemi.remote"
        private val CROSS_DISPLAY_EDITOR_PACKAGES = setOf(
            "com.carriez.flutter_hbb",
            KEMI_REMOTE_PACKAGE
        )
        private const val EXTRA_DISPLAY_ID = "display_id"
        private const val EXTRA_MODE = "mode"
        private const val DISPLAY_IME_MODE_LOCAL = "local"
        private const val DISPLAY_IME_MODE_FALLBACK = "fallback"
        private const val SECONDARY_IME_DISPLAY_ID = 2
        private const val TOUCH_HIDE_DELAY_MS = 100L
    }
}
