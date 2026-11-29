/*
 * Copyright 2019 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.perol.asdpl.pixivez.ui.common.view

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import androidx.viewpager2.widget.ViewPager2
import androidx.viewpager2.widget.ViewPager2.ORIENTATION_HORIZONTAL
import kotlin.math.absoluteValue
import kotlin.math.sign

/**
 * Gives a same-direction scrollable child priority inside a [ViewPager2].
 * The scrollable child must be this host's only child.
 */
class NestedScrollableHost : FrameLayout {
    constructor(context: Context) : super(context)

    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var initialX = 0f
    private var initialY = 0f

    private val parentViewPager: ViewPager2?
        get() {
            var current = parent as? View
            while (current != null && current !is ViewPager2) {
                current = current.parent as? View
            }
            return current as? ViewPager2
        }

    private val child: View?
        get() = getChildAt(0)

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        handleInterceptTouchEvent(event)
        return super.onInterceptTouchEvent(event)
    }

    private fun canChildScroll(
        orientation: Int,
        delta: Float,
    ): Boolean {
        val direction = -delta.sign.toInt()
        return when (orientation) {
            ViewPager2.ORIENTATION_HORIZONTAL -> child?.canScrollHorizontally(direction) ?: false
            ViewPager2.ORIENTATION_VERTICAL -> child?.canScrollVertically(direction) ?: false
            else -> throw IllegalArgumentException("Unknown ViewPager2 orientation: $orientation")
        }
    }

    private fun handleInterceptTouchEvent(event: MotionEvent) {
        val orientation = parentViewPager?.orientation ?: return
        if (!canChildScroll(orientation, -1f) && !canChildScroll(orientation, 1f)) return

        if (event.action == MotionEvent.ACTION_DOWN) {
            initialX = event.x
            initialY = event.y
            parent.requestDisallowInterceptTouchEvent(true)
        } else if (event.action == MotionEvent.ACTION_MOVE) {
            val deltaX = event.x - initialX
            val deltaY = event.y - initialY
            val isPagerHorizontal = orientation == ORIENTATION_HORIZONTAL
            val scaledDeltaX = deltaX.absoluteValue * if (isPagerHorizontal) 0.5f else 1f
            val scaledDeltaY = deltaY.absoluteValue * if (isPagerHorizontal) 1f else 0.5f

            if (scaledDeltaX > touchSlop || scaledDeltaY > touchSlop) {
                if (isPagerHorizontal == (scaledDeltaY > scaledDeltaX)) {
                    parent.requestDisallowInterceptTouchEvent(false)
                } else {
                    parent.requestDisallowInterceptTouchEvent(
                        canChildScroll(orientation, if (isPagerHorizontal) deltaX else deltaY),
                    )
                }
            }
        }
    }
}
