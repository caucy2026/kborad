package org.fcitx.fcitx5.android.ui.main

import android.view.KeyEvent
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.voice.VoiceShortcut
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutSettings
import splitties.dimensions.dp

internal fun PreferenceScreen.addVoiceShortcutPreferences() {
    val ctx = context
    val category = PreferenceCategory(ctx).apply {
        setTitle(R.string.voice_shortcut_title)
        isIconSpaceReserved = false
    }
    addPreference(category)
    val enabled = SwitchPreferenceCompat(ctx).apply {
        isIconSpaceReserved = false
        isPersistent = false
        setTitle(R.string.voice_shortcut_enabled)
        isChecked = VoiceShortcutSettings.enabled(ctx)
    }
    val shortcut = Preference(ctx).apply {
        isIconSpaceReserved = false
        setTitle(R.string.voice_shortcut_key)
        isEnabled = enabled.isChecked
    }
    fun refresh() {
        shortcut.summary = ctx.getString(R.string.voice_shortcut_summary,
            VoiceShortcutSettings.label(ctx, VoiceShortcutSettings.read(ctx)))
    }
    enabled.setOnPreferenceChangeListener { _, value ->
        VoiceShortcutSettings.setEnabled(ctx, value as Boolean)
        shortcut.isEnabled = value
        true
    }
    shortcut.setOnPreferenceClickListener {
        var selected: VoiceShortcut? = null
        var ctrlCandidate: Int? = null
        val held = mutableSetOf<Int>()
        val hint = TextView(ctx).apply {
            setText(R.string.voice_shortcut_capture_help)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            textSize = 16f
        }
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.voice_shortcut_key).setView(hint)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                selected?.let { VoiceShortcutSettings.save(ctx, it) }
                refresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        fun capture(candidate: VoiceShortcut) {
            selected = candidate.takeIf { it.isValid() }
            hint.text = selected?.let {
                ctx.getString(R.string.voice_shortcut_captured, VoiceShortcutSettings.label(ctx, it))
            } ?: ctx.getString(R.string.voice_shortcut_invalid)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = selected != null
        }
        dialog.setOnKeyListener { _, code, event ->
            if (code == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                val empty = held.isEmpty()
                held.add(code)
                ctrlCandidate = null
                val modifiers = VoiceShortcutSettings.modifiers(event)
                if (code == VoiceShortcut.LEFT_CTRL || code == VoiceShortcut.RIGHT_CTRL) {
                    if (empty && modifiers and VoiceShortcut.CTRL.inv() == 0) ctrlCandidate = code
                } else if (!KeyEvent.isModifierKey(code)) {
                    capture(VoiceShortcut(code, modifiers))
                }
            } else if (event.action == KeyEvent.ACTION_UP) {
                held.remove(code)
                if (ctrlCandidate == code && !event.isCanceled) capture(VoiceShortcut(code))
                if (ctrlCandidate == code) ctrlCandidate = null
            }
            // The recorder never forwards typed characters or starts voice recognition.
            true
        }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
        true
    }
    category.addPreference(enabled)
    category.addPreference(shortcut)
    category.addPreference(Preference(ctx).apply {
        isIconSpaceReserved = false
        setTitle(R.string.voice_shortcut_reset)
        setOnPreferenceClickListener {
            VoiceShortcutSettings.save(ctx, VoiceShortcut.DEFAULT)
            refresh()
            true
        }
    })
    refresh()
}
