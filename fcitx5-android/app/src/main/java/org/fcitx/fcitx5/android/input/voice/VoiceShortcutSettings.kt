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
    fun hintDismissed(context: Context) = prefs(context).getBoolean("hide_connection_hint", false)
    fun setHintDismissed(context: Context, dismissed: Boolean) {
        prefs(context).edit().putBoolean("hide_connection_hint", dismissed).apply()
    }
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

    fun modifierLabels(context: Context, modifiers: Int): List<String> = buildList {
        if (modifiers and VoiceShortcut.CTRL != 0) add(context.getString(R.string.voice_hint_key_ctrl))
        if (modifiers and VoiceShortcut.ALT != 0) add(context.getString(R.string.voice_hint_key_alt))
        if (modifiers and VoiceShortcut.SHIFT != 0) add(context.getString(R.string.voice_hint_key_shift))
    }

    // Some Android runtimes return only a decimal code for a named key.
    private val keyConstants by lazy {
        KeyEvent::class.java.fields.filter { it.name.startsWith("KEYCODE_") }
            .associate { it.getInt(null) to it.name.removePrefix("KEYCODE_") }
    }

    fun keyName(code: Int): String = when (code) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (code - KeyEvent.KEYCODE_A)).toString()
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (code - KeyEvent.KEYCODE_0).toString()
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F${code - KeyEvent.KEYCODE_F1 + 1}"
        else -> KeyEvent.keyCodeToString(code).let { name ->
            if (name.toIntOrNull() == null) name.removePrefix("KEYCODE_") else keyConstants[code] ?: name
        }
    }

    fun label(context: Context, shortcut: VoiceShortcut): String {
        if (shortcut.modifiers == 0) {
            when (shortcut.key) {
                VoiceShortcut.RIGHT_CTRL -> return context.getString(R.string.voice_shortcut_right_ctrl)
                VoiceShortcut.LEFT_CTRL -> return context.getString(R.string.voice_shortcut_left_ctrl)
                VoiceShortcut.RIGHT_ALT -> return context.getString(R.string.voice_shortcut_right_alt)
                VoiceShortcut.LEFT_ALT -> return context.getString(R.string.voice_shortcut_left_alt)
                VoiceShortcut.SPACE -> return context.getString(R.string.voice_hint_key_space)
            }
        }
        return (modifierLabels(context, shortcut.modifiers) + keyName(shortcut.key)).joinToString(" + ")
    }
}
