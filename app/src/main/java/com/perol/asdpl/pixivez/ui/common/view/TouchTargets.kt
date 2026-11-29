package com.perol.asdpl.pixivez.ui.common.view

import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo.TouchDelegateInfo
import androidx.annotation.RequiresApi

/** A rectangle in a parent's coordinates. */
internal data class TouchBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

/**
 * Grows each box to at least [size] × [size] around its centre, inside [limit]. Where two grown boxes would overlap,
 * they meet halfway between the original boxes instead, so every touch belongs to exactly one target.
 */
internal fun expandTouchTargets(
    boxes: List<TouchBox>,
    size: Int,
    limit: TouchBox,
): List<TouchBox> {
    val grown =
        boxes
            .map { box ->
                val (left, right) = grow(box.left, box.right, size, limit.left, limit.right)
                val (top, bottom) = grow(box.top, box.bottom, size, limit.top, limit.bottom)
                TouchBox(left, top, right, bottom)
            }.toMutableList()
    for (i in boxes.indices) {
        for (j in i + 1 until boxes.size) {
            val a = grown[i]
            val b = grown[j]
            if (a.left >= b.right || b.left >= a.right || a.top >= b.bottom || b.top >= a.bottom) continue
            val first = boxes[i]
            val second = boxes[j]
            when {
                first.bottom <= second.top -> {
                    val middle = (first.bottom + second.top) / 2
                    grown[i] = a.copy(bottom = minOf(a.bottom, middle))
                    grown[j] = b.copy(top = maxOf(b.top, middle))
                }
                second.bottom <= first.top -> {
                    val middle = (second.bottom + first.top) / 2
                    grown[j] = b.copy(bottom = minOf(b.bottom, middle))
                    grown[i] = a.copy(top = maxOf(a.top, middle))
                }
                first.right <= second.left -> {
                    val middle = (first.right + second.left) / 2
                    grown[i] = a.copy(right = minOf(a.right, middle))
                    grown[j] = b.copy(left = maxOf(b.left, middle))
                }
                second.right <= first.left -> {
                    val middle = (second.right + first.left) / 2
                    grown[j] = b.copy(right = minOf(b.right, middle))
                    grown[i] = a.copy(left = maxOf(a.left, middle))
                }
            }
        }
    }
    return grown
}

private fun grow(
    start: Int,
    end: Int,
    size: Int,
    min: Int,
    max: Int,
): Pair<Int, Int> {
    if (end - start >= size) return start to end
    var from = start - (size - (end - start)) / 2
    var to = from + size
    if (from < min) {
        from = min
        to = min + size
    }
    if (to > max) {
        to = max
        from = maxOf(min, max - size)
    }
    return from to to
}

/**
 * Lets one parent extend the touch areas of several children; the platform delegate handles a single child only.
 * The areas must not overlap ([expandTouchTargets]).
 */
internal class MultiTouchDelegate(
    host: View,
    private val targets: List<Pair<Rect, View>>,
) : TouchDelegate(Rect(), host) {
    private val delegates = targets.map { (bounds, view) -> TouchDelegate(bounds, view) }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        var handled = false
        // Each delegate only follows a gesture that started inside its own area.
        for (delegate in delegates) handled = delegate.onTouchEvent(event) || handled
        return handled
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onTouchExplorationHoverEvent(event: MotionEvent): Boolean {
        var handled = false
        for (delegate in delegates) handled = delegate.onTouchExplorationHoverEvent(event) || handled
        return handled
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun getTouchDelegateInfo(): TouchDelegateInfo =
        TouchDelegateInfo(
            targets.associate { (bounds, view) ->
                Region(bounds) to view
            },
        )
}
