package org.fcitx.fcitx5.android.input.keyboard

enum class KeyboardPresentationMode(val persistedValue: String, val layoutName: String) {
    Normal("normal", TextKeyboard.Name),
    Floating("floating", TextKeyboard.FloatingName),
    Minimal("minimal", MinimalKeyboard.Name),
    Desktop("desktop", DesktopKeyboard.Name);

    companion object {
        fun decode(value: String?): KeyboardPresentationMode =
            if (value == Minimal.persistedValue) Minimal else Floating

        fun decodePrevious(value: String?): KeyboardPresentationMode =
            decode(value).takeUnless { it == Minimal } ?: Floating

        fun startupMode(value: String?, savedBoot: Int, currentBoot: Int): KeyboardPresentationMode =
            if (currentBoot >= 0 && savedBoot != currentBoot) Floating else decode(value)
    }
}
