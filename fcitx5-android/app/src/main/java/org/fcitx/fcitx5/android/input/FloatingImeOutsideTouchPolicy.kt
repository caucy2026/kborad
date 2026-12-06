package org.fcitx.fcitx5.android.input

import android.view.MotionEvent

/** Owns only the current IME touch session; never schedules or injects events. */
internal class FloatingImeOutsideTouchPolicy {
    private var active = false
    private var startedAt = 0L
    private var insideGesture = false

    fun start(now: Long) {
        active = true
        startedAt = now
        insideGesture = false
    }

    fun stop() {
        active = false
        insideGesture = false
    }

    fun onTouch(action: Int, eventTime: Long, enabled: Boolean): Boolean {
        if (!active || eventTime < startedAt) return false
        when (action) {
            MotionEvent.ACTION_DOWN -> insideGesture = true
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> insideGesture = false
            // Millisecond timestamps cannot order an old notification and a new editor
            // started in the same tick. Keep the new editor rather than dismissing it.
            MotionEvent.ACTION_OUTSIDE -> return eventTime > startedAt && enabled && !insideGesture
        }
        return false
    }
}
