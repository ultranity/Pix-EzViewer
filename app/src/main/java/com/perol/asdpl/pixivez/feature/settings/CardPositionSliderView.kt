package com.perol.asdpl.pixivez.feature.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import com.google.android.material.slider.Slider
import com.perol.asdpl.pixivez.ui.common.dp
import com.google.android.material.R as MaterialR

internal class CardPositionSliderView(
    context: Context,
    attrs: AttributeSet,
) : Slider(context, attrs) {
    private val markColor = MaterialColors.getColor(this, MaterialR.attr.colorOnSurfaceVariant)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (trackWidth <= 0) return
        val start = trackSidePadding.toFloat()
        val end = start + trackWidth
        val centerY = height / 2f

        fun x(percent: Float) = start + (percent - valueFrom) / (valueTo - valueFrom) * trackWidth

        val thumbX = x(value)
        val thumbGap = thumbTrackGapSize + thumbWidth / 2f
        val lower = x(0f)
        val upper = x(100f)
        val left = thumbX - thumbGap
        val right = thumbX + thumbGap
        hatch(canvas, start + trackHeight / 2f, minOf(lower, left), centerY)
        hatch(canvas, maxOf(start + trackHeight / 2f, right), lower, centerY)
        hatch(canvas, upper, minOf(end - trackHeight / 2f, left), centerY)
        hatch(canvas, maxOf(upper, right), end - trackHeight / 2f, centerY)
        paint.color = markColor
        for (tick in listOf(lower, x(50f), upper)) {
            if (tick < left || tick > right) canvas.drawCircle(tick, centerY, 1.dp.toFloat(), paint)
        }
    }

    private fun hatch(
        canvas: Canvas,
        start: Float,
        end: Float,
        centerY: Float,
    ) {
        if (end <= start) return
        val top = centerY - trackHeight / 2f
        val bottom = centerY + trackHeight / 2f
        val save = canvas.save()
        canvas.clipRect(start, top, end, bottom)
        paint.color = ColorUtils.setAlphaComponent(markColor, 100)
        paint.strokeWidth = 1.dp.toFloat()
        var line = start
        while (line < end + trackHeight) {
            canvas.drawLine(line - trackHeight, bottom, line, top, paint)
            line += 4.dp
        }
        canvas.restoreToCount(save)
    }
}
