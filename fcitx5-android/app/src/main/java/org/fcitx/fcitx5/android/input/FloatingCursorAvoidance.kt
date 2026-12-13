package org.fcitx.fcitx5.android.input

import kotlin.math.hypot

internal data class FloatBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val valid get() = left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            right > left && bottom > top
}
internal data class FloatPosition(val x: Float, val y: Float)

internal fun shouldAvoidOnStart(wasVisible: Boolean, restarting: Boolean) = !wasVisible || !restarting

internal fun commitFloatingDrag(temporary: Boolean, released: Boolean, moved: Boolean) =
    !temporary || (released && moved)

internal fun cursorProtection(
    editor: Int?, ime: Int?, visible: Boolean, x0: Float, y0: Float, x1: Float, y1: Float,
    padX: Int, padY: Int
): FloatBox? {
    if (!visible || editor == null || editor < 0 || editor != ime || y1 <= y0) return null
    return FloatBox(minOf(x0, x1) - padX, y0 - padY, maxOf(x0, x1) + padX, y1 + padY)
        .takeIf { it.valid }
}

/** Compare edge-aligned positions, including the clipped corners when no side fits. */
internal fun floatingPosition(
    width: Int, height: Int, panel: FloatBox, safe: FloatBox, tie: Float,
    localMarkerCenter: FloatPosition? = null
): FloatPosition {
    val origin = FloatPosition(panel.left, panel.top)
    val w = panel.right - panel.left
    val h = panel.bottom - panel.top
    if (!panel.valid || !safe.valid || width <= 0 || height <= 0) return origin

    fun overlap(p: FloatPosition): Float {
        val dx = minOf(p.x + w, safe.right) - maxOf(p.x, safe.left)
        val dy = minOf(p.y + h, safe.bottom) - maxOf(p.y, safe.top)
        return dx.coerceAtLeast(0f) * dy.coerceAtLeast(0f)
    }
    val initial = overlap(origin)
    if (initial == 0f) {
        // Android 12 TextView can count a View translation twice: its own matrix plus
        // getLocationOnScreen(). The IME sees only their sum. For a view positioned by
        // translation from the content origin, halve the offset, NOT the local caret.
        val local = localMarkerCenter ?: return origin
        val dx = ((safe.left + safe.right) / 2 - local.x) / 2
        val dy = ((safe.top + safe.bottom) / 2 - local.y) / 2
        if (dx < 0 || dy < 0 || local.x + dx !in panel.left..panel.right ||
            local.y + dy !in panel.top..panel.bottom) return origin
        val estimate = FloatBox(safe.left - dx, safe.top - dy, safe.right - dx, safe.bottom - dy)
        // No secondary hypothesis on this call. Never trade away the reported caret.
        val candidate = floatingPosition(width, height, panel, estimate, tie)
        return if (overlap(candidate) == 0f) candidate else origin
    }
    val xs = if (w > width) listOf(origin.x)
        else listOf(origin.x, safe.left - w, safe.right).map { it.coerceIn(0f, width - w) }
    val ys = if (h > height) listOf(origin.y)
        else listOf(origin.y, safe.top - h, safe.bottom).map { it.coerceIn(0f, height - h) }
    val options = xs.flatMap { x -> ys.map { y -> FloatPosition(x, y) } }
    val least = options.minOf(::overlap)
    if (least >= initial) return origin
    val best = options.filter { overlap(it) == least }
    fun distance(p: FloatPosition) = hypot(p.x - origin.x, p.y - origin.y)
    val nearest = best.minBy(::distance)
    val vertical = best.filter { it.x == origin.x }.minByOrNull(::distance)
    return vertical?.takeIf { distance(it) <= distance(nearest) + tie } ?: nearest
}

internal class FloatingCursorRequest(
    private val start: Long, val editorDisplay: Int = 0, private val selection: Int = 0
) {
    // CursorAnchorInfo has no request ID. Reject stale callbacks with a different caret.
    fun matches(start: Int, end: Int) = start >= 0 && start == end && start == selection
    private var pending = true
    fun consume(now: Long): Boolean {
        val accepted = pending && now - start in 0L..200L
        cancel()
        return accepted
    }
    fun cancel() { pending = false }
}
