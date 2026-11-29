package com.perol.asdpl.pixivez.feature.illust.list

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.AttributeSet
import android.view.View
import androidx.core.view.isVisible
import com.google.android.material.motion.MotionUtils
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
        trackColor: Int,
        animate: Boolean,
    ) {
        strokeColor = color
        this.trackColor = trackColor
        if (this.state == state) {
            invalidate()
            return
        }
        val wasRunning = this.state is WorkDownloadState.Running
        this.state = state
        animator?.cancel()
        animator = null
        isVisible = state != null
        motionEnabled = state != null && systemAnimationsEnabled()
        val target =
            when (state) {
                is WorkDownloadState.Running -> state.progress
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
        motionEnabled = state != null && systemAnimationsEnabled()
    }

    override fun onDetachedFromWindow() {
        animator?.end()
        animator = null
        super.onDetachedFromWindow()
    }

    private fun systemAnimationsEnabled(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ValueAnimator.areAnimatorsEnabled()
        } else {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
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
        paint.strokeWidth = strokeWidth * 2
        paint.color = trackColor
        canvas.drawPath(outline, paint)

        paint.strokeWidth = strokeWidth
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
