package org.fcitx.fcitx5.android.input

internal const val FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT = 70
internal const val FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT = 110

internal fun floatingWidthPx(screen: Int, range: IntRange, savedPercent: Int): Int =
    screen * (if (savedPercent == 0) range.last else savedPercent.coerceIn(range)) / 100

internal fun floatingContentHeightPx(base: Int, handle: Int, savedPercent: Int): Int {
    // Drag limits include the handle, but existing saved percentages describe content only.
    if (savedPercent == 0) {
        return (base * FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT / 100 - handle).coerceAtLeast(1)
    }
    return base * savedPercent.coerceIn(
        FLOATING_KEYBOARD_MIN_HEIGHT_PERCENT, FLOATING_KEYBOARD_MAX_HEIGHT_PERCENT
    ) / 100
}

/** Centered drag handle, equally wide resize target, then space for the right control. */
internal fun floatingWidthRange(screen: Int, handle: Int, endSpace: Int, gap: Int): IntRange {
    val needed = 3 * handle + 2 * (endSpace + gap)
    val minimum = (needed * 100 + screen - 1) / screen.coerceAtLeast(1)
    return minimum.coerceIn(40, 65)..65
}

/** Only compact the two controls when even 65% cannot fit the normal footer. */
internal fun floatingControlWidth(panel: Int, handle: Int, endSpace: Int, gap: Int) =
    ((panel - 2 * (endSpace + gap)) / 3).coerceIn(1, handle)
