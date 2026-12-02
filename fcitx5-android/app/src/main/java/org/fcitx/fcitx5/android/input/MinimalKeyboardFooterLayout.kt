package org.fcitx.fcitx5.android.input

internal data class MinimalKeyboardFooterLayout(
    val panelHeight: Int,
    val handleBottomMargin: Int,
    val safeMaxTranslationY: Float
) {
    companion object {
        fun calculate(contentHeight: Int, handleHeight: Int, navigationInset: Int, overlay: Boolean): MinimalKeyboardFooterLayout {
            val navigation = navigationInset.coerceAtLeast(0)
            // Ordinary IME already has a navigation-sized blank band. Reuse it for the footer
            // and keep the whole floating panel above SystemUI. Overlay owns real controls in
            // that band, so it needs a separate footer immediately above those controls.
            val bottomGap = if (overlay) navigation + handleHeight else maxOf(navigation, handleHeight)
            return MinimalKeyboardFooterLayout(
                contentHeight + bottomGap,
                bottomGap - handleHeight,
                if (overlay || navigation == 0) 0f else -navigation.toFloat()
            )
        }
    }
}
