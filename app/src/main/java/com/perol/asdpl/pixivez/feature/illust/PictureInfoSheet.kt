package com.perol.asdpl.pixivez.feature.illust

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.text.format.DateUtils
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.LayoutInflater
import android.view.TouchDelegate
import android.view.View
import androidx.core.text.HtmlCompat
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewPicturexDetailBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSheetBinding
import com.perol.asdpl.pixivez.feature.search.SearchRouter
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.user.UsersFragment
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.loadUserImage
import com.perol.asdpl.pixivez.util.ClipBoardUtil
import com.perol.asdpl.pixivez.util.UtilFunc.firstCommonTags
import java.text.NumberFormat
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import com.google.android.material.R as MaterialR

internal class PictureInfoSheet(
    private val binding: ViewPicturexSheetBinding,
    private val activity: FragmentActivity,
    private val work: Illust,
    private val model: PictureXViewModel,
    private val openComments: () -> Unit,
    private val expand: () -> Unit,
    private val blockTag: (BlockTagEntity) -> Unit,
) {
    private val context = binding.root.context
    private val inflater = LayoutInflater.from(context)
    private val numberFormat = NumberFormat.getIntegerInstance()

    @OptIn(ExperimentalTime::class)
    private val createdAt = Instant.parseOrNull(work.create_date)?.toEpochMilliseconds()

    // RecyclerView needs its layout manager before the header views below inflate against it.
    private val grid = GridLayoutManager(context, 3).also { binding.infoList.layoutManager = it }
    private val caption = ViewPicturexDetailBinding.inflate(inflater, binding.infoList, false)
    private val captionText = HtmlCompat.fromHtml(work.caption, HtmlCompat.FROM_HTML_MODE_LEGACY)
    private val autoLoad = appSettings.autoLoadRelatedWorks
    private val related = PictureRelatedAdapter(activity) { model.onRelated(RelatedLoadTrigger.Footer, autoLoad) }
    private val details = ConcatAdapter(SingleViewAdapter(caption.root), related.grid, related.footer)
    private var expanded = false
    private var pendingRelatedScroll = false
    private val scheduleRelatedLoad =
        binding.infoList.loadMoreNearEnd(
            preload = 6,
            canLoad = {
                val state = model.related.value
                autoLoad && expanded && state.loadState == LoadState.Idle && state.nextUrl != null
            },
            loadMore = { model.onRelated(RelatedLoadTrigger.NearEnd, autoLoad) },
        )

    init {
        bindHeader()
        bindCaption()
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
            authorName.text = createdAt?.let {
                context.getString(
                    R.string.detail_author_time,
                    work.user.name,
                    DateUtils.getRelativeTimeSpanString(it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS),
                )
            } ?: work.user.name
            bookmarks.text = numberFormat.format(work.total_bookmarks)
            bookmarks.contentDescription = context.getString(R.string.detail_bookmarks, bookmarks.text)
            bookmarks.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_bookmark_count, 0, 0, 0)
            bookmarks.setOnClickListener { UsersFragment.start(context, work.id) }
            (bookmarks.parent as View).addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> expandBookmarksTarget() }
            views.text = numberFormat.format(work.total_view)
            views.contentDescription = context.getString(R.string.detail_views, views.text)
            views.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_visibility, 0, 0, 0)
            date.text = createdAt?.let {
                DateUtils.formatDateTime(
                    context,
                    it,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_NUMERIC_DATE or
                        DateUtils.FORMAT_SHOW_TIME,
                )
            } ?: work.create_date
            date.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_date, 0, 0, 0)
            if (work.width > 0 && work.height > 0) {
                resolution.isVisible = true
                resolution.text = context.getString(R.string.detail_resolution, work.width, work.height)
                resolution.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_resolution, 0, 0, 0)
            }
            title.text = work.title
            loadUserImage(authorImage, work.user.profile_image_urls.medium)
            val openAuthor = {
                UserMActivity.start(context, work.user, activity.sharedElementOptions(authorImage))
            }
            authorImage.setOnClickListener { openAuthor() }
            authorName.setOnClickListener { openAuthor() }
            authorImage.setOnLongClickListener {
                val wasFollowing = model.followUser.value
                val wasPrivate = model.privateFollow.value
                model.likeUser(showReminder = false) {
                    if (!binding.root.isAttachedToWindow) return@likeUser
                    FeedbackKind.Follow.show {
                        val message = if (wasFollowing) R.string.detail_unfollowed else R.string.detail_followed
                        Snackbar
                            .make(binding.root, context.getString(message, work.user.name), Snackbar.LENGTH_LONG)
                            .setAction(R.string.undo) {
                                if (wasFollowing) {
                                    model.setFollowPrivacy(wasPrivate, showReminder = false)
                                } else {
                                    model.unfollowUser(showReminder = false)
                                }
                            }.show()
                    }
                }
                true
            }
            follow.setOnClickListener { model.likeUser() }
            share.setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, work.detailLink)
                context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
            }
            share.setOnLongClickListener {
                ClipBoardUtil.putTextIntoClipboard(context, work.detailLink)
                true
            }
            follow.setOnLongClickListener {
                val options =
                    arrayOf(
                        context.getString(R.string.detail_follow_public),
                        context.getString(R.string.detail_follow_private),
                    )
                MaterialDialogs(context).show {
                    setItems(options) { _, selected -> model.setFollowPrivacy(privateFollow = selected == 1) }
                }
                true
            }
        }
    }

    /**
     * Gives the bookmark count a full touch target through the action row without making the metadata row taller.
     * The target stays inside the metadata area, so it never reaches the action buttons.
     */
    private fun expandBookmarksTarget() {
        val row = binding.actionRow
        val meta = binding.bookmarks.parent as View
        val count = binding.bookmarks
        val size = context.resources.getDimensionPixelSize(MaterialR.dimen.mtrl_min_touch_target_size)
        val horizontal = touchTargetSpan(meta.left + count.left, meta.left + count.right, size, meta.left, meta.right)
        val vertical = touchTargetSpan(meta.top + count.top, meta.top + count.bottom, size, 0, row.height)
        val bounds = Rect(horizontal.first, vertical.first, horizontal.last, vertical.last)
        row.touchDelegate = TouchDelegate(bounds, count)
    }

    private fun bindCaption() {
        caption.caption.isVisible = work.caption.isNotBlank()
        caption.caption.text = captionText
        Linkify.addLinks(caption.caption, Linkify.WEB_URLS)
        caption.caption.movementMethod = LinkMovementMethod.getInstance()
        caption.related.setOnClickListener {
            pendingRelatedScroll = true
            model.onRelated(RelatedLoadTrigger.UserTap, autoLoad)
            expand()
            scrollToRelated()
        }
        caption.comments.setOnClickListener { openComments() }
        if (work.total_comments > 0 && work.total_comments < 1000) {
            caption.comments.text =
                context.getString(R.string.detail_comments_count, caption.comments.text, numberFormat.format(work.total_comments))
        }
        val translateIntent =
            Intent(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .setPackage("com.google.android.apps.translate")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, captionText.toString())
                .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        if (captionText.isNotBlank() && translateIntent.resolveActivity(context.packageManager) != null) {
            caption.translate.isVisible = true
            caption.translate.setOnClickListener { context.startActivity(translateIntent) }
        }
        for (tag in work.tags) {
            val chip =
                Chip(context).apply {
                    text = tag.vis()
                    if (tag.name == "R-18" || tag.name == "R-18G") {
                        setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError))
                    }
                    setEnsureMinTouchTargetSize(false)
                    setOnClickListener { SearchRouter.startWordSearch(activity, tag.name) }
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

    fun setExpanded(show: Boolean) {
        if (show == expanded) return
        expanded = show
        if (show) {
            model.onRelated(RelatedLoadTrigger.BodyVisible, autoLoad)
            scrollToRelated()
            scheduleRelatedLoad()
        } else {
            binding.infoList.scrollToPosition(0)
        }
    }

    private fun scrollToRelated() {
        if (!expanded || !pendingRelatedScroll || related.grid.itemCount + related.footer.itemCount == 0) return
        pendingRelatedScroll = model.related.value.loadState == LoadState.LoadingFirst
        grid.scrollToPositionWithOffset(1, 0)
    }

    fun renderFollow(
        followed: Boolean,
        privateFollow: Boolean,
    ) {
        val (icon, description) =
            when {
                !followed -> R.drawable.ic_detail_add_person to R.string.follow
                privateFollow -> R.drawable.ic_detail_private_follow to R.string.following_private
                else -> R.drawable.ic_done_black to R.string.following
            }
        binding.follow.setIconResource(icon)
        binding.follow.contentDescription = context.getString(description)
        binding.authorImage.strokeColor =
            ColorStateList.valueOf(
                if (followed) context.workHighlightColor() else MaterialColors.getColor(binding.root, MaterialR.attr.colorOutlineVariant),
            )
    }

    fun renderRelated(state: PagerState<Illust>) {
        val blockedUsers = BlockViewModel.getBlockUIDs()
        val blockedTags = BlockViewModel.getBlockTagString()
        val items =
            state.items
                .filterNot { it.user.id in blockedUsers || firstCommonTags(blockedTags, it.tags) != null }
                .distinctBy { it.id }
        related.render(items, state, autoLoad) {
            scrollToRelated()
            scheduleRelatedLoad()
        }
    }
}

internal val Illust.detailLink: String
    get() = "https://www.pixiv.net/artworks/$id"

/**
 * Grows the span from edge [start] to edge [end] to at least [size], centred and kept within [min, max] when there is
 * room. Returns the new edges as `first..last`.
 */
internal fun touchTargetSpan(
    start: Int,
    end: Int,
    size: Int,
    min: Int,
    max: Int,
): IntRange {
    if (end - start >= size) return start..end
    var from = start - (size - (end - start)) / 2
    var to = from + size
    if (from < min) {
        from = min
        to = min + size
    }
    if (to > max) {
        to = max
        from = maxOf(min, max - size)
    }
    return from..to
}
