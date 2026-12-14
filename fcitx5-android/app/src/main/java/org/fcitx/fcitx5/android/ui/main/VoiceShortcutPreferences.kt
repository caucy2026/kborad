package org.fcitx.fcitx5.android.ui.main

import android.content.Context
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceScreen
import androidx.preference.SwitchPreferenceCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.voice.VoiceShortcut
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutSettings

internal class VoiceShortcutPreference(context: Context) : Preference(context) {
    init {
        isIconSpaceReserved = false
        setTitle(R.string.voice_shortcut_key)
        refreshSummary()
    }

    override fun onClick() = openRecorder()

    fun openRecorder() {
        if (!isEnabled) return
        showVoiceShortcutRecorder(context) { binding ->
            VoiceShortcutSettings.save(context, binding)
            refreshSummary()
        }
    }

    fun refreshSummary() {
        summary = context.getString(R.string.voice_shortcut_summary,
            VoiceShortcutSettings.label(context, VoiceShortcutSettings.read(context)))
    }
}

internal fun PreferenceScreen.addVoiceShortcutPreferences(): VoiceShortcutPreference {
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
    val shortcut = VoiceShortcutPreference(ctx).apply {
        isEnabled = enabled.isChecked
    }
    enabled.setOnPreferenceChangeListener { _, value ->
        VoiceShortcutSettings.setEnabled(ctx, value as Boolean)
        shortcut.isEnabled = value
        true
    }
    category.addPreference(enabled)
    category.addPreference(shortcut)
    category.addPreference(Preference(ctx).apply {
        isIconSpaceReserved = false
        setTitle(R.string.voice_shortcut_reset)
        setOnPreferenceClickListener {
            VoiceShortcutSettings.save(ctx, VoiceShortcut.DEFAULT)
            shortcut.refreshSummary()
            true
        }
    })
    return shortcut
}
