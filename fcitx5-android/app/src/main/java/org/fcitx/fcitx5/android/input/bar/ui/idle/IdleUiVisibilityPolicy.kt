package org.fcitx.fcitx5.android.input.bar.ui.idle

internal object IdleUiVisibilityPolicy {
    fun showShortcuts(requested: Boolean, transcribing: Boolean, numberRow: Boolean) =
        requested && !transcribing && !numberRow

    fun showAnimator(desktopQuietMode: Boolean, clipboard: Boolean): Boolean =
        !desktopQuietMode || clipboard
}
