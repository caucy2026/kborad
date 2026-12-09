package org.fcitx.fcitx5.android.input.voice

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputConnection
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.FcitxInputMethodService

/** Service-owned voice session: works without showing/creating the soft keyboard view. */
internal class HardwareVoiceController(private val service: FcitxInputMethodService) {
    private val handler = Handler(Looper.getMainLooper())
    private var client: IflytekAsrClient? = null
    private var target: InputConnection? = null
    private var generation = 0
    private var permissionPromptAt = -5000L
    private var panel: View? = null
    private var manager: WindowManager? = null
    private var status: TextView? = null
    private var transcript: TextView? = null
    private var wave: VoiceShortcutWaveView? = null
    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { cancel() }
    }
    private val timeout = Runnable { stop() }
    val active: Boolean get() = target != null

    fun start() {
        // A new deliberate hold supersedes a previous pending final result.
        if (active) cancel()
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
            ContextCompat.registerReceiver(service, screenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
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
                        IflytekAsrClient.State.Starting -> status?.setText(R.string.voice_shortcut_connecting)
                        IflytekAsrClient.State.Listening -> {
                            status?.setText(R.string.voice_shortcut_listening)
                            wave?.listening = true
                            handler.removeCallbacks(timeout)
                            handler.postDelayed(timeout, 60_000)
                        }
                        IflytekAsrClient.State.Finishing -> {
                            status?.setText(R.string.voice_input_calibrating)
                            wave?.listening = false
                        }
                        IflytekAsrClient.State.Idle -> Unit // final/error owns cleanup
                    }
                }
            },
            onFinal = { text ->
                if (valid(session, connection)) {
                    // Target/session rechecked immediately before the only editor write.
                    if (text.isNotBlank()) {
                        val committed = runCatching { connection.commitText(text, 1) }.getOrDefault(false)
                        if (!committed) toast(service.getString(R.string.voice_shortcut_commit_failed))
                    }
                    cancel()
                }
            },
            onError = { error ->
                if (valid(session, connection)) {
                    cancel()
                    toast(VoiceInputChecks.error(service, error))
                }
            },
            onPartial = { text ->
                if (valid(session, connection)) transcript?.text = text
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

    private fun stop() {
        handler.removeCallbacks(timeout)
        wave?.listening = false
        when (client?.state) {
            IflytekAsrClient.State.Starting -> cancel()
            IflytekAsrClient.State.Listening -> {
                status?.setText(R.string.voice_input_calibrating)
                client?.stop()
            }
            else -> Unit
        }
    }

    fun cancel() {
        generation++
        target = null
        handler.removeCallbacks(timeout)
        client?.cancel()
        client = null
        if (screenReceiverRegistered) {
            runCatching { service.unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        wave?.listening = false
        panel?.let { view -> runCatching { manager?.removeViewImmediate(view) } }
        panel = null
        manager = null
        status = null
        transcript = null
        wave = null
        service.releaseVoiceInput(this)
    }

    private fun toast(message: String) = Toast.makeText(service, message, Toast.LENGTH_SHORT).show()

    private fun showPanel(): Boolean = runCatching {
        val imeWindow = service.window.window ?: return false
        val token = imeWindow.attributes.token ?: return false
        val ctx = imeWindow.context
        val density = ctx.resources.displayMetrics.density
        fun dp(value: Int) = (value * density + 0.5f).toInt()
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(6))
            background = GradientDrawable().apply {
                setColor(Color.rgb(245, 249, 255))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), Color.rgb(44, 119, 210))
            }
            elevation = dp(6).toFloat()
        }
        status = TextView(ctx).apply {
            setText(R.string.voice_shortcut_connecting)
            setTextColor(Color.rgb(20, 70, 130))
            textSize = 16f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }.also { content.addView(it) }
        wave = VoiceShortcutWaveView(ctx).also {
            content.addView(it, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)))
        }
        transcript = TextView(ctx).apply {
            setTextColor(Color.DKGRAY)
            textSize = 16f
            minLines = 1
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }.also { content.addView(it) }
        content.addView(LinearLayout(ctx).apply {
            gravity = Gravity.END
            addView(Button(ctx).apply {
                setText(android.R.string.cancel)
                isFocusable = false
                setOnClickListener { cancel() }
            })
        })
        val wm = ctx.getSystemService(WindowManager::class.java)
        val params = WindowManager.LayoutParams(
            minOf(dp(360), ctx.resources.displayMetrics.widthPixels - dp(32)),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_INPUT_METHOD_DIALOG,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        ).apply {
            this.token = token
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(64)
            setTitle("KBoardHardwareVoice")
        }
        manager = wm
        wm.addView(content, params)
        panel = content
        true
    }.getOrDefault(false)
}
