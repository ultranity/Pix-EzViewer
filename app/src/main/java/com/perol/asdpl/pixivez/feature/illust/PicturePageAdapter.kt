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
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ViewPicturexItemBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSurfaceGifBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.illust.list.workThumbnail
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.screenHeightPx

internal class PicturePageAdapter(
    private val data: Illust,
    private val pictureXViewModel: PictureXViewModel,
    private val mContext: FragmentActivity,
    private val onImageLoaded: () -> Unit,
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
            var ready = false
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
    private val isAnimation = data.type == "ugoira"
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
            val wasReady = holder.ready
            renderAnimationState(pictureXViewModel.ugoiraLoadState.value)
            if (wasReady) holder.binding.imageviewGif.startPlay()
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
            ?.takeIf { it.ready }
            ?.binding
            ?.imageviewGif
            ?.startPlay()
    }

    fun pauseAnimation() {
        animationHolder?.binding?.imageviewGif?.pausePlay()
    }

    fun setProgress(progress: Int) {
        animationHolder?.binding?.progressbarGif?.setProgressCompat(progress, true)
    }

    fun renderAnimationState(state: UgoiraLoadState) {
        val holder = animationHolder ?: return
        with(holder.binding) {
            progressbarGif.isVisible = state == UgoiraLoadState.Loading
            imageviewPlay.isVisible = state == UgoiraLoadState.Idle || state == UgoiraLoadState.Failed
            preview.isVisible = state != UgoiraLoadState.Ready
            if (state == UgoiraLoadState.Ready && !holder.ready) {
                holder.ready = true
                imageviewGif.onStartListener { }
                imageviewGif.onEndListener { }
                imageviewGif.delayTime = pictureXViewModel.duration.toLong()
                imageviewGif.startAnimation(pictureXViewModel.fileCachedZIP.path)
            }
        }
    }

    private fun startAnimationDownload() {
        when (pictureXViewModel.ugoiraLoadState.value) {
            UgoiraLoadState.Idle, UgoiraLoadState.Failed -> {
                Toasty.show("Ugoira loading...")
                pictureXViewModel.loadUgoiraZip()
            }
            UgoiraLoadState.Loading, UgoiraLoadState.Ready -> Unit
        }
    }

    fun downloadAnimation() {
        startAnimationDownload()
        showGIFDialog(data)
    }

    private fun setPicViewHolder(
        mainImage: ImageView,
        page: Page,
    ) {
        val position = page.index
        val landscape = mContext.resources.configuration.orientation == ORIENTATION_LANDSCAPE
        if (landscape) mainImage.maxHeight = screenHeightPx()
        // Only the first page's size is known; hold its frame so the preview never resizes it.
        mainImage.updateLayoutParams<ConstraintLayout.LayoutParams> {
            val known = position == 0 && data.width > 0 && data.height > 0
            dimensionRatio = if (known) "${data.width}:${data.height}" else null
            height = if (known) 0 else ViewGroup.LayoutParams.WRAP_CONTENT
            matchConstraintMaxHeight = if (known && landscape) screenHeightPx() else 0
        }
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
                            .workThumbnail(imageThumbnail, thumbWidth)
                            .listener(
                                object : RequestListener<Drawable> {
                                    override fun onLoadFailed(
                                        e: GlideException?,
                                        model: Any?,
                                        target: Target<Drawable>,
                                        isFirstResource: Boolean,
                                    ): Boolean {
                                        onImageLoaded()
                                        return false
                                    }

                                    override fun onResourceReady(
                                        resource: Drawable,
                                        model: Any,
                                        target: Target<Drawable>,
                                        dataSource: DataSource,
                                        isFirstResource: Boolean,
                                    ): Boolean {
                                        onImageLoaded()
                                        return false
                                    }
                                },
                            ),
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
                    WorkActions.download(mContext, illust) { Works.imageDownloadParts(illust, listOf(position)) }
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
                                        WorkActions.download(mContext, illust) {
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
        if (position == 0 && appSettings.animation) {
            mainImage.transitionName = "mainimage"
        }
        mContext.supportStartPostponedEnterTransition()
    }

    private fun setGifViewHolder(
        binding: ViewPicturexSurfaceGifBinding,
        page: Page,
    ) {
        val position = page.index
        val aspect = data.height.toFloat() / data.width
        binding.root.post {
            val finalHeight = (aspect * binding.root.width).toInt()
            if (binding.root.layoutParams.height != finalHeight) {
                binding.root.layoutParams = binding.root.layoutParams.apply { height = finalHeight }
            }
        }
        Glide
            .with(mContext)
            .load(page.url)
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .transition(withCrossFade())
            .listener(
                object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean,
                    ): Boolean {
                        onImageLoaded()
//                    if (position == 0) {
//                        mContext.supportStartPostponedEnterTransition()
//                    }
                        return false
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>,
                        dataSource: DataSource,
                        isFirstResource: Boolean,
                    ): Boolean {
                        onImageLoaded()
//                    if (position == 0) {
//                        mContext.supportStartPostponedEnterTransition()
//                    }
                        return false
                    }
                },
            ).into(binding.preview)
        binding.imageviewGif.setOnLongClickListener {
            if (pictureXViewModel.ugoiraLoadState.value != UgoiraLoadState.Loading) {
                showGIFDialog(data)
            }
            true
        }
        binding.imageviewPlay.setOnClickListener { startAnimationDownload() }
        binding.progressbarGif.setProgressCompat(pictureXViewModel.progress.value, false)
        mContext.supportStartPostponedEnterTransition()
    }

    private fun showGIFDialog(illust: Illust) {
        MaterialDialogs(mContext).show {
            setTitle(R.string.choice)
            setItems(
                arrayOf(
                    mContext.getString(R.string.savefirst),
                    mContext.getString(R.string.ugoira),
                    mContext.getString(R.string.encode_gif),
                    mContext.getString(R.string.save_zip),
                    mContext.getString(R.string.all),
                ),
            ) { _, index ->
                val model = pictureXViewModel
                WorkActions.download(mContext, illust) {
                    when (index) {
                        0 -> Works.imgD(illust, 0)
                        1 -> model.downloadUgoira()
                        2 -> model.saveGIF()
                        3 -> model.saveZIP()
                        else -> {
                            Works.imgD(illust, 0)
                            model.saveZIP()
                            model.saveGIF()
                        }
                    }
                }
            }
        }
    }
}
