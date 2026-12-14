package org.fcitx.fcitx5.android.input

internal object LaptopCandidatePolicy {
    fun showContent(laptop: Boolean, editor: Boolean, physical: Boolean, allowed: Boolean, hasContent: Boolean): Boolean =
        editor && physical && allowed && hasContent
    fun showBadge(laptop: Boolean, editorActive: Boolean, voiceActive: Boolean): Boolean =
        laptop && editorActive && !voiceActive
    fun position(x: Float, bottom: Float, top: Float, width: Float, height: Float,
                 parentWidth: Float, parentHeight: Float, bottomInset: Float): Pair<Float, Float> {
        val limit = (parentHeight - bottomInset).coerceAtLeast(0f)
        val y = if (bottom + height > limit && top > limit - bottom) top - height else bottom
        return Pair(x.coerceIn(0f, (parentWidth - width).coerceAtLeast(0f)),
            y.coerceIn(0f, (limit - height).coerceAtLeast(0f)))
    }
}
