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
import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Build
import android.text.Html
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.AIType
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewPicturexDetailBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.search.SearchActivity
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.user.UsersFragment
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.view.loadUserImage
import kotlinx.coroutines.runBlocking
import com.google.android.material.R as MaterialR

internal class PictureInfoAdapter(
    private val data: Illust,
    private val mContext: Context,
    private val onOpenRelated: () -> Unit,
    private val mViewCommentListen: () -> Unit,
    private val mUserPicLongClick: () -> Unit,
    private val onDownload: () -> Unit,
    private val onBookmarkTags: () -> Unit,
) : RecyclerView.Adapter<PictureInfoAdapter.DetailViewHolder>() {
    private object FollowChanged

    private object DownloadChanged

    private object ActionChanged

    private var fabAction = WorkAction.Bookmark
    private var bookmarked = data.is_bookmarked
    private var downloadState: WorkDownloadState? = null

    var userFollowed = data.user.is_followed
        set(value) {
            if (field == value) return
            field = value
            notifyItemChanged(0, FollowChanged)
        }

    fun bindFabAction(
        action: WorkAction,
        isBookmarked: Boolean,
    ) {
        if (fabAction == action && bookmarked == isBookmarked) return
        fabAction = action
        bookmarked = isBookmarked
        notifyItemChanged(0, ActionChanged)
    }

    fun bindDownloadState(state: WorkDownloadState?) {
        if (downloadState == state) return
        downloadState = state
        notifyItemChanged(0, DownloadChanged)
    }

    override fun getItemCount() = 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = DetailViewHolder(
        ViewPicturexDetailBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    )

    override fun onBindViewHolder(
        holder: DetailViewHolder,
        position: Int,
    ) = holder.updateWithPage(
        mContext,
        data,
        userFollowed,
        bookmarked,
        fabAction,
        downloadState,
        mViewCommentListen,
        mUserPicLongClick,
    )

    override fun onBindViewHolder(
        holder: DetailViewHolder,
        position: Int,
        payloads: List<Any>,
    ) {
        if (payloads.isEmpty()) {
            onBindViewHolder(holder, position)
            return
        }
        if (FollowChanged in payloads) holder.bindFollow(userFollowed)
        if (ActionChanged in payloads) holder.bindFabAction(fabAction, bookmarked)
        if (DownloadChanged in payloads) holder.bindDownloadState(downloadState)
    }

    inner class DetailViewHolder(
        private val binding: ViewPicturexDetailBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bindDownloadState(state: WorkDownloadState?) {
            val feedback = state.detailDownloadFeedback()
            val tint =
                when (state) {
                    WorkDownloadState.Done -> mContext.workHighlightColor()
                    WorkDownloadState.Failed -> MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorError)
                    else -> ThemeUtil.getTextColorPrimary(mContext)
                }
            binding.imagebuttonDownload.setIconResource(feedback.iconRes)
            binding.imagebuttonDownload.iconTint = ColorStateList.valueOf(tint)
            binding.downloadProgress.isIndeterminate = feedback.indeterminate
            binding.downloadProgress.isVisible = feedback.indeterminate || feedback.progressPercent != null
            feedback.progressPercent?.let { progress ->
                binding.downloadProgress.setProgressCompat(progress, true)
            }
            val description =
                feedback.stateDescriptionRes?.let { stringId ->
                    if (feedback.progressPercent == null) {
                        mContext.getString(stringId)
                    } else {
                        mContext.getString(stringId, feedback.progressPercent)
                    }
                }
            ViewCompat.setStateDescription(
                binding.imagebuttonDownload,
                description,
            )
        }

        fun bindFabAction(
            action: WorkAction,
            bookmarked: Boolean,
        ) {
            binding.imagebuttonBookmark.isChecked = bookmarked
            binding.imagebuttonBookmark.setIconResource(WorkAction.Bookmark.icon(bookmarked))
            binding.imagebuttonBookmark.iconTint =
                if (bookmarked) {
                    null
                } else {
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.imagebuttonBookmark, MaterialR.attr.colorOnSurfaceVariant),
                    )
                }
            binding.imagebuttonBookmark.contentDescription =
                mContext.getString(if (bookmarked) R.string.dislike else R.string.work_bookmark)
            binding.imagebuttonBookmark.isVisible = action != WorkAction.Bookmark
            binding.downloadActionContainer.isVisible = action != WorkAction.Download
            val canOpenBookmarkTags = !bookmarked
            val tooltip = if (canOpenBookmarkTags) mContext.getString(R.string.bookmark_tags) else null
            val bookmarkTagsListener =
                if (canOpenBookmarkTags) {
                    View.OnLongClickListener {
                        onBookmarkTags()
                        true
                    }
                } else {
                    null
                }
            listOf(binding.textviewBookmarked, binding.bookmarkedUserNum).forEach { view ->
                TooltipCompat.setTooltipText(view, tooltip)
                view.isLongClickable = canOpenBookmarkTags
                view.setOnLongClickListener(bookmarkTagsListener)
            }
        }

        @SuppressLint("SetTextI18n")
        fun updateWithPage(
            mContext: Context,
            illust: Illust,
            userFollowed: Boolean,
            bookmarked: Boolean,
            fabAction: WorkAction,
            downloadState: WorkDownloadState?,
            mViewCommentListen: () -> Unit,
            mUserPicLongClick: () -> Unit,
        ) {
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
                    san.setTextColor(MaterialColors.getColor(san, androidx.appcompat.R.attr.colorError))
                }
                if (illust.illust_ai_type > 0) {
                    AIText.visibility = View.VISIBLE
                    AILevel.text = AIType.entries[illust.illust_ai_type].toString()
                    if (illust.illust_ai_type == 2) {
                        AILevel.setTextColor(MaterialColors.getColor(AILevel, androidx.appcompat.R.attr.colorError))
                    }
                }
            }
            bindFollow(userFollowed)
            binding.imageviewUserPicX.setOnLongClickListener {
                mUserPicLongClick.invoke()
                true
            }
            binding.imageviewUserPicX.setOnClickListener {
                val options =
                    if (appSettings.animation) {
                        ActivityOptions
                            .makeSceneTransitionAnimation(
                                mContext as Activity,
                                Pair(binding.imageviewUserPicX, "shared_element_container"), // "userimage")
                            ).toBundle()
                    } else {
                        null
                    }
                UserMActivity.start(mContext, illust.user, options)
            }
            binding.textviewCaption.text = Html.fromHtml(illust.caption.ifBlank { "~" })
            Linkify.addLinks(binding.textviewCaption, Linkify.WEB_URLS)
            binding.textviewCaption.movementMethod = LinkMovementMethod.getInstance()

            binding.btnViewRelated.setOnClickListener {
                onOpenRelated()
            }
            binding.btnViewComment.setOnClickListener {
                mViewCommentListen.invoke()
            }
            binding.textviewBookmarked.setOnClickListener {
                UsersFragment.start(mContext, illust.id)
            }
            binding.bookmarkedUserNum.setOnClickListener {
                binding.textviewBookmarked.callOnClick()
            }
            val translateIntent =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    Intent(Intent.ACTION_PROCESS_TEXT)
                        .putExtra(Intent.EXTRA_PROCESS_TEXT, binding.textviewCaption.text.toString())
                        .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
                } else {
                    Intent(Intent.ACTION_SEND)
                        .putExtra(Intent.EXTRA_TEXT, binding.textviewCaption.text.toString())
                }.setType("text/plain").setPackage("com.google.android.apps.translate")
            val canTranslate =
                illust.caption.isNotBlank() &&
                    translateIntent.resolveActivity(mContext.packageManager) != null
            binding.btnTranslate.isVisible = canTranslate
            binding.btnTranslate.setOnClickListener {
                mContext.startActivity(translateIntent)
            }

            binding.tagGroup.removeAllViews()
            illust.tags.forEach { tag ->
                val chip =
                    Chip(mContext).apply {
                        setEnsureMinTouchTargetSize(false)
                        text = "#${tag.name}"
                        if (!tag.translated_name.isNullOrBlank()) {
                            text = "$text|${tag.translated_name}"
                        }
                        if (tag.name == "R-18" || tag.name == "R-18G") {
                            setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError))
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
            binding.imagebuttonBookmark.setOnClickListener { WorkActions.toggleBookmark(illust) }
            binding.imagebuttonBookmark.setOnLongClickListener {
                WorkActions.bookmark(illust, forcePrivate = true)
                true
            }
            binding.imagebuttonShare.setOnClickListener {
                val textIntent = Intent(Intent.ACTION_SEND)
                textIntent.type = "text/plain"
                textIntent.putExtra(
                    Intent.EXTRA_TEXT,
                    "https://www.pixiv.net/artworks/${illust.id}",
                )
                mContext.startActivity(
                    Intent.createChooser(
                        textIntent,
                        mContext.getString(R.string.share),
                    ),
                )
            }
            binding.imagebuttonDownload.setOnClickListener { onDownload() }
            binding.imagebuttonDownload.setOnLongClickListener { showWorkDetails(illust) }
            binding.textview11.setOnLongClickListener {
                showWorkDetails(illust)
            }
            bindFabAction(fabAction, bookmarked)
            bindDownloadState(downloadState)
        }

        fun bindFollow(followed: Boolean) {
            val tint = if (followed) mContext.workHighlightColor() else ThemeUtil.getColorPrimary(mContext)
            binding.imageviewUserPicX.strokeColor = ColorStateList.valueOf(tint)
        }

        private fun showWorkDetails(illust: Illust): Boolean {
            MaterialDialogs(mContext).show {
                setMessage(illust.toDetailString(false))
                setTitle("Detail")
                confirmButton()
            }
            return true
        }

        private fun showBlockTagDialog(
            mContext: Context,
            t: Tag,
        ) {
            MaterialDialogs(mContext).show {
                setTitle(R.string.add_to_block_tag_list)
                confirmButton { _, _ ->
                    runBlocking {
                        BlockViewModel.insertBlockTag(
                            BlockTagEntity(
                                name = t.name,
                                translateName = t.translated_name ?: "",
                            ),
                        )
                    }
                }
                cancelButton()
            }
        }
    }
}
