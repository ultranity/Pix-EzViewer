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

import android.content.DialogInterface.BUTTON_NEUTRAL
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ViewPicturexItemBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSurfaceGifBinding
import com.perol.asdpl.pixivez.feature.download.UgoiraFetch
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.ugoiraDownloadResolution
import com.perol.asdpl.pixivez.feature.download.ugoiraPlaybackResolution
import com.perol.asdpl.pixivez.feature.illust.list.workThumbnail
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.screenHeightPx

internal class PicturePageAdapter(
    private val data: Illust,
    private val pictureXViewModel: PictureXViewModel,
    private val mContext: FragmentActivity,
    /** Where the "downloaded before" Snackbar appears above, the detail action button. */
    private val downloadAnchor: View,
) : ListAdapter<PicturePageAdapter.Page, PicturePageAdapter.Holder>(Diff) {
    data class Page(
        val index: Int,
        val url: String,
    )

    sealed class Holder(
        view: View,
    ) : RecyclerView.ViewHolder(view) {
        class Picture(
            val binding: ViewPicturexItemBinding,
        ) : Holder(binding.root)

        class Animation(
            val binding: ViewPicturexSurfaceGifBinding,
        ) : Holder(binding.root) {
            /** The ZIP the view plays. */
            var playing: UgoiraFetch.Ready? = null
        }
    }

    private object Diff : DiffUtil.ItemCallback<Page>() {
        override fun areItemsTheSame(
            oldItem: Page,
            newItem: Page,
        ) = oldItem.index == newItem.index

        override fun areContentsTheSame(
            oldItem: Page,
            newItem: Page,
        ) = oldItem == newItem
    }

    private val quality = appSettings.imageQuality
    private val isAnimation = data.isUgoira
    private val imageThumbnail =
        data.meta.first().let {
            if (mContext.intent.getBooleanExtra(PictureActivity.ARG_THUMB_HINT, false) ||
                Works.needSmall(data, quality)
            ) {
                it.square_medium
            } else {
                it.medium
            }
        }
    private val thumbWidth = mContext.intent.getIntExtra(PictureActivity.ARG_THUMB_WIDTH, 0)
    private var animationHolder: Holder.Animation? = null
    private var animationState: UgoiraView = UgoiraView.Idle
    private var firstPageSize: DetailFirstScreen? = null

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

    init {
        submitList(data.meta.mapIndexed { index, urls -> Page(index, Works.qualityUrl(urls, quality)) })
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

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        when (holder) {
            is Holder.Picture -> setPicViewHolder(holder.binding.imageviewPic, getItem(position))
            is Holder.Animation -> setGifViewHolder(holder.binding, getItem(position))
        }
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        if (holder is Holder.Animation) {
            animationHolder = holder
            renderAnimationState(animationState)
            if (holder.playing != null) holder.binding.imageviewGif.startPlay()
        }
    }

    override fun onViewDetachedFromWindow(holder: Holder) {
        if (holder is Holder.Animation) {
            holder.binding.imageviewGif.pausePlay()
            if (animationHolder === holder) animationHolder = null
        }
    }

    override fun onViewRecycled(holder: Holder) {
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

    private fun setPicViewHolder(
        mainImage: ImageView,
        page: Page,
    ) {
        val position = page.index
        sizePicture(mainImage, firstPage = position == 0)
        val saved = Works.downloadedUri(data, position)
        Glide
            .with(mContext)
            .load(saved ?: page.url)
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .run {
                if (position == 0) {
                    thumbnail(
                        Glide
                            .with(mContext)
                            .workThumbnail(imageThumbnail, thumbWidth),
                    )
                } else {
                    this
                }
            }.transition(withCrossFade())
            .into(mainImage)
        // show detail of illust
        mainImage.setOnLongClickListener {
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
                        val mSelectedItems = ArrayList<Int>() // Where we track the selected items
                        val showList =
                            data.meta.indices
                                .map { it.toString() }
                                .toTypedArray()
                        // all elements initialized to false
                        val boolList = BooleanArray(showList.size)
                        MaterialDialogs(mContext)
                            .show {
                                setTitle(R.string.choice)
                                setMultiChoiceItems(showList, boolList) { _, which, isChecked ->
                                    if (isChecked) {
                                        // If the user checked the item, add it to the selected items
                                        mSelectedItems.add(which)
                                    } else if (mSelectedItems.contains(which)) {
                                        // Else, if the item is already in the array, remove it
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
                                setNeutralButton(R.string.all) { dialog, _ -> } // see below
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
            true
        }
        mainImage.setOnClickListener {
            ZoomFragment.start(mContext, position, data)
        }
        if (position == 0) {
            mainImage.transitionName = "mainimage"
        }
        mContext.supportStartPostponedEnterTransition()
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

    private fun setGifViewHolder(
        binding: ViewPicturexSurfaceGifBinding,
        page: Page,
    ) {
        val position = page.index
        sizeAnimation(binding)
        Glide
            .with(mContext)
            .load(page.url)
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .transition(withCrossFade())
            .into(binding.preview)
        binding.imageviewGif.setOnLongClickListener {
            showAnimationSheet(download = false)
            true
        }
        binding.imageviewPlay.setOnClickListener { pictureXViewModel.playUgoira() }
        binding.imageviewGif.onFailure = {
            (animationState as? UgoiraView.Playing)?.ready?.let(pictureXViewModel::onUgoiraUnreadable)
        }
        mContext.supportStartPostponedEnterTransition()
    }
}
