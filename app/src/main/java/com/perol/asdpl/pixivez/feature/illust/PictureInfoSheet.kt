package com.perol.asdpl.pixivez.feature.illust

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.text.format.DateUtils
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.util.TypedValue
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.widget.PopupMenu
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.CommentsResponse
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewPicturexCommentsBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexDetailBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSheetBinding
import com.perol.asdpl.pixivez.feature.search.SearchActivity
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.user.UsersFragment
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dp
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.loadUserImage
import com.perol.asdpl.pixivez.util.UtilFunc.firstCommonTags
import java.text.NumberFormat
import java.text.ParseException
import java.text.SimpleDateFormat
import java.util.Locale
import com.google.android.material.R as MaterialR

internal class PictureInfoSheet(
    private val binding: ViewPicturexSheetBinding,
    private val activity: FragmentActivity,
    private val work: Illust,
    private val model: PictureXViewModel,
    private val openComments: () -> Unit,
    private val blockTag: (BlockTagEntity) -> Unit,
) {
    private val context = binding.root.context
    private val inflater = LayoutInflater.from(context)
    private val numberFormat = NumberFormat.getIntegerInstance()

    // RecyclerView needs its layout manager before the header views below inflate against it.
    private val grid = GridLayoutManager(context, 3).also { binding.infoList.layoutManager = it }
    private val caption = ViewPicturexDetailBinding.inflate(inflater, binding.infoList, false)
    private val captionText = HtmlCompat.fromHtml(work.caption, HtmlCompat.FROM_HTML_MODE_LEGACY)
    private val commentControls = ViewPicturexCommentsBinding.inflate(inflater, binding.infoList, false)
    private val commentsHeading = heading(R.string.detail_comments)
    private val related = PictureRelatedAdapter(activity, model::onLoadMoreRelated)
    private val comments =
        CommentAdapter(
            onCommentClick = { comment ->
                if (comment.comment.isNotBlank()) {
                    MaterialDialogs(context).show { setMessage(comment.comment) }
                }
            },
            onUserClick = { comment, view ->
                UserMActivity.start(context, comment.user.id, activity.sharedElementOptions(view))
            },
        )
    private val details = ConcatAdapter(SingleViewAdapter(caption.root))
    private val expandedAdapters =
        listOf(
            SingleViewAdapter(commentsHeading),
            comments,
            SingleViewAdapter(commentControls.root),
            SingleViewAdapter(heading(R.string.related)),
            related.grid,
            related.footer,
        )

    private var expanded = false
    private val scheduleRelatedLoad =
        binding.infoList.loadMoreNearEnd(
            preload = 6,
            canLoad = {
                val state = model.related.value
                expanded && state.loadState == LoadState.Idle && state.nextUrl != null
            },
            loadMore = model::onLoadMoreRelated,
        )

    init {
        bindHeader()
        bindCaption()
        commentControls.allComments.setOnClickListener { openComments() }
        commentControls.retryComments.setOnClickListener { model.loadComments(retry = true) }
        grid.spanSizeLookup =
            object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int =
                    if (details.getWrappedAdapterAndPosition(position).first === related.grid) 1 else grid.spanCount
            }
        binding.infoList.itemAnimator = null
        binding.infoList.adapter = details
    }

    private fun bindHeader() {
        with(binding) {
            authorName.text = work.user.name
            title.text = work.title
            loadUserImage(authorImage, work.user.profile_image_urls.medium)
            val openAuthor = {
                UserMActivity.start(context, work.user, activity.sharedElementOptions(authorImage))
            }
            authorImage.setOnClickListener { openAuthor() }
            authorName.setOnClickListener { openAuthor() }
            authorImage.setOnLongClickListener {
                model.likeUser()
                true
            }
            follow.setOnClickListener { model.likeUser() }
            share.setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, work.detailLink)
                context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
            }
            val translateIntent =
                Intent(Intent.ACTION_PROCESS_TEXT)
                    .setType("text/plain")
                    .setPackage("com.google.android.apps.translate")
                    .putExtra(Intent.EXTRA_PROCESS_TEXT, captionText.toString())
                    .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
            detailMenu.setOnClickListener {
                PopupMenu(context, detailMenu).apply {
                    menu.add(R.string.work_detail).setOnMenuItemClickListener {
                        MaterialDialogs(context).show {
                            setTitle(R.string.work_detail)
                            setMessage(work.toDetailString(showCaption = false))
                            confirmButton()
                        }
                        true
                    }
                    if (work.caption.isNotBlank() && translateIntent.resolveActivity(context.packageManager) != null) {
                        menu.add(R.string.translate).setOnMenuItemClickListener {
                            context.startActivity(translateIntent)
                            true
                        }
                    }
                    show()
                }
            }
        }
    }

    private fun bindCaption() {
        caption.caption.isVisible = work.caption.isNotBlank()
        caption.caption.text = captionText
        Linkify.addLinks(caption.caption, Linkify.WEB_URLS)
        caption.caption.movementMethod = LinkMovementMethod.getInstance()
        caption.date.text = formatCreateDate(context, work.create_date)
        caption.views.text = context.getString(R.string.detail_views, numberFormat.format(work.total_view))
        caption.bookmarks.text = context.getString(R.string.detail_bookmarks, numberFormat.format(work.total_bookmarks))
        caption.bookmarks.setOnClickListener { UsersFragment.start(context, work.id) }
        for (tag in work.tags) {
            val chip =
                Chip(context).apply {
                    text = tag.vis()
                    if (tag.name == "R-18" || tag.name == "R-18G") {
                        setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError))
                    }
                    setEnsureMinTouchTargetSize(false)
                    setOnClickListener { SearchActivity.start(context, tag.name) }
                    setOnLongClickListener {
                        confirmBlockTag(tag)
                        true
                    }
                }
            caption.tagGroup.addView(chip)
        }
    }

    private fun confirmBlockTag(tag: Tag) {
        MaterialDialogs(context).show {
            setTitle(R.string.add_to_block_tag_list)
            confirmButton { _, _ -> blockTag(BlockTagEntity(name = tag.name, translateName = tag.translated_name.orEmpty())) }
            cancelButton()
        }
    }

    private fun heading(label: Int) =
        TextView(context).apply {
            setText(label)
            val appearance = TypedValue()
            context.theme.resolveAttribute(MaterialR.attr.textAppearanceTitleSmall, appearance, true)
            setTextAppearance(appearance.resourceId)
            val margin = resources.getDimensionPixelSize(R.dimen.detail_control_margin)
            setPadding(margin, 12.dp, margin, 8.dp)
            ViewCompat.setAccessibilityHeading(this, true)
        }

    fun setExpanded(show: Boolean) {
        if (show == expanded) return
        expanded = show
        if (show) {
            expandedAdapters.forEach { details.addAdapter(it) }
            model.loadComments()
            model.getRelated()
            scheduleRelatedLoad()
        } else {
            expandedAdapters.forEach { details.removeAdapter(it) }
            binding.infoList.scrollToPosition(0)
        }
    }

    fun renderFollow(followed: Boolean) {
        binding.follow.setText(if (followed) R.string.following else R.string.follow)
        binding.authorImage.strokeColor =
            ColorStateList.valueOf(
                if (followed) context.workHighlightColor() else MaterialColors.getColor(binding.root, MaterialR.attr.colorOutlineVariant),
            )
    }

    fun renderComments(result: Result<CommentsResponse>?) {
        val page = result?.getOrNull()
        comments.submitList(page?.comments.orEmpty())
        commentsHeading.text =
            if (page == null) {
                context.getString(R.string.detail_comments)
            } else {
                context.getString(
                    R.string.detail_comment_count,
                    context.getString(R.string.detail_comments),
                    numberFormat.format(page.total_comments),
                )
            }
        commentControls.commentLoading.isVisible = result == null
        commentControls.retryComments.isVisible = result?.isFailure == true
        commentControls.noComments.isVisible = page?.comments?.isEmpty() == true
    }

    fun renderRelated(state: PagerState<Illust>) {
        val blockedUsers = BlockViewModel.getBlockUIDs()
        val blockedTags = BlockViewModel.getBlockTagString()
        val items =
            state.items
                .filterNot { it.user.id in blockedUsers || firstCommonTags(blockedTags, it.tags) != null }
                .distinctBy { it.id }
        related.render(items, state, scheduleRelatedLoad)
    }
}

internal val Illust.detailLink: String
    get() = "https://www.pixiv.net/artworks/$id"

/** pixiv sends ISO 8601 with an offset ("2026-02-01T09:51:23+09:00"); show it in the device's locale and zone. */
internal fun formatCreateDate(
    context: Context,
    iso: String,
): String {
    val millis =
        try {
            SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZZZZZ", Locale.US).parse(iso)?.time
        } catch (_: ParseException) {
            null
        } ?: return iso
    return DateUtils.formatDateTime(
        context,
        millis,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
    )
}
