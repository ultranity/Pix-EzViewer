package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewGroup
import kotlin.math.ceil

/**
 * Shows its only child laid out at the child's own `layout_width`, scaled down to this view's width.
 * The height follows the scaled child, so the whole child stays visible whatever its natural height is.
 * The child is a picture only: touches go to the parent.
 */
internal class ScaledPreviewFrame(
    context: Context,
    attrs: AttributeSet? = null,
) : ViewGroup(context, attrs) {
    private var scale = 1f

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        val child = getChildAt(0)
        child.measure(
            MeasureSpec.makeMeasureSpec(child.layoutParams.width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        val width = MeasureSpec.getSize(widthMeasureSpec)
        scale = (width - paddingLeft - paddingRight).toFloat() / child.measuredWidth
        setMeasuredDimension(width, paddingTop + paddingBottom + ceil(child.measuredHeight * scale).toInt())
    }

    override fun onLayout(
        changed: Boolean,
        l: Int,
        t: Int,
        r: Int,
        b: Int,
    ) {
        val child = getChildAt(0)
        child.layout(paddingLeft, paddingTop, paddingLeft + child.measuredWidth, paddingTop + child.measuredHeight)
        child.pivotX = 0f
        child.pivotY = 0f
        child.scaleX = scale
        child.scaleY = scale
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true

    override fun shouldDelayChildPressedState() = false
}
