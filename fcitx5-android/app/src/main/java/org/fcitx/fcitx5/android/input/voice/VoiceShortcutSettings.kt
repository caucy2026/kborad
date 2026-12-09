package org.fcitx.fcitx5.android.input.voice

import android.content.Context
import android.os.Build
import android.view.KeyEvent
import org.fcitx.fcitx5.android.R

internal object VoiceShortcutSettings {
    private fun prefs(context: Context) = (if (Build.VERSION.SDK_INT >= 24)
        context.createDeviceProtectedStorageContext() else context)
        .getSharedPreferences("kboard_voice_shortcut", Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean("enabled", true)
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("enabled", enabled).apply()
    }
    fun read(context: Context) = VoiceShortcut.decode(prefs(context).getString("key", null))
        ?: VoiceShortcut.DEFAULT
    fun save(context: Context, shortcut: VoiceShortcut) {
        require(shortcut.isValid())
        prefs(context).edit().putString("key", shortcut.encode()).apply()
    }

    fun modifiers(event: KeyEvent): Int =
        (if (event.isCtrlPressed) VoiceShortcut.CTRL else 0) or
        (if (event.isAltPressed) VoiceShortcut.ALT else 0) or
        (if (event.isShiftPressed) VoiceShortcut.SHIFT else 0) or
        (if (event.isMetaPressed || event.isSymPressed || event.isFunctionPressed) 8 else 0)

    fun label(context: Context, shortcut: VoiceShortcut): String {
        if (shortcut.modifiers == 0) {
            if (shortcut.key == VoiceShortcut.RIGHT_CTRL) return context.getString(R.string.voice_shortcut_right_ctrl)
            if (shortcut.key == VoiceShortcut.LEFT_CTRL) return context.getString(R.string.voice_shortcut_left_ctrl)
        }
        return buildList {
            if (shortcut.modifiers and VoiceShortcut.CTRL != 0) add("Ctrl")
            if (shortcut.modifiers and VoiceShortcut.ALT != 0) add("Alt")
            if (shortcut.modifiers and VoiceShortcut.SHIFT != 0) add("Shift")
            add(KeyEvent.keyCodeToString(shortcut.key).removePrefix("KEYCODE_"))
        }.joinToString(" + ")
    }
}
