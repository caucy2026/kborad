package org.fcitx.fcitx5.android.input.voice

import android.app.Dialog
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.TextView
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.overlay.KBoardOverlaySession
import org.fcitx.fcitx5.android.utils.AppUtil
import splitties.dimensions.dp
import timber.log.Timber

/** Shared across the IME instances that Android creates when the editor moves between displays. */
internal class VoiceHintConnection {
    private var shownFor = emptySet<Int>()
    fun update(ids: Set<Int>) {
        shownFor = if (ids.any { it in shownFor }) ids else emptySet()
    }
    fun pending(ids: Set<Int>) = ids.isNotEmpty() && shownFor.isEmpty()
    fun shown(ids: Set<Int>) { shownFor = ids }
}

internal class VoiceShortcutHint(private val ime: InputMethodService) : View.OnAttachStateChangeListener {
    private val parent = ime.window.window!!.decorView
    private var keyboards = emptySet<Int>()
    private var dialog: Dialog? = null
    private var inputVisible = false
    private var dreaming = false
    private val handler = Handler(Looper.getMainLooper())
    private val show = Runnable { showIfReady() }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_DREAMING_STARTED -> {
                    dreaming = true
                    hide()
                }
                Intent.ACTION_DREAMING_STOPPED -> {
                    dreaming = false
                    refresh()
                }
                Intent.ACTION_SCREEN_OFF -> hide()
                Intent.ACTION_USER_PRESENT -> refresh()
            }
        }
    }

    init {
        parent.addOnAttachStateChangeListener(this)
        // All four actions are protected system broadcasts.
        ime.registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DREAMING_STARTED)
            addAction(Intent.ACTION_DREAMING_STOPPED)
        })
    }

    override fun onViewAttachedToWindow(view: View) = refresh()
    override fun onViewDetachedFromWindow(view: View) = hide()

    fun keyboardsChanged(ids: Set<Int>) {
        keyboards = ids
        connection.update(ids)
        if (ids.isEmpty()) hide() else refresh()
    }

    fun inputVisibilityChanged(visible: Boolean) {
        inputVisible = visible
        if (visible) refresh() else hide()
    }

    fun onShortcutTriggered() {
        connection.shown(keyboards)
        hide()
    }

    private fun hide() {
        handler.removeCallbacks(show)
        dialog?.dismiss()
    }

    fun refresh() {
        handler.removeCallbacks(show)
        if (inputVisible && !dreaming && connection.pending(keyboards)) handler.post(show)
    }

    private fun showIfReady() {
        if (!connection.pending(keyboards) || dialog != null || !VoiceShortcutSettings.enabled(ime) ||
            VoiceShortcutSettings.hintDismissed(ime) || KBoardOverlaySession.isPhysicalOverlayActive ||
            ime.getSystemService(PowerManager::class.java)?.isInteractive != true ||
            ime.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) return
        if (!parent.isShown || parent.display?.displayId == KBoardOverlaySession.virtualDisplayId) return
        val token = parent.windowToken ?: return
        val ctx = parent.context
        val shortcut = VoiceShortcutSettings.read(ime)
        val label = VoiceShortcutSettings.label(ctx, shortcut)
        val dark = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val hint = Dialog(ctx, R.style.Theme_VoiceShortcutHint)
        hint.setTitle(R.string.voice_hint_title)
        val content = hint.layoutInflater.inflate(R.layout.voice_shortcut_hint, null)
        content.findViewById<FrameLayout>(R.id.voice_hint_illustration).addView(
            VoiceShortcutGestureView(hint.context, label, shortcut, dark))
        content.findViewById<TextView>(R.id.voice_hint_instructions).text =
            if (shortcut == VoiceShortcut.DEFAULT) ctx.getString(R.string.voice_hint_message_right_ctrl)
            else ctx.getString(R.string.voice_hint_message, label)
        content.findViewById<CheckBox>(R.id.voice_hint_opt_out).setOnCheckedChangeListener { _, checked ->
            VoiceShortcutSettings.setHintDismissed(ime, checked)
        }
        content.findViewById<Button>(R.id.voice_hint_configure).setOnClickListener {
            hint.dismiss()
            AppUtil.launchMainToVoiceShortcut(ctx)
        }
        content.findViewById<Button>(R.id.voice_hint_confirm).setOnClickListener { hint.dismiss() }
        hint.setContentView(content)
        hint.setCanceledOnTouchOutside(true)
        hint.window?.apply {
            decorView.clipToOutline = true
            setType(WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG)
            attributes = attributes.apply { this.token = token }
            // Keep physical key events with the editor while the guide remains touchable.
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH)
        }
        hint.setOnDismissListener { if (dialog === hint) dialog = null }
        try {
            hint.show()
        } catch (e: WindowManager.BadTokenException) {
            Timber.d(e, "Shortcut hint deferred until IME attachment")
            return
        } catch (e: WindowManager.InvalidDisplayException) {
            Timber.d(e, "Shortcut hint display retired")
            return
        }
        dialog = hint
        connection.shown(keyboards)
        val width = (ctx.resources.displayMetrics.widthPixels - ctx.dp(24)).coerceIn(1, ctx.dp(420))
        hint.window?.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT)
    }

    fun close() {
        parent.removeOnAttachStateChangeListener(this)
        handler.removeCallbacks(show)
        ime.unregisterReceiver(screen)
        dialog?.dismiss()
        dialog = null
    }

    private companion object { val connection = VoiceHintConnection() }
}
