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

        fun startupMode(value: String?, savedBootCount: Int, currentBootCount: Int): KeyboardPresentationMode =
            if (currentBootCount >= 0 && currentBootCount != savedBootCount) Floating else decode(value)
    }
}
