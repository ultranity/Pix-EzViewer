/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.feature.illust

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.SparseArray
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ViewPagerZoomBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.networks.ProgressInterceptor
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dp
import java.io.File
import kotlin.math.abs

class ZoomPagerAdapter(
    val context: Context,
    val illust: Illust,
    private val onToggleHud: () -> Unit = {},
    private val onDismissProgress: (Float) -> Unit = {},
    private val onDismiss: () -> Unit = {},
) : PagerAdapter() {
    private val originUrls: List<String> = illust.meta.map { it.original }
    private val previewUrls: List<String> =
        if (appSettings.imageQuality == 0) {
            illust.meta.map { it.medium }
        } else {
            illust.meta.map { it.large }
        }
    private val activePages = SparseArray<PageSession>()
    private val preloadedPositions = HashSet<Int>()
    private var bottomOverlayInsetPx: Int = 84.dp
    private var endOverlayInsetPx: Int = 16.dp

    private class PageSession(
        val binding: ViewPagerZoomBinding,
        val originUrl: String,
    ) {
        var originFile: File? = null
        var hasDisplayedImage: Boolean = false
        var originLoaded: Boolean = false
        var originFailed: Boolean = false
        val targets = mutableListOf<CustomTarget<File>>()
    }

    override fun getCount(): Int = illust.meta.size

    override fun isViewFromObject(
        view: View,
        `object`: Any,
    ): Boolean = view === `object`

    fun currentFile(position: Int): File? =
        activePages[position]?.takeIf { it.originLoaded }?.originFile?.takeIf { it.isFile }

    fun downloadPage(
        host: View,
        position: Int,
    ) {
        val cachedOriginal = currentFile(position)
        WorkActions.download(host, illust, ActionSource.Detail) {
            Works.imageDownloadPart(illust, position, cachedOriginal)
        }
    }

    fun resetZoom(position: Int) {
        activePages[position]?.binding?.photoviewZoom?.resetScaleAndCenter()
    }

    fun updateOverlayInsets(
        bottomClearancePx: Int,
        endInsetPx: Int = 0,
    ) {
        val targetBottom = bottomClearancePx + 12.dp
        val targetEnd = 16.dp + endInsetPx
        if (bottomOverlayInsetPx == targetBottom && endOverlayInsetPx == targetEnd) return
        bottomOverlayInsetPx = targetBottom
        endOverlayInsetPx = targetEnd
        for (i in 0 until activePages.size()) {
            applyButtonOriginMargins(activePages.valueAt(i).binding)
        }
    }

    private fun applyButtonOriginMargins(binding: ViewPagerZoomBinding) {
        binding.buttonOrigin.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = bottomOverlayInsetPx
            marginEnd = endOverlayInsetPx
        }
    }

    fun preloadPage(position: Int) {
        if (position !in originUrls.indices || !preloadedPositions.add(position)) return
        if (Works.downloadedUri(illust, position) != null) return
        Glide
            .with(context)
            .asFile()
            .load(originUrls[position])
            .preload()
    }

    fun releaseAll() {
        for (i in 0 until activePages.size()) {
            cleanupSession(activePages.valueAt(i))
        }
        activePages.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun instantiateItem(
        container: ViewGroup,
        position: Int,
    ): Any {
        val layoutInflater = LayoutInflater.from(context)
        val binding = ViewPagerZoomBinding.inflate(layoutInflater, container, false)
        applyButtonOriginMargins(binding)
        val originUrl = originUrls[position]
        val session = PageSession(binding, originUrl)
        activePages.put(position, session)

        binding.photoviewZoom.apply {
            isEnabled = true
            setMinimumDpi(10)
            maxScale = 12f
            setDoubleTapZoomDuration(220)
            setDoubleTapZoomScale(2.5f)
            orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        }

        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val dismissDistancePx = 140.dp.toFloat()
        var downX = 0f
        var downY = 0f
        var draggingDismiss = false
        var velocityTracker: VelocityTracker? = null

        val gestureDetector =
            GestureDetector(
                context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                        onToggleHud()
                        return true
                    }

                    override fun onLongPress(e: MotionEvent) {
                        super.onLongPress(e)
                        binding.photoviewZoom.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        saveCurrentPage(binding.root, position)
                    }
                },
            )

        binding.photoviewZoom.setOnTouchListener { view, event ->
            gestureDetector.onTouchEvent(event)
            val photoView = binding.photoviewZoom
            val atMinScale = !photoView.isReady || photoView.scale <= photoView.minScale * 1.05f
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    draggingDismiss = false
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount > 1) {
                        if (draggingDismiss) {
                            draggingDismiss = false
                            resetDismissDrag(photoView)
                        }
                        return@setOnTouchListener false
                    }
                    velocityTracker?.addMovement(event)
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!draggingDismiss && atMinScale && dy > touchSlop && dy > abs(dx) * 1.25f) {
                        draggingDismiss = true
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (draggingDismiss) {
                        val dragY = dy.coerceAtLeast(0f)
                        val progress = (dragY / (dismissDistancePx * 2.2f)).coerceIn(0f, 1f)
                        photoView.translationY = dragY
                        val scale = 1f - progress * 0.16f
                        photoView.scaleX = scale
                        photoView.scaleY = scale
                        onDismissProgress(progress)
                        return@setOnTouchListener true
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val tracker = velocityTracker
                    velocityTracker = null
                    if (draggingDismiss) {
                        draggingDismiss = false
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                        tracker?.addMovement(event)
                        tracker?.computeCurrentVelocity(1000)
                        val velocityY = tracker?.yVelocity ?: 0f
                        tracker?.recycle()
                        val dy = (event.rawY - downY).coerceAtLeast(0f)
                        if (event.actionMasked == MotionEvent.ACTION_UP &&
                            shouldDismissOnDrag(dy, velocityY, dismissDistancePx)
                        ) {
                            photoView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            onDismiss()
                        } else {
                            resetDismissDrag(photoView)
                        }
                        return@setOnTouchListener true
                    }
                    tracker?.recycle()
                }
            }
            false
        }

        val retryOriginal =
            View.OnClickListener {
                binding.zoomErrorView.isVisible = false
                binding.buttonOrigin.isVisible = false
                fetchOriginal(session)
            }
        binding.zoomRetryButton.setOnClickListener(retryOriginal)
        binding.buttonOrigin.setOnClickListener(retryOriginal)

        val saved = Works.downloadedUri(illust, position)
        if (saved != null) {
            binding.photoviewZoom.setImage(ImageSource.uri(saved))
            session.hasDisplayedImage = true
            if (appSettings.downloadQuality == 2) {
                session.originLoaded = true
                binding.progressbarOrigin.isVisible = false
                container.addView(binding.root)
                return binding.root
            }
            fetchOriginal(session)
        } else {
            tryLoadCacheThenOriginal(session, previewUrls[position])
        }

        container.addView(binding.root)
        return binding.root
    }

    private fun resetDismissDrag(photoView: SubsamplingScaleImageView) {
        photoView
            .animate()
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(180L)
            .start()
        onDismissProgress(0f)
    }

    private fun saveCurrentPage(
        host: View,
        position: Int,
    ) {
        MaterialDialogs(context).show {
            setTitle(R.string.saveselectpic1)
            confirmButton { _, _ -> downloadPage(host, position) }
            cancelButton()
        }
    }

    private fun applyFile(
        session: PageSession,
        resource: File,
        isOrigin: Boolean,
    ) {
        session.binding.photoviewZoom.setImage(ImageSource.uri(Uri.fromFile(resource)))
        session.hasDisplayedImage = true
        session.binding.zoomErrorView.isVisible = false
        if (isOrigin) {
            session.originFile = resource
            session.originLoaded = true
            session.originFailed = false
            session.binding.progressbarOrigin.isVisible = false
            session.binding.buttonOrigin.isVisible = false
            ProgressInterceptor.removeListener(session.originUrl)
        } else if (session.originFailed) {
            session.binding.buttonOrigin.setText(R.string.retry)
            session.binding.buttonOrigin.isVisible = true
        }
    }

    private fun tryLoadCacheThenOriginal(
        session: PageSession,
        previewUrl: String,
    ) {
        val originCacheTarget =
            object : CustomTarget<File>() {
                override fun onLoadCleared(placeholder: Drawable?) = Unit

                override fun onResourceReady(
                    resource: File,
                    transition: Transition<in File>?,
                ) {
                    applyFile(session, resource, isOrigin = true)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    val previewTarget =
                        object : CustomTarget<File>() {
                            override fun onLoadCleared(placeholder: Drawable?) = Unit

                            override fun onResourceReady(
                                resource: File,
                                transition: Transition<in File>?,
                            ) {
                                if (!session.originLoaded) {
                                    applyFile(session, resource, isOrigin = false)
                                }
                            }
                        }
                    session.targets += previewTarget
                    Glide
                        .with(context)
                        .asFile()
                        .load(previewUrl)
                        .apply(RequestOptions().onlyRetrieveFromCache(true))
                        .into(previewTarget)
                    fetchOriginal(session)
                }
            }
        session.targets += originCacheTarget
        Glide
            .with(context)
            .asFile()
            .load(session.originUrl)
            .apply(RequestOptions().onlyRetrieveFromCache(true))
            .into(originCacheTarget)
    }

    private fun fetchOriginal(session: PageSession) {
        session.originFailed = false
        session.binding.zoomErrorView.isVisible = false
        session.binding.buttonOrigin.isVisible = false
        val progressBar = session.binding.progressbarOrigin
        progressBar.isVisible = true
        progressBar.setProgressCompat(0, false)
        ProgressInterceptor.addListener(session.originUrl) { progress ->
            progressBar.post {
                if (progressBar.isAttachedToWindow && !session.originLoaded) {
                    progressBar.setProgressCompat(progress, true)
                }
            }
        }
        val originTarget =
            object : CustomTarget<File>() {
                override fun onLoadCleared(placeholder: Drawable?) = Unit

                override fun onResourceReady(
                    resource: File,
                    transition: Transition<in File>?,
                ) {
                    applyFile(session, resource, isOrigin = true)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    session.originFailed = true
                    progressBar.isVisible = false
                    ProgressInterceptor.removeListener(session.originUrl)
                    if (!session.hasDisplayedImage) {
                        session.binding.zoomErrorView.isVisible = true
                    } else {
                        session.binding.buttonOrigin.setText(R.string.retry)
                        session.binding.buttonOrigin.isVisible = true
                    }
                }
            }
        session.targets += originTarget
        Glide
            .with(context)
            .asFile()
            .load(session.originUrl)
            .into(originTarget)
    }

    private fun cleanupSession(session: PageSession) {
        ProgressInterceptor.removeListener(session.originUrl)
        val glide = Glide.with(context.applicationContext)
        for (target in session.targets) {
            glide.clear(target)
        }
        session.targets.clear()
        session.binding.photoviewZoom.recycle()
    }

    override fun destroyItem(
        container: ViewGroup,
        position: Int,
        `object`: Any,
    ) {
        activePages[position]?.let { session ->
            cleanupSession(session)
            activePages.remove(position)
        }
        container.removeView(`object` as View)
    }
}

internal fun shouldDismissOnDrag(
    dragDistancePx: Float,
    velocityYPxPerSec: Float,
    thresholdPx: Float,
    velocityThresholdPxPerSec: Float = 1000f,
): Boolean =
    dragDistancePx >= thresholdPx ||
        (dragDistancePx > thresholdPx * 0.35f && velocityYPxPerSec >= velocityThresholdPxPerSec)
