package org.fcitx.fcitx5.android.input.voice

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.InputConnection
import android.widget.Toast
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.FcitxInputMethodService
import splitties.dimensions.dp

/** Service-owned voice session: works without showing/creating the soft keyboard view. */
internal class HardwareVoiceController(private val service: FcitxInputMethodService) {
    private val handler = Handler(Looper.getMainLooper())
    private var client: IflytekAsrClient? = null
    private var target: InputConnection? = null
    private var generation = 0
    private var permissionPromptAt = -5000L
    private var panel: VoiceShortcutPreviewView? = null
    private var fadingPanel = false
    private var manager: WindowManager? = null
    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { cancel() }
    }
    private val timeout = Runnable { stop() }
    val active: Boolean get() = target != null

    fun start() {
        // A new deliberate hold supersedes a previous pending final result.
        if (active || panel != null) cancel()
        if (!service.canStartHardwareVoice()) {
            toast(service.getString(R.string.voice_shortcut_no_editor))
            return
        }
        if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast(service.getString(R.string.voice_input_permission_required))
            val now = SystemClock.elapsedRealtime()
            if (now - permissionPromptAt >= 3000) {
                permissionPromptAt = now
                runCatching {
                    service.startActivity(Intent(service, VoicePermissionActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
            // Granting permission must never implicitly open the microphone.
            return
        }
        if (!VoiceInputChecks.networkAvailable(service)) {
            toast(service.getString(R.string.voice_input_network_unavailable))
            return
        }
        val connection = service.currentInputConnection ?: return
        service.claimVoiceInput(this, ::cancel)
        target = connection
        val session = ++generation
        if (!showPanel()) {
            cancel()
            toast(service.getString(R.string.voice_shortcut_ui_unavailable))
            return
        }
        try {
            // SCREEN_OFF is a protected system broadcast, also on Android 12.
            service.registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
            screenReceiverRegistered = true
        } catch (_: RuntimeException) {
            cancel()
            toast(service.getString(R.string.voice_shortcut_ui_unavailable))
            return
        }
        // Finish any existing pinyin composing text before voice, without committing partial ASR.
        service.finishComposing()
        service.postFcitxJob { reset() }
        val asr = IflytekAsrClient(service.applicationContext,
            onStateChanged = { state ->
                if (valid(session, connection)) {
                    when (state) {
                        IflytekAsrClient.State.Starting -> showStatus(R.string.voice_preview_connecting)
                        IflytekAsrClient.State.Listening -> {
                            showStatus(R.string.voice_preview_listening)
                            handler.removeCallbacks(timeout)
                            handler.postDelayed(timeout, 60_000)
                        }
                        IflytekAsrClient.State.Finishing -> {
                            showStatus(R.string.voice_preview_finishing)
                            panel?.updateLevel(0f)
                        }
                        IflytekAsrClient.State.Idle -> Unit // final/error owns cleanup
                    }
                }
            },
            onFinal = { text ->
                if (valid(session, connection)) finish(text, connection)
            },
            onError = { error ->
                if (valid(session, connection)) {
                    if (isEmptyVoiceResult(error)) endSession(fade = true)
                    else {
                        cancel()
                        toast(VoiceInputChecks.error(service, error))
                    }
                }
            },
            onPartial = { text ->
                if (valid(session, connection) && !fadingPanel) panel?.showTranscript(text)
            },
            onAudioLevel = { level ->
                if (session == generation) panel?.updateLevel(level)
            })
        client = asr
        asr.start() // same authentication, timeouts, recording and cleanup as touch voice
    }

    private fun valid(session: Int, connection: InputConnection): Boolean {
        if (session != generation || target !== connection) return false
        if (!service.canStartHardwareVoice() || service.currentInputConnection !== connection) {
            cancel()
            return false
        }
        return true
    }

    fun release() = stop()

    private fun finish(text: String, connection: InputConnection) {
        if (text.isNotBlank() && !runCatching { connection.commitText(text, 1) }.getOrDefault(false)) {
            toast(service.getString(R.string.voice_shortcut_commit_failed))
        }
        endSession(fade = true)
    }

    private fun stop() {
        handler.removeCallbacks(timeout)
        panel?.updateLevel(0f)
        fadePanel()
        when (client?.state) {
            IflytekAsrClient.State.Starting -> endSession(fade = true)
            IflytekAsrClient.State.Listening -> client?.stop()
            else -> Unit
        }
    }

    fun cancel() = endSession(fade = false)

    private fun endSession(fade: Boolean) {
        generation++
        target = null
        handler.removeCallbacks(timeout)
        client?.cancel()
        client = null
        if (screenReceiverRegistered) {
            runCatching { service.unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        if (fade) fadePanel() else removePanel()
        service.releaseVoiceInput(this)
    }

    private fun fadePanel() {
        val view = panel ?: return
        if (fadingPanel) return
        fadingPanel = true
        view.animate().alpha(0f).setDuration(200L).withEndAction {
            if (panel === view) removePanel()
        }.start()
    }

    private fun removePanel() {
        val view = panel ?: return
        panel = null
        fadingPanel = false
        view.animate().withEndAction(null).cancel()
        runCatching { manager?.removeViewImmediate(view) }
        manager = null
    }

    private fun toast(message: String) = Toast.makeText(service, message, Toast.LENGTH_SHORT).show()

    private fun showStatus(message: Int) {
        if (!fadingPanel) panel?.showStatus(service.getText(message))
    }

    private fun showPanel(): Boolean = runCatching {
        val imeWindow = service.window.window ?: return false
        val token = imeWindow.attributes.token ?: return false
        val ctx = imeWindow.context
        val wm = ctx.getSystemService(WindowManager::class.java)
        val bounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val metrics = wm.currentWindowMetrics
            val frame = metrics.bounds
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            Rect(frame.left + insets.left, frame.top + insets.top,
                frame.right - insets.right, frame.bottom - insets.bottom)
        } else {
            val metrics = ctx.resources.displayMetrics
            Rect(0, 0, metrics.widthPixels, metrics.heightPixels)
        }
        val width = minOf(ctx.dp(408), (bounds.width() - ctx.dp(24)).coerceAtLeast(1))
        val height = ctx.dp(58)
        val caret = service.hardwareVoiceCursor.takeIf {
            it.top.isFinite() && it.bottom.isFinite() && it.left.isFinite() &&
                it.right >= bounds.centerX() - width / 2 - ctx.dp(10) &&
                it.left <= bounds.centerX() + width / 2 + ctx.dp(10)
        }
        val content = VoiceShortcutPreviewView(ctx, width).apply {
            showStatus(ctx.getText(R.string.voice_preview_connecting))
        }
        val params = WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_INPUT_METHOD_DIALOG,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.token = token
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = voiceShortcutPreviewTop(bounds.height(), height, ctx.dp(10),
                caret?.top?.minus(bounds.top), caret?.bottom?.minus(bounds.top))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                setFitInsetsTypes(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                setFitInsetsIgnoringVisibility(true)
            }
            setTitle("KBoardHardwareVoice")
        }
        manager = wm
        wm.addView(content, params)
        panel = content
        true
    }.getOrDefault(false)
}
