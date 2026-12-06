package org.fcitx.fcitx5.android.input

import android.os.SystemClock
import android.view.MotionEvent
import android.view.Window

/** Scoped to the IME's Window.Callback. Android delivers the real gesture to the app. */
internal class FloatingImeOutsideTouchObserver(
    val original: Window.Callback,
    private val enabled: () -> Boolean,
    private val hide: () -> Unit
) : Window.Callback by original {
    private val policy = FloatingImeOutsideTouchPolicy()

    fun restartSession() = policy.start(SystemClock.uptimeMillis())
    fun stop() = policy.stop()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val close = policy.onTouch(event.actionMasked, event.eventTime, enabled())
        if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
            // This is a notification, not the app's DOWN/UP stream. Handle synchronously so
            // no delayed hide can close a newly focused editor or a replacement IME session.
            if (close) hide()
            return false
        }
        return original.dispatchTouchEvent(event)
    }
}
