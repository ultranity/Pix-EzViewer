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
import android.content.DialogInterface.BUTTON_NEUTRAL
import android.content.res.ColorStateList
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.target.DrawableImageViewTarget
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.databinding.FragmentPictureXBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexItemBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSurfaceGifBinding
import com.perol.asdpl.pixivez.feature.download.UgoiraFetch
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.ugoiraDownloadResolution
import com.perol.asdpl.pixivez.feature.download.ugoiraPlaybackResolution
import com.perol.asdpl.pixivez.feature.illust.list.squareThumbnail
import com.perol.asdpl.pixivez.feature.illust.list.workThumbnail
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dp
import com.perol.asdpl.pixivez.ui.common.screenHeightPx

internal class PicturePageAdapter(
    val data: Illust,
    private val pictureXViewModel: PictureXViewModel,
    private val mContext: FragmentActivity,
    private val host: FragmentPictureXBinding,
    private var previewOnly: Boolean,
) : RecyclerView.Adapter<PicturePageAdapter.Holder>() {
    sealed class Holder(
        view: View,
    ) : RecyclerView.ViewHolder(view) {
        class Picture(
            val binding: ViewPicturexItemBinding,
        ) : Holder(binding.root) {
            var boundPageIndex: Int = RecyclerView.NO_POSITION
            var bindGeneration: Int = 0
            var gesturesInstalled: Boolean = false
            var gestureDetector: GestureDetector? = null

            fun invalidatePendingGestures() {
                bindGeneration++
                val detector = gestureDetector ?: return
                val now = SystemClock.uptimeMillis()
                val cancel = MotionEvent.obtain(now, now, MotionEvent.ACTION_CANCEL, 0f, 0f, 0)
                try {
                    detector.onTouchEvent(cancel)
                } finally {
                    cancel.recycle()
                }
            }
        }

        class Animation(
            val binding: ViewPicturexSurfaceGifBinding,
        ) : Holder(binding.root) {
            /** The ZIP the view plays. */
            var playing: UgoiraFetch.Ready? = null
        }
    }

    private val quality = appSettings.imageQuality
    private val downloadAnchor get() = host.detailFabContainer
    private val isAnimation = data.isUgoira
    private val fromSquareGrid = mContext.intent.getBooleanExtra(PictureActivity.ARG_THUMB_HINT, false)
    private val thumbWidth = mContext.intent.getIntExtra(PictureActivity.ARG_THUMB_WIDTH, 0)
    private var animationHolder: Holder.Animation? = null
    private var animationState: UgoiraView = UgoiraView.Idle
    private var firstPageSize: DetailFirstScreen? = null
    private val preloadedPages = HashSet<Int>()

    fun sizeFirstPage(
        size: DetailFirstScreen,
        holder: RecyclerView.ViewHolder?,
    ) {
        if (firstPageSize == size) return
        firstPageSize = size
        when (holder) {
            is Holder.Picture -> sizePicture(holder.binding.imageviewPic, firstPage = true)
            is Holder.Animation -> sizeAnimation(holder.binding)
        }
    }

    override fun getItemCount() = if (previewOnly) 1 else data.meta.size

    /** Keep the same first image and upgrade its request when the swipe commits. */
    fun showPages() {
        if (!previewOnly) return
        previewOnly = false
        notifyItemChanged(0, Unit)
        if (itemCount > 1) notifyItemRangeInserted(1, itemCount - 1)
    }

    override fun getItemViewType(position: Int) = if (isAnimation) 1 else 0

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == 1) {
            Holder.Animation(ViewPicturexSurfaceGifBinding.inflate(inflater, parent, false))
        } else {
            Holder.Picture(ViewPicturexItemBinding.inflate(inflater, parent, false))
        }
    }

    private fun RequestManager.listPreview() =
        data.meta.first().let { urls ->
            if (fromSquareGrid) {
                squareThumbnail(urls.square_medium)
            } else {
                workThumbnail(if (Works.needSmall(data, quality)) urls.square_medium else urls.medium, thumbWidth)
            }
        }

    private fun previewTarget(image: ImageView) =
        object : DrawableImageViewTarget(image) {
            override fun onLoadFailed(errorDrawable: Drawable?) {
                super.onLoadFailed(errorDrawable)
                // A work can be in the list without its cell ever having been on screen.
                if (previewOnly) host.progressView.isVisible = true
            }
        }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val firstPage = position == 0
        val image =
            when (holder) {
                is Holder.Picture -> holder.binding.imageviewPic.also { sizePicture(it, firstPage) }
                is Holder.Animation -> {
                    sizeAnimation(holder.binding)
                    holder.binding.preview
                }
            }
        val glide = Glide.with(mContext)
        if (previewOnly) {
            glide.listPreview().onlyRetrieveFromCache(true).into(previewTarget(image))
            return
        }
        val saved = if (isAnimation) null else Works.downloadedUri(data, position)
        glide
            .load(saved ?: Works.qualityUrl(data.meta[position], quality))
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .thumbnail(if (firstPage) glide.listPreview() else null)
            .transition(withCrossFade())
            .into(image)
        when (holder) {
            is Holder.Picture -> setPicViewHolder(holder, position)
            is Holder.Animation -> setGifViewHolder(holder.binding)
        }
        mContext.supportStartPostponedEnterTransition()
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        if (holder is Holder.Animation) {
            animationHolder = holder
            renderAnimationState(animationState)
            if (holder.playing != null) holder.binding.imageviewGif.startPlay()
        }
    }

    override fun onViewDetachedFromWindow(holder: Holder) {
        if (holder is Holder.Picture) holder.invalidatePendingGestures()
        if (holder is Holder.Animation) {
            holder.binding.imageviewGif.pausePlay()
            if (animationHolder === holder) animationHolder = null
        }
    }

    override fun onViewRecycled(holder: Holder) {
        if (holder is Holder.Picture) {
            holder.boundPageIndex = RecyclerView.NO_POSITION
            holder.invalidatePendingGestures()
        }
        val image =
            when (holder) {
                is Holder.Picture -> holder.binding.imageviewPic
                is Holder.Animation -> holder.binding.preview
            }
        Glide.with(mContext.applicationContext).clear(image)
    }

    fun resumeAnimation() {
        animationHolder
            ?.takeIf { it.playing != null }
            ?.binding
            ?.imageviewGif
            ?.startPlay()
    }

    fun pauseAnimation() {
        animationHolder?.binding?.imageviewGif?.pausePlay()
    }

    fun renderAnimationState(state: UgoiraView) {
        animationState = state
        val holder = animationHolder ?: return
        with(holder.binding) {
            if (previewOnly) {
                imageviewPlay.isVisible = false
                return
            }
            val loading = (state as? UgoiraView.Loading)?.progress
            progressbarGif.render(loading, visible = state is UgoiraView.Loading)
            progressPercent.showPercent(loading)
            val upgrade = (state as? UgoiraView.Playing)?.upgrade
            upgradeProgress.isVisible = upgrade != null
            progressbarUpgrade.render(upgrade?.progress, visible = upgrade != null)
            upgradePercent.showPercent(upgrade?.progress)
            imageviewPlay.isVisible = state == UgoiraView.Idle || state == UgoiraView.Failed
            preview.isVisible = state !is UgoiraView.Playing
            if (state !is UgoiraView.Playing && holder.playing != null) {
                holder.playing = null
                imageviewGif.pausePlay()
            }
            if (state is UgoiraView.Playing && holder.playing != state.ready) {
                val previous = holder.playing
                holder.playing = state.ready
                // Sources of one work share the frame list, so a better version continues at the same frame.
                imageviewGif.play(state.ready.zip, state.ready.frames, continueFrame = previous?.frames?.size == state.ready.frames.size)
            }
        }
    }

    /** Shows determinate [progress], or an indeterminate indicator while it is null. */
    private fun CircularProgressIndicator.render(
        progress: Int?,
        visible: Boolean,
    ) {
        val indeterminate = visible && progress == null
        if (isIndeterminate != indeterminate) {
            isVisible = false
            isIndeterminate = indeterminate
        }
        isVisible = visible
        if (visible && progress != null) setProgressCompat(progress, context.systemAnimationsEnabled())
    }

    /** "42%" while the percentage is known. */
    private fun TextView.showPercent(progress: Int?) {
        isVisible = progress != null
        if (progress != null) text = context.getString(R.string.ugoira_progress, progress)
    }

    /** The ugoira sheet: source choice, play and saves; [download] preselects the download quality. */
    fun showAnimationSheet(download: Boolean) {
        val selected =
            if (download) {
                ugoiraDownloadResolution(appSettings.downloadQuality, data.width, data.height)
            } else {
                (animationState as? UgoiraView.Playing)?.ready?.key?.resolution ?: ugoiraPlaybackResolution(quality)
            }
        UgoiraSheet.show(mContext, data, pictureXViewModel, downloadAnchor, selected)
    }

    private fun preloadUpcomingPages(position: Int) {
        val total = itemCount
        if (total <= 1 || mContext.isFinishing || mContext.isDestroyed) return
        val glide = Glide.with(mContext)
        for (offset in 1..2) {
            val next = position + offset
            if (next >= total || !preloadedPages.add(next)) continue
            // Cache the encoded file. An unconstrained drawable preload decodes an entire original bitmap.
            if (Works.downloadedUri(data, next) == null) {
                glide.downloadOnly().load(Works.qualityUrl(data.meta[next], quality)).preload()
            }
        }
    }

    private fun showSaveDialog(position: Int) {
        MaterialDialogs(mContext).show {
            setTitle(R.string.saveselectpic1)
            setMessage(data.toDetailString())
            confirmButton { _, _ ->
                val illust = data
                WorkActions.download(
                    downloadAnchor,
                    illust,
                    ActionSource.Detail,
                    downloadAnchor,
                ) { Works.imageDownloadParts(illust, listOf(position)) }
            }
            cancelButton()
            if (data.meta.size > 1) {
                setNeutralButton(R.string.multichoicesave) { _, _ ->
                    val mSelectedItems = ArrayList<Int>()
                    val showList =
                        data.meta.indices
                            .map { it.toString() }
                            .toTypedArray()
                    val boolList = BooleanArray(showList.size)
                    MaterialDialogs(mContext)
                        .show {
                            setTitle(R.string.choice)
                            setMultiChoiceItems(showList, boolList) { _, which, isChecked ->
                                if (isChecked) {
                                    mSelectedItems.add(which)
                                } else if (mSelectedItems.contains(which)) {
                                    mSelectedItems.remove(Integer.valueOf(which))
                                }
                            }
                            confirmButton { _, _ ->
                                val illust = data
                                if (mSelectedItems.isNotEmpty()) {
                                    WorkActions.download(downloadAnchor, illust, ActionSource.Detail, downloadAnchor) {
                                        Works.imageDownloadParts(illust, mSelectedItems)
                                    }
                                }
                            }
                            cancelButton()
                            setNeutralButton(R.string.all) { _, _ -> }
                        }.apply {
                            getButton(BUTTON_NEUTRAL).setOnClickListener {
                                mSelectedItems.clear()
                                for (i in boolList.indices) {
                                    boolList[i] = true
                                    listView.setItemChecked(i, true)
                                    mSelectedItems.add(i)
                                }
                            }
                        }
                }
            }
        }
    }

    private fun playHeartBurst(
        anchor: ImageView,
        tapX: Float,
        tapY: Float,
    ) {
        val parent = anchor.parent as? ViewGroup ?: return
        if (!mContext.systemAnimationsEnabled()) return
        val size = 84.dp
        val heart =
            ImageView(mContext).apply {
                setImageResource(R.drawable.ic_love)
                imageTintList = ColorStateList.valueOf(mContext.workBookmarkColor())
                elevation = 8.dp.toFloat()
                layoutParams = ViewGroup.LayoutParams(size, size)
                x = (anchor.x + tapX - size / 2f).coerceIn(0f, (parent.width - size).coerceAtLeast(0).toFloat())
                y = (anchor.y + tapY - size / 2f).coerceIn(0f, (parent.height - size).coerceAtLeast(0).toFloat())
                scaleX = 0.25f
                scaleY = 0.25f
                alpha = 0.95f
            }
        parent.addView(heart)
        heart
            .animate()
            .scaleX(1.2f)
            .scaleY(1.2f)
            .setDuration(220L)
            .setInterpolator(OvershootInterpolator(2.2f))
            .withEndAction {
                heart
                    .animate()
                    .translationYBy(-28.dp.toFloat())
                    .scaleX(0.95f)
                    .scaleY(0.95f)
                    .alpha(0f)
                    .setDuration(280L)
                    .withEndAction { parent.removeView(heart) }
                    .start()
            }.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setPicViewHolder(
        holder: Holder.Picture,
        position: Int,
    ) {
        val mainImage = holder.binding.imageviewPic
        holder.invalidatePendingGestures()
        holder.boundPageIndex = position
        mainImage.contentDescription = mContext.getString(R.string.detail_image_page, data.title, position + 1, itemCount)
        preloadUpcomingPages(position)
        if (!holder.gesturesInstalled) {
            holder.gesturesInstalled = true
            mainImage.setOnClickListener {
                val index = holder.boundPageIndex
                if (index != RecyclerView.NO_POSITION) {
                    ZoomFragment.start(mContext, index, data)
                }
            }
            mainImage.setOnLongClickListener { view ->
                val index = holder.boundPageIndex
                if (index == RecyclerView.NO_POSITION) return@setOnLongClickListener false
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                showSaveDialog(index)
                true
            }
            var downGeneration = -1
            var downPageIndex = RecyclerView.NO_POSITION

            fun isCurrentGestureValid(): Boolean =
                downGeneration == holder.bindGeneration &&
                    downPageIndex != RecyclerView.NO_POSITION &&
                    downPageIndex == holder.boundPageIndex

            val gestureDetector =
                GestureDetector(
                    mContext,
                    object : GestureDetector.SimpleOnGestureListener() {
                        override fun onDown(e: MotionEvent): Boolean {
                            downGeneration = holder.bindGeneration
                            downPageIndex = holder.boundPageIndex
                            return downPageIndex != RecyclerView.NO_POSITION
                        }

                        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                            if (!isCurrentGestureValid()) return false
                            return mainImage.performClick()
                        }

                        override fun onDoubleTap(e: MotionEvent): Boolean {
                            if (!isCurrentGestureValid()) return false
                            mainImage.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            WorkActions.bookmark(data, ActionSource.Detail, target = true)
                            playHeartBurst(mainImage, e.x, e.y)
                            return true
                        }

                        override fun onLongPress(e: MotionEvent) {
                            if (!isCurrentGestureValid()) return
                            mainImage.performLongClick()
                        }
                    },
                )
            holder.gestureDetector = gestureDetector
            mainImage.setOnTouchListener { _, event ->
                gestureDetector.onTouchEvent(event)
                true
            }
        }
        mainImage.transitionName = if (position == 0) "mainimage" else null
    }

    private fun sizePicture(
        image: ImageView,
        firstPage: Boolean,
    ) {
        val size = firstPageSize.takeIf { firstPage }
        val known = firstPage && data.width > 0 && data.height > 0
        image.maxHeight =
            if (!firstPage && mContext.resources.configuration.orientation == ORIENTATION_LANDSCAPE) {
                screenHeightPx()
            } else {
                Int.MAX_VALUE
            }
        image.updateLayoutParams<ConstraintLayout.LayoutParams> {
            dimensionRatio = if (known && size == null) "${data.width}:${data.height}" else null
            width = size?.imageWidth ?: 0
            height = size?.imageHeight ?: if (known) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
        }
    }

    private fun sizeAnimation(binding: ViewPicturexSurfaceGifBinding) {
        val size = firstPageSize ?: return
        binding.root.updateLayoutParams<ViewGroup.LayoutParams> { height = size.imageHeight }
        binding.preview.updateLayoutParams<FrameLayout.LayoutParams> { width = size.imageWidth }
        binding.imageviewGif.updateLayoutParams<FrameLayout.LayoutParams> { width = size.imageWidth }
    }

    private fun setGifViewHolder(binding: ViewPicturexSurfaceGifBinding) {
        binding.imageviewGif.setOnClickListener { view ->
            if (animationState is UgoiraView.Playing) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                binding.imageviewGif.togglePlay()
            }
        }
        binding.imageviewGif.setOnLongClickListener {
            showAnimationSheet(download = false)
            true
        }
        binding.imageviewPlay.setOnClickListener { pictureXViewModel.playUgoira() }
        binding.imageviewGif.onFailure = {
            (animationState as? UgoiraView.Playing)?.ready?.let(pictureXViewModel::onUgoiraUnreadable)
        }
    }
}
