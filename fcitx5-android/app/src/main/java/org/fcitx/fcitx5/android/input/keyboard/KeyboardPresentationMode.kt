package org.fcitx.fcitx5.android.input.keyboard

enum class KeyboardPresentationMode(val persistedValue: String, val layoutName: String) {
    Normal("normal", TextKeyboard.Name),
    Floating("floating", TextKeyboard.FloatingName),
    Minimal("minimal", MinimalKeyboard.Name),
    Desktop("desktop", DesktopKeyboard.Name);

    companion object {
        fun decode(value: String?): KeyboardPresentationMode =
            entries.firstOrNull { it.persistedValue == value && it != Desktop } ?: Normal

        fun decodePrevious(value: String?): KeyboardPresentationMode =
            decode(value).takeUnless { it == Minimal } ?: Normal

        fun startupMode(value: String?, savedBoot: Int, currentBoot: Int): KeyboardPresentationMode =
            if (currentBoot >= 0 && savedBoot != currentBoot) Normal else decode(value)

        fun resolveLayout(requested: String, floating: Boolean): String = when (requested) {
            DesktopKeyboard.Name -> TextKeyboard.Name
            TextKeyboard.Name -> if (floating) TextKeyboard.FloatingName else TextKeyboard.Name
            else -> requested
        }
    }
}
