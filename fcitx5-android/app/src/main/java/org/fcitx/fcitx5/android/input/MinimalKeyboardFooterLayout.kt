package org.fcitx.fcitx5.android.input

/** Decoration reuses the original footer; neither the panel nor its keys grow. */
internal data class MinimalKeyboardFooterLayout(val panelHeight: Int, val handleHeight: Int) {
    companion object {
        /** Translation limit in screen coordinates; existing content insets must not be counted twice. */
        fun bottomTranslationLimit(hostBottom: Int, contentBottom: Int, systemBottomInset: Int): Float =
            (hostBottom - systemBottomInset.coerceAtLeast(0) - contentBottom)
                .coerceAtMost(0).toFloat()

        /** Lower only the decoration, stopping above any real system/overlay gesture strip. */
        fun handleTranslation(navigation: Int, systemOverlap: Int, gestureClearance: Int): Int =
            (navigation.coerceAtLeast(0) - maxOf(0, systemOverlap, gestureClearance))
                .coerceAtLeast(0)

        fun calculate(content: Int, iconBand: Int, navigation: Int): MinimalKeyboardFooterLayout {
            val navigationHeight = navigation.coerceAtLeast(0)
            return MinimalKeyboardFooterLayout(content + navigationHeight, iconBand)
        }
    }
}
