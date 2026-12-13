package org.fcitx.fcitx5.android.input

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import org.fcitx.fcitx5.android.input.bar.ui.ToolButton
import org.fcitx.fcitx5.android.input.keyboard.KeyView

/** Use full Android hit rectangles, NOT the smaller painted key caps. */
internal object KeyboardDragHitTest {
    fun contains(view: View, rawX: Float, rawY: Float): Boolean {
        if (!view.isShown || view.alpha <= 0f) return false
        val visible = Rect()
        if (!view.getLocalVisibleRect(visible)) return false
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        // getLocalVisibleRect includes the view's own scroll; its screen origin does not.
        visible.offset(location[0] - view.scrollX, location[1] - view.scrollY)
        return rawX >= visible.left && rawX < visible.right &&
            rawY >= visible.top && rawY < visible.bottom
    }

    fun hasInteractiveTarget(root: View, rawX: Float, rawY: Float, ignored: Set<View>): Boolean {
        if (root in ignored || !contains(root, rawX, rawY)) return false
        // Disabled keys still own their space. Protect expanded edge keys and their padding.
        if (root is KeyView || root is ToolButton) return true
        if (root is ViewGroup) {
            for (i in root.childCount - 1 downTo 0) {
                if (hasInteractiveTarget(root.getChildAt(i), rawX, rawY, ignored)) return true
            }
        }
        return root.isClickable || root.isLongClickable || root.isScrollContainer
    }
}
