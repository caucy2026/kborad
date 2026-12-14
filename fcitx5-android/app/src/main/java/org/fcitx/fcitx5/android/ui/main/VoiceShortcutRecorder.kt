package org.fcitx.fcitx5.android.ui.main

import android.content.Context
import android.util.AttributeSet
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.content.ContextCompat
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.input.voice.VoiceShortcut
import org.fcitx.fcitx5.android.input.voice.VoiceShortcutSettings

internal class ShortcutCaptureField(context: Context, attrs: AttributeSet) : AppCompatEditText(context, attrs) {
    var capture: (KeyEvent) -> Boolean = { false }

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent): Boolean =
        capture(event) || super.onKeyPreIme(keyCode, event)

    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean =
        capture(event) || super.onKeyShortcut(keyCode, event)
}

internal fun showVoiceShortcutRecorder(context: Context, onSave: (VoiceShortcut) -> Unit) {
    val builder = AlertDialog.Builder(context)
    val content = LayoutInflater.from(builder.context).inflate(R.layout.voice_shortcut_recorder, null)
    val field = content.findViewById<ShortcutCaptureField>(R.id.voice_capture_field)
    val status = content.findViewById<TextView>(R.id.voice_capture_status)
    val normalText = field.textColors
    val accent = ContextCompat.getColorStateList(field.context, R.color.voice_hint_accent)
    var selected: VoiceShortcut? = null
    val dialog = builder.setTitle(R.string.voice_shortcut_key)
        .setView(content)
        .setPositiveButton(android.R.string.ok) { _, _ -> selected?.let(onSave) }
        .setNegativeButton(android.R.string.cancel, null)
        .create()

    fun render(label: String, message: Int, valid: VoiceShortcut? = null) {
        selected = valid
        if (field.text.toString() != label) {
            field.setText(label)
            field.setSelection(label.length)
        }
        field.setTextColor(if (valid != null) accent else normalText)
        status.setText(message)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = valid != null
    }

    fun record(label: String, binding: VoiceShortcut) {
        if (binding.isValid()) render(label, R.string.voice_shortcut_captured, binding)
        else render(label, R.string.voice_shortcut_invalid)
    }

    val held = mutableSetOf<Int>()
    var modifierOnly = false
    var singleModifier: VoiceShortcut? = null
    var lastKey = KeyEvent.KEYCODE_UNKNOWN
    field.capture = capture@{ event ->
        val key = event.keyCode
        if (key == KeyEvent.KEYCODE_BACK) return@capture false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount != 0 || !held.add(key)) return@capture true
                val modifiers = VoiceShortcutSettings.modifiers(event)
                singleModifier = null
                lastKey = key
                if (KeyEvent.isModifierKey(key)) {
                    modifierOnly = held.all(KeyEvent::isModifierKey)
                    val bit = VoiceShortcut.soloModifier(key)
                    if (held.size == 1 && bit != 0 && modifiers and bit.inv() == 0) {
                        singleModifier = VoiceShortcut(key)
                    }
                    val label = held.joinToString(" + ") { VoiceShortcutSettings.label(context, VoiceShortcut(it)) }
                    render(label, if (modifierOnly) R.string.voice_shortcut_pending else R.string.voice_shortcut_invalid)
                } else {
                    modifierOnly = false
                    val binding = VoiceShortcut(key, modifiers)
                    val label = buildList {
                        addAll(VoiceShortcutSettings.modifierLabels(context, modifiers))
                        if (event.isMetaPressed) add(VoiceShortcutSettings.keyName(KeyEvent.KEYCODE_META_LEFT).substringBefore('_'))
                        if (event.isSymPressed) add(VoiceShortcutSettings.keyName(KeyEvent.KEYCODE_SYM))
                        if (event.isFunctionPressed) add(VoiceShortcutSettings.keyName(KeyEvent.KEYCODE_FUNCTION))
                        add(VoiceShortcutSettings.label(context, VoiceShortcut(key)))
                    }.joinToString(" + ")
                    record(label, binding)
                }
            }
            KeyEvent.ACTION_UP -> {
                if (!held.remove(key)) return@capture true
                if (modifierOnly) {
                    val solo = singleModifier
                    if (solo?.key == key && !event.isCanceled) record(field.text.toString(), solo)
                    else render(field.text.toString(), R.string.voice_shortcut_invalid)
                    modifierOnly = false
                    singleModifier = null
                } else if (event.isCanceled && key == lastKey) {
                    render(field.text.toString(), R.string.voice_shortcut_invalid)
                }
            }
        }
        true
    }

    field.showSoftInputOnFocus = false
    // Keep the centered text layout as wide as the field, including when it only holds the caret.
    field.setHorizontallyScrolling(false)
    dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
    dialog.setOnKeyListener { _, _, event -> field.capture(event) }
    dialog.show()
    val ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
    ok.isEnabled = false
    ok.isFocusable = false
    dialog.getButton(AlertDialog.BUTTON_NEGATIVE).isFocusable = false
    field.requestFocus()
}
