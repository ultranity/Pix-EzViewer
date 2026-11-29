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

package com.perol.asdpl.pixivez.ui.pic

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.res.ColorStateList
import android.content.DialogInterface.BUTTON_NEUTRAL
import android.content.Intent
import android.content.res.Configuration.ORIENTATION_LANDSCAPE
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Html
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.ConcatAdapter
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.material.chip.Chip
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.AIType
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.core.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.core.paging.PagerState
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.databinding.ViewPicturexDetailBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSurfaceGifBinding
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.FileUtil
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.objects.screenHeightPx
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.services.Works
import com.perol.asdpl.pixivez.ui.search.SearchActivity
import com.perol.asdpl.pixivez.ui.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.user.UserMActivity
import com.perol.asdpl.pixivez.ui.user.UsersFragment
import com.perol.asdpl.pixivez.view.AnimationView
import com.perol.asdpl.pixivez.view.loadUserImage
import kotlinx.coroutines.runBlocking
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.properties.Delegates

// support double panel in wide screen device
// if? save zip ugoira by default
class PictureXAdapter(
    private val pictureXViewModel: PictureXViewModel,
    private val mContext: Context
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private lateinit var data: Illust
    fun setInstance(illust: Illust) {
        data = illust
        initConfig()
    }

    private var quality by Delegates.notNull<Int>()
    private lateinit var imageUrls: List<String>
    private lateinit var imageThumbnail: String
    private lateinit var mOnLoadListen: () -> Unit
    private lateinit var mViewCommentListen: () -> Unit
    private lateinit var mUserPicLongClick: () -> Unit
    fun setUserPicLongClick(listener: () -> Unit) {
        this.mUserPicLongClick = listener
    }

    fun setOnLoadListener(listener: () -> Unit) {
        this.mOnLoadListen = listener
    }

    fun setViewCommentListen(listener: () -> Unit) {
        this.mViewCommentListen = listener
    }


    private fun initConfig() {
        quality = appSettings.imageQuality
        imageUrls = data.meta.map { Works.qualityUrl(it, quality) }
        val needSmall = (mContext as FragmentActivity).intent
            .getBooleanExtra(PictureActivity.ARG_THUMB_HINT, false) || Works.needSmall(
            data,
            quality
        )
        imageThumbnail = if (needSmall) {
            data.meta[0].square_medium
        } else {
            data.meta[0].medium
        }
    }

    class PictureViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    class SurfaceGifViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView)

    inner class DetailViewHolder(
        var binding: ViewPicturexDetailBinding
    ) :
        RecyclerView.ViewHolder(binding.root) {
        fun refreshDownloadIndicator() {
            val tint = if (FileUtil.isDownloaded(data)) {
                ThemeUtil.getColorHighlight(mContext)
            } else {
                ThemeUtil.getTextColorPrimary(mContext)
            }
            binding.imagebuttonDownload.imageTintList = ColorStateList.valueOf(tint)
        }

        @SuppressLint("SetTextI18n")
        fun updateWithPage(
            mContext: Context,
            illust: Illust,
            mViewCommentListen: () -> Unit,
            mUserPicLongClick: () -> Unit
        ) {
            //binding.illust = illust
            binding.apply {
                loadUserImage(binding.imageviewUserPicX, illust.user.profile_image_urls.medium)

                textViewTitle.text = illust.title
                textViewUserName.text = illust.user.name
                textViewIllustCreateDate.text = illust.create_date

                textviewIllustId.text = illust.id.toString()
                pixelWxH.text = "${illust.width}X${illust.height}"
                totalViewNum.text = illust.total_view.toString()
                bookmarkedUserNum.text = illust.total_bookmarks.toString()
                san.text = illust.sanity_level.toString()
                if (illust.sanity_level > 5) {
                    san.setTextColor(Color.RED)
                }
                if (illust.illust_ai_type > 0) {
                    AIText.visibility = View.VISIBLE
                    AILevel.text = AIType.entries[illust.illust_ai_type].toString()
                    if (illust.illust_ai_type == 2)
                        AILevel.setTextColor(Color.RED)
                }
            }
            // captionTextView.autoLinkMask = Linkify.WEB_URLS
            val colorPrimary = ThemeUtil.getColorPrimary(mContext)
            val badgeTextColor = ThemeUtil.getColorHighlight(mContext)
            if (illust.user.is_followed) {
                binding.imageviewUserPicX.setBorderColor(badgeTextColor)
            } else {
                binding.imageviewUserPicX.setBorderColor(colorPrimary)
            }
            binding.imageviewUserPicX.setOnLongClickListener {
                mUserPicLongClick.invoke()
                true
            }
            binding.imageviewUserPicX.setOnClickListener {
                val options = if (appSettings.animation) {
                    ActivityOptions.makeSceneTransitionAnimation(
                        mContext as Activity,
                        Pair(binding.imageviewUserPicX, "shared_element_container")//"userimage")
                    ).toBundle()
                } else null
                UserMActivity.start(mContext, illust.user, options)
            }
            binding.textviewCaption.text = Html.fromHtml(illust.caption.ifBlank { "~" })
            Linkify.addLinks(binding.textviewCaption, Linkify.WEB_URLS)
            CrashHandler.instance.d("url", binding.textviewCaption.urls.toString())
            binding.textviewCaption.movementMethod = LinkMovementMethod.getInstance()

            binding.btnViewRelated.setOnClickListener {
                pictureXViewModel.getRelated()
            }
            //TODO: get real comment count
            // binding.textviewViewComment.text = "${binding.textviewViewComment.text}(${illust.total_comments})"
            binding.btnViewComment.setOnClickListener {
                mViewCommentListen.invoke()
            }
            binding.textviewBookmarked.setOnClickListener {
                UsersFragment.start(mContext, illust.id)
            }
            binding.bookmarkedUserNum.setOnClickListener {
                binding.textviewBookmarked.callOnClick()
            }
            val translateIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent(Intent.ACTION_PROCESS_TEXT)
                    .putExtra(Intent.EXTRA_PROCESS_TEXT, binding.textviewCaption.text.toString())
                    .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            } else {
                Intent(Intent.ACTION_SEND)
                    .putExtra(Intent.EXTRA_TEXT, binding.textviewCaption.text.toString())
            }.setType("text/plain").setPackage("com.google.android.apps.translate")
            val canTranslate = illust.caption.isNotBlank() &&
                translateIntent.resolveActivity(mContext.packageManager) != null
            binding.btnTranslate.isVisible = canTranslate
            binding.btnTranslate.setOnClickListener {
                mContext.startActivity(translateIntent)
            }

            binding.tagGroup.removeAllViews()
            illust.tags.forEach { tag ->
                val chip = Chip(mContext).apply {
                    text = "#${tag.name}"
                    setEnsureMinTouchTargetSize(false)
                    if (!tag.translated_name.isNullOrBlank()) {
                        text = "$text|${tag.translated_name}"
                    }
                    if (tag.name == "R-18" || tag.name == "R-18G") {
                        setTextColor(Color.RED)
                    }
                    setOnClickListener {
                        SearchActivity.start(mContext, tag.name)
                    }
                    setOnLongClickListener {
                        showBlockTagDialog(mContext, tag)
                        true
                    }
                }
                binding.tagGroup.addView(chip)
            }
            binding.imagebuttonShare.setOnClickListener {
                val textIntent = Intent(Intent.ACTION_SEND)
                textIntent.type = "text/plain"
                textIntent.putExtra(
                    Intent.EXTRA_TEXT,
                    "https://www.pixiv.net/artworks/${illust.id}"
                )
                mContext.startActivity(
                    Intent.createChooser(
                        textIntent,
                        mContext.getString(R.string.share)
                    )
                )
            }
            refreshDownloadIndicator()
            if (illust.type == "ugoira") {
                // gif
                binding.imagebuttonDownload.setOnClickListener {
                    //TODO: separate logic
                    gifPlay.callOnClick()
                    showGIFDialog(illust)
                }
            } else {
                binding.imagebuttonDownload.setOnClickListener {
                    mContext.withDownloadRoot { Works.imageDownloadAll(illust) }
                }
            }
            binding.imagebuttonDownload.setOnLongClickListener {
                // show detail of illust
                MaterialDialogs(mContext).show {
                    setMessage(illust.toDetailString(false))
                    setTitle("Detail")
                    confirmButton()
                }
                true
            }
        }

        private fun showBlockTagDialog(mContext: Context, t: Tag) {
            MaterialDialogs(mContext).show {
                setTitle(R.string.add_to_block_tag_list)
                confirmButton { _, _ ->
                    runBlocking {
                        BlockViewModel.insertBlockTag(
                            BlockTagEntity(
                                name = t.name,
                                translateName = t.translated_name ?: ""
                            )
                        )
                    }
                }
                cancelButton()
            }
        }
    }

    private class RelatedHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        val recyclerview = itemView.findViewById<RecyclerView>(R.id.recyclerview_related)!!
        fun updateWithPage(works: SquareMediumAdapter, footer: PagerFooterAdapter, mContext: Context) {
            if (recyclerview.adapter != null) return
            val columns = 1 + 2 * mContext.resources.configuration.orientation
            val layoutManager = GridLayoutManager(mContext, columns)
            layoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int) = if (position >= works.itemCount) columns else 1
            }
            recyclerview.layoutManager = layoutManager
            recyclerview.adapter = ConcatAdapter(works, footer)
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        when (viewType) {
            ITEM_TYPE.ITEM_TYPE_PICTURE.ordinal -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.view_picturex_item, parent, false)
                return PictureViewHolder(view)
            }

            ITEM_TYPE.ITEM_TYPE_GIF.ordinal -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.view_picturex_surface_gif, parent, false)
                return SurfaceGifViewHolder(view)
            }

            ITEM_TYPE.ITEM_TYPE_BLANK.ordinal -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.view_picturex_blank, parent, false)
                return BlankViewHolder(view)
            }

            ITEM_TYPE.ITEM_TYPE_RELATED.ordinal -> {
                val view = LayoutInflater.from(parent.context)
                    .inflate(R.layout.view_picturex_related, parent, false)
                return RelatedHolder(view)
            }

            else -> {
                val binding = ViewPicturexDetailBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
                return DetailViewHolder(binding)
            }
        }
    }

    class BlankViewHolder(view: View) : RecyclerView.ViewHolder(view)

    override fun getItemViewType(position: Int): Int {
        return when (position) {
            imageUrls.size -> ITEM_TYPE.ITEM_TYPE_DETAIL.ordinal
            imageUrls.size + 1 -> ITEM_TYPE.ITEM_TYPE_RELATED.ordinal
            imageUrls.size + 2 -> ITEM_TYPE.ITEM_TYPE_BLANK.ordinal

            else -> {
                if (data.type != "ugoira") {
                    ITEM_TYPE.ITEM_TYPE_PICTURE.ordinal
                } else {
                    ITEM_TYPE.ITEM_TYPE_GIF.ordinal
                }
            }
        }
    }

    enum class ITEM_TYPE {
        ITEM_TYPE_PICTURE,
        ITEM_TYPE_BLANK,
        ITEM_TYPE_DETAIL,
        ITEM_TYPE_RELATED,
        ITEM_TYPE_GIF
    }

    override fun getItemCount() = imageUrls.size + 3

    fun refreshDownloadIndicator(recyclerView: RecyclerView) {
        (recyclerView.findViewHolderForAdapterPosition(imageUrls.size) as? DetailViewHolder)
            ?.refreshDownloadIndicator()
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val position = holder.bindingAdapterPosition
        when (holder) {
            is PictureViewHolder -> setPicViewHolder(holder, position, mContext)

            is SurfaceGifViewHolder -> setGifViewHolder(holder, position)

            is DetailViewHolder -> holder.updateWithPage(
                mContext, data,
                mViewCommentListen,
                mUserPicLongClick
            )

            is RelatedHolder -> {
                holder.updateWithPage(relatedPictureAdapter, relatedFooterAdapter, mContext)
            }
        }
    }

    private fun setPicViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
        mContext: Context
    ) {
        val mainImage = holder.itemView.findViewById<ImageView>(R.id.imageview_pic)
        if (mContext.resources.configuration.orientation == ORIENTATION_LANDSCAPE) {
            mainImage.maxHeight = screenHeightPx()
            //mainImage.scaleType = ImageView.ScaleType.CENTER_INSIDE
            //TODO: check wh ratio and span size
        }
        val saved = Works.downloadedUri(data, position)
        Glide.with(mContext).load(saved ?: imageUrls[position])
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .run {
                if (position == 0) {
                    val minPercentage = min(1024f / data.width, 1024f / data.height)
                    thumbnail(
                        Glide.with(mContext).load(imageThumbnail)
                            .override(
                                (minPercentage * data.width).roundToInt(),
                                (minPercentage * data.height).roundToInt()
                            )
                            .centerCrop() // necessary for preventing image distortion after loading
                            .listener(object : RequestListener<Drawable> {

                                override fun onLoadFailed(
                                    e: GlideException?,
                                    model: Any?,
                                    target: Target<Drawable>,
                                    isFirstResource: Boolean
                                ): Boolean {
                                    mOnLoadListen.invoke()
                                    //(mContext as FragmentActivity).supportStartPostponedEnterTransition()
                                    return false
                                }

                                override fun onResourceReady(
                                    resource: Drawable,
                                    model: Any,
                                    target: Target<Drawable>,
                                    dataSource: DataSource,
                                    isFirstResource: Boolean
                                ): Boolean {
                                    mOnLoadListen.invoke()
                                    //(mContext as FragmentActivity).supportStartPostponedEnterTransition()
                                    return false
                                }
                            })
                    )
                } else this
            }
            .transition(withCrossFade())
            .into(mainImage)
        // show detail of illust
        mainImage.setOnLongClickListener {
            MaterialDialogs(mContext).show {
                setTitle(R.string.saveselectpic1)
                setMessage(data.toDetailString())
                confirmButton { _, _ ->
                    val illust = data
                    mContext.withDownloadRoot { Works.imageDownloadParts(illust, listOf(position)) }
                }
                cancelButton()
                if (data.meta.size > 1) {
                    setNeutralButton(R.string.multichoicesave) { _, _ ->
                        val mSelectedItems = ArrayList<Int>() // Where we track the selected items
                        val showList = data.meta.indices.map { it.toString() }.toTypedArray()
                        //all elements initialized to false
                        val boolList = BooleanArray(showList.size)
                        MaterialDialogs(mContext).show {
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
                                    mContext.withDownloadRoot {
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
            ZoomFragment.start(mContext, position, pictureXViewModel.illustDetail.value!!)
        }
        if (position == 0 && appSettings.animation) {
            mainImage.transitionName = "mainimage"
        }
        (mContext as FragmentActivity).supportStartPostponedEnterTransition()
    }


    fun setUserDataIsFollowed(it: Boolean) {
        data.user.is_followed = it
        notifyItemChanged(imageUrls.size)
    }

    // ---- GIF ----
    private fun setGifViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int
    ) {
        val binding = ViewPicturexSurfaceGifBinding.bind(holder.itemView)
        gifProgressBar = binding.progressbarGif
        gifPlay = binding.imageviewPlay

        imageViewGif = binding.imageviewGif
        val s = (data.height.toFloat() / data.width.toFloat())
        holder.itemView.post {
            val finalHeight = s * holder.itemView.width.toFloat()
            binding.container.apply {
                layoutParams = layoutParams.apply {
                    width = FrameLayout.LayoutParams.MATCH_PARENT
                    height = finalHeight.toInt()
                }
            }
            imageViewGif!!.layoutParams = imageViewGif!!.layoutParams.apply {
                width = FrameLayout.LayoutParams.MATCH_PARENT
                height = finalHeight.toInt()
            }
        }
        Glide.with(mContext).load(imageUrls[position])
            .placeholder(if (position % 2 == 1) R.color.transparent else R.color.halftrans)
            .transition(withCrossFade()).listener(object : RequestListener<Drawable> {
                override fun onLoadFailed(
                    e: GlideException?,
                    model: Any?,
                    target: Target<Drawable>,
                    isFirstResource: Boolean
                ): Boolean {
                    mOnLoadListen.invoke()
//                    if (position == 0) {
//                        (mContext as FragmentActivity).supportStartPostponedEnterTransition()
//                    }
                    return false
                }

                override fun onResourceReady(
                    resource: Drawable,
                    model: Any,
                    target: Target<Drawable>,
                    dataSource: DataSource,
                    isFirstResource: Boolean
                ): Boolean {
                    mOnLoadListen.invoke()
//                    if (position == 0) {
//                        (mContext as FragmentActivity).supportStartPostponedEnterTransition()
//                    }
                    return false
                }
            })
            .into(binding.preview)
        previewImageView = binding.preview
        imageViewGif!!.setOnLongClickListener {
            if (gifProgressBar?.visibility != View.VISIBLE) {
                showGIFDialog(data)
            }
            true
        }
        gifPlay.setOnClickListener {
            if (gifPlay.visibility != View.GONE) {
                gifPlay.visibility = View.GONE
                Toasty.info(PxEZApp.instance, "Ugoira loading...")
                pictureXViewModel.loadUgoiraZip()
            }
        }
    }

    //Don't use lateinit as it will be called afte reconstruct
    private var gifProgressBar: CircularProgressIndicator? = null
    private lateinit var gifPlay: View
    var imageViewGif: AnimationView? = null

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
                )
            ) { _, index ->
                val model = pictureXViewModel
                mContext.withDownloadRoot {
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

    fun setProgress(progress: Int) {
        gifProgressBar?.setProgressCompat(progress, true)
    }

    private var previewImageView: ImageView? = null
    fun setProgressComplete(it: Boolean) {
        gifProgressBar?.visibility = View.GONE
        if (!it) {
            gifPlay.visibility = View.VISIBLE
            return
        }
        previewImageView?.visibility = View.GONE
        imageViewGif?.onStartListener { }
        imageViewGif?.onEndListener { }

        imageViewGif?.delayTime = pictureXViewModel.duration.toLong()
        imageViewGif?.startAnimation(pictureXViewModel.fileCachedZIP.path)
//        val result = File(PxEZApp.instance.cacheDir.path + File.separatorChar + data.id).listFiles()!!
//            .sortedWith { o1, o2 -> o1.name.compareTo(o2.name) }.map { it.path }
//        imageViewGif?.startAnimation(result)
    }

    private val relatedFooterAdapter = PagerFooterAdapter(pictureXViewModel::onLoadMoreRelated)

    private val relatedPictureAdapter = SquareMediumAdapter(R.layout.view_relatedpic_item) { view, illust, items ->
        val position = items.indexOfFirst { it.id == illust.id }
        if (position >= 0) {
            val options = if (appSettings.animation) {
                ActivityOptions.makeSceneTransitionAnimation(
                    mContext as Activity, Pair(view, "mainimage"),
                ).toBundle()
            } else null
            PictureActivity.start(
                mContext, items.map { it.id }.toIntArray(), position, squareThumbHint = true,
                options = options,
            )
        }
    }

    internal fun renderRelated(items: List<Illust>, state: PagerState<Illust>) {
        relatedPictureAdapter.submitList(items)
        relatedFooterAdapter.render(state)
    }
}
