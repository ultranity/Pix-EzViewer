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
import androidx.core.util.forEach
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.viewpager.widget.PagerAdapter
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.bumptech.glide.signature.ObjectKey
import com.davemorrissey.labs.subscaleview.ImageSource
import com.davemorrissey.labs.subscaleview.SubsamplingScaleImageView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ViewPagerZoomBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.networks.ProgressInterceptor
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dp
import java.io.Closeable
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
        var decodeFailed = false
        var progress: Closeable? = null
        var velocityTracker: VelocityTracker? = null
        var released = false
        val targets = mutableListOf<CustomTarget<File>>()
    }

    override fun getCount(): Int = illust.meta.size

    override fun isViewFromObject(
        view: View,
        `object`: Any,
    ): Boolean = view === `object`

    fun currentFile(position: Int): File? = activePages[position]?.takeIf { it.originLoaded }?.originFile?.takeIf { it.isFile }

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
        activePages.forEach { _, session -> applyButtonOriginMargins(session.binding) }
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
        activePages.forEach { _, session -> cleanupSession(session) }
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
            isFocusable = true
            contentDescription = context.getString(R.string.detail_image_page, illust.title, position + 1, count)
            // SSIV confirms single taps with performClick, also used by keyboard and TalkBack.
            setOnClickListener { if (!session.released) onToggleHud() }
            setMinimumDpi(10)
            maxScale = 12f
            setDoubleTapZoomDuration(220)
            setDoubleTapZoomScale(2.5f)
            orientation = SubsamplingScaleImageView.ORIENTATION_USE_EXIF
        }

        binding.photoviewZoom.setOnImageEventListener(
            object : SubsamplingScaleImageView.DefaultOnImageEventListener() {
                override fun onImageLoadError(e: Exception) {
                    if (session.released || binding.photoviewZoom.isReady) return
                    session.hasDisplayedImage = false
                    // A stale thumbnail must not stop an original that is still loading.
                    if (session.originLoaded || session.originFailed) {
                        session.decodeFailed = session.originFile != null
                        showLoadFailure(session)
                    }
                }

                override fun onTileLoadError(e: Exception) {
                    if (session.released || !session.originLoaded) return
                    session.hasDisplayedImage = binding.photoviewZoom.isReady
                    session.decodeFailed = session.originFile != null
                    showLoadFailure(session)
                }
            },
        )
        val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
        val dismissDistancePx = 140.dp.toFloat()
        var downX = 0f
        var downY = 0f
        var draggingDismiss = false
        var allowDismiss = false

        val gestureDetector =
            GestureDetector(
                context,
                object : GestureDetector.SimpleOnGestureListener() {
                    override fun onDoubleTap(e: MotionEvent): Boolean {
                        allowDismiss = false
                        return false
                    }

                    override fun onLongPress(e: MotionEvent) {
                        if (session.released) return
                        allowDismiss = false
                        binding.photoviewZoom.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        saveCurrentPage(binding.root, position)
                    }
                },
            )

        binding.photoviewZoom.setOnTouchListener { view, event ->
            val photoView = binding.photoviewZoom
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                allowDismiss = !photoView.isReady || photoView.scale <= photoView.minScale * 1.05f
            }
            gestureDetector.onTouchEvent(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    draggingDismiss = false
                    session.velocityTracker?.recycle()
                    session.velocityTracker = VelocityTracker.obtain().apply { addRawMovement(event) }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    // A pinch belongs to the image until all fingers lift, even after it returns to fit.
                    allowDismiss = false
                    if (draggingDismiss) {
                        draggingDismiss = false
                        resetDismissDrag(photoView)
                    }
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!allowDismiss || event.pointerCount > 1) return@setOnTouchListener false
                    session.velocityTracker?.addRawMovement(event)
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!draggingDismiss && dy > touchSlop && dy > abs(dx) * 1.25f) {
                        // The viewer owns the rest of this drag. Cancel SSIV's pending tap and pan.
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        photoView.onTouchEvent(cancel)
                        cancel.recycle()
                        photoView.animate().cancel()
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
                    val tracker = session.velocityTracker
                    session.velocityTracker = null
                    if (draggingDismiss) {
                        draggingDismiss = false
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                        tracker?.addRawMovement(event)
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
                if (session.released || !session.originFailed) return@OnClickListener
                // Do not let Glide restart a superseded request on a later network reconnect.
                session.targets.lastOrNull()?.let { Glide.with(context).clear(it) }
                fetchOriginal(session)
            }
        binding.zoomRetryButton.setOnClickListener(retryOriginal)
        binding.buttonOrigin.setOnClickListener(retryOriginal)

        val saved = Works.downloadedUri(illust, position)
        if (saved != null) {
            // An in-app folder may have direct file access without an SAF grant. SSIV bypasses Glide's loader.
            val readable = Storage.localFile(saved)?.let(Uri::fromFile) ?: saved
            binding.photoviewZoom.setImage(ImageSource.uri(readable))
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

    // The image follows the finger, so its local Y coordinate barely moves while dragging.
    private fun VelocityTracker.addRawMovement(event: MotionEvent) {
        val raw = MotionEvent.obtain(event)
        raw.setLocation(event.rawX, event.rawY)
        addMovement(raw)
        raw.recycle()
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
        if (session.released) return
        session.binding.photoviewZoom.setImage(ImageSource.uri(Uri.fromFile(resource)))
        session.hasDisplayedImage = true
        session.binding.zoomErrorView.isVisible = false
        if (isOrigin) {
            session.originFile = resource
            session.originLoaded = true
            session.originFailed = false
            session.binding.progressbarOrigin.isVisible = false
            session.binding.buttonOrigin.isVisible = false
            session.progress?.close()
            session.progress = null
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
                    if (session.targets.lastOrNull() === this) applyFile(session, resource, isOrigin = true)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    if (session.targets.lastOrNull() !== this || session.originLoaded) return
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

    private fun showLoadFailure(session: PageSession) {
        if (session.released) return
        session.progress?.close()
        session.progress = null
        session.originFailed = true
        session.originLoaded = false
        session.originFile = null
        with(session.binding) {
            progressbarOrigin.isVisible = false
            zoomErrorView.isVisible = !session.hasDisplayedImage
            buttonOrigin.setText(R.string.retry)
            buttonOrigin.isVisible = session.hasDisplayedImage
        }
    }

    private fun fetchOriginal(session: PageSession) {
        if (session.released || session.progress != null) return
        session.originFailed = false
        session.binding.zoomErrorView.isVisible = false
        session.binding.buttonOrigin.isVisible = false
        val progressBar = session.binding.progressbarOrigin
        progressBar.isVisible = true
        progressBar.setProgressCompat(0, false)
        session.progress =
            ProgressInterceptor.addListener(session.originUrl) { progress ->
                progressBar.post {
                    if (progressBar.isAttachedToWindow && session.progress != null) {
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
                    if (session.targets.lastOrNull() === this) applyFile(session, resource, isOrigin = true)
                }

                override fun onLoadFailed(errorDrawable: Drawable?) {
                    if (session.targets.lastOrNull() === this) showLoadFailure(session)
                }
            }
        session.targets += originTarget
        var request = Glide.with(context).asFile().load(session.originUrl)
        if (session.decodeFailed) {
            // Glide can serve a cached file even when its bytes cannot be decoded. Retry with a fresh disk key.
            request = request.signature(ObjectKey(System.nanoTime()))
        }
        request.into(originTarget)
    }

    private fun cleanupSession(session: PageSession) {
        session.released = true
        session.progress?.close()
        session.progress = null
        session.velocityTracker?.recycle()
        session.velocityTracker = null
        val glide = Glide.with(context.applicationContext)
        for (target in session.targets) glide.clear(target)
        session.targets.clear()
        session.binding.photoviewZoom.apply {
            setOnImageEventListener(null)
            setOnClickListener(null)
            setOnTouchListener(null)
            animate().cancel()
            recycle()
        }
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
