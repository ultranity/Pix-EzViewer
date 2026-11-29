package com.perol.asdpl.pixivez.feature.illust.list

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import com.google.android.material.motion.MotionUtils
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.ui.common.dp
import com.google.android.material.R as MaterialR

internal class WorkDownloadRing(
    context: Context,
    attrs: AttributeSet,
) : View(context, attrs) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
        }
    private val outline = Path()
    private val segment = Path()
    private val perimeter = PathMeasure()
    private val strokeWidth = 2.dp.toFloat()
    private var strokeColor = 0
    private var trackColor = 0
    private var radius = CardCornerSize(0f, 1f)
    private var state: WorkDownloadState? = null
    private var progress = 0f
    private var motionEnabled = false
    private val cycleMillis =
        MotionUtils.resolveThemeDuration(context, MaterialR.attr.motionDurationExtraLong4, 1000).toLong()
    private var animator: ValueAnimator? = null

    fun setCornerSize(size: CardCornerSize) {
        if (radius == size) return
        radius = size
        rebuildOutline()
    }

    fun render(
        state: WorkDownloadState?,
        color: Int,
        animate: Boolean,
    ) {
        strokeColor = color
        trackColor = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * 0.24f).toInt())
        if (this.state == state) {
            invalidate()
            return
        }
        val wasRunning = this.state is WorkDownloadState.Running
        this.state = state
        animator?.cancel()
        animator = null
        isVisible = state != null
        motionEnabled = state != null && context.systemAnimationsEnabled()
        val target =
            when (state) {
                is WorkDownloadState.Running -> state.progress
                // Downloaded pages as an arc of the same track.
                is WorkDownloadState.Partial -> if (state.pages > 0) state.downloaded.toFloat() / state.pages else 1f
                WorkDownloadState.Done, WorkDownloadState.Failed -> 1f
                else -> 0f
            }
        if (motionEnabled && animate && wasRunning && state is WorkDownloadState.Running && isShown) {
            animator =
                ValueAnimator.ofFloat(progress, target).apply {
                    duration = MotionUtils.resolveThemeDuration(context, MaterialR.attr.motionDurationShort4, 200).toLong()
                    interpolator =
                        MotionUtils.resolveThemeInterpolator(
                            context,
                            MaterialR.attr.motionEasingStandardInterpolator,
                            android.view.animation.DecelerateInterpolator(),
                        )
                    addUpdateListener {
                        progress = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
        } else {
            progress = target
        }
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        motionEnabled = state != null && context.systemAnimationsEnabled()
    }

    override fun onDetachedFromWindow() {
        animator?.end()
        animator = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        rebuildOutline()
    }

    private fun rebuildOutline() {
        val inset = strokeWidth
        val right = width - inset
        val bottom = height - inset
        outline.rewind()
        if (right > inset && bottom > inset) {
            val corner = (radius.pixels(minOf(width, height).toFloat()) - inset).coerceAtLeast(0f)
            // Start at twelve o'clock for all radii, including a nearly square button.
            outline.moveTo(width / 2f, inset)
            outline.lineTo(right - corner, inset)
            outline.arcTo(right - 2 * corner, inset, right, inset + 2 * corner, -90f, 90f, false)
            outline.lineTo(right, bottom - corner)
            outline.arcTo(right - 2 * corner, bottom - 2 * corner, right, bottom, 0f, 90f, false)
            outline.lineTo(inset + corner, bottom)
            outline.arcTo(inset, bottom - 2 * corner, inset + 2 * corner, bottom, 90f, 90f, false)
            outline.lineTo(inset, inset + corner)
            outline.arcTo(inset, inset, inset + 2 * corner, inset + 2 * corner, 180f, 90f, false)
            outline.close()
        }
        perimeter.setPath(outline, false)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        paint.strokeWidth = strokeWidth
        paint.color = trackColor
        canvas.drawPath(outline, paint)

        paint.color = strokeColor
        if (progress >= 1f) {
            canvas.drawPath(outline, paint)
        } else {
            val queued = state == WorkDownloadState.Queued
            val start = if (queued && motionEnabled) (SystemClock.uptimeMillis() % cycleMillis) / cycleMillis.toFloat() else 0f
            val end = start + if (queued) 0.25f else progress
            val length = perimeter.length
            segment.rewind()
            perimeter.getSegment(start * length, end.coerceAtMost(1f) * length, segment, true)
            if (end > 1f) perimeter.getSegment(0f, (end - 1f) * length, segment, false)
            canvas.drawPath(segment, paint)
            if (queued && motionEnabled) postInvalidateOnAnimation()
        }
    }
}
