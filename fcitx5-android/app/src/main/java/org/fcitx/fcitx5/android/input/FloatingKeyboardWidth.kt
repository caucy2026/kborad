package org.fcitx.fcitx5.android.input

/** Centered drag handle, equally wide resize target, then space for the right control. */
internal fun floatingWidthRange(screen: Int, handle: Int, endSpace: Int, gap: Int): IntRange {
    val needed = 3 * handle + 2 * (endSpace + gap)
    val minimum = (needed * 100 + screen - 1) / screen.coerceAtLeast(1)
    return minimum.coerceIn(40, 65)..65
}

/** Only compact the two controls when even 65% cannot fit the normal footer. */
internal fun floatingControlWidth(panel: Int, handle: Int, endSpace: Int, gap: Int) =
    ((panel - 2 * (endSpace + gap)) / 3).coerceIn(1, handle)
