package com.perol.asdpl.pixivez.feature.illust

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.text.format.DateUtils
import android.text.method.LinkMovementMethod
import android.text.util.Linkify
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.text.HtmlCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewDetailTagBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexDetailBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexSheetBinding
import com.perol.asdpl.pixivez.feature.search.SearchRouter
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.user.UsersFragment
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Snackbars
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.MultiTouchDelegate
import com.perol.asdpl.pixivez.ui.common.view.TouchBox
import com.perol.asdpl.pixivez.ui.common.view.expandTouchTargets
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
    private val autoLoad = appSettings.relatedAutoLoad
    private val related = PictureRelatedAdapter(activity) { model.onRelated(RelatedLoadTrigger.Footer, autoLoad) }
    private val details = ConcatAdapter(SingleViewAdapter(caption.root), related.grid, related.footer)
    private var expanded = false
    private var pendingRelatedScroll = false
    private val scheduleRelatedLoad =
        binding.infoList.loadMoreNearEnd(
            preload = 6,
            canLoad = {
                val state = model.related.value
                autoLoad == RelatedAutoLoad.All && expanded && state.loadState == LoadState.Idle && state.nextUrl != null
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
            authorName.text = work.user.name
            bookmarks.text = numberFormat.format(work.total_bookmarks)
            bookmarks.contentDescription = context.getString(R.string.detail_bookmarks, bookmarks.text)
            bookmarks.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_bookmark_count, 0, 0, 0)
            bookmarks.setOnClickListener { UsersFragment.start(context, work.id) }
            metadata.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                extendTouchAreas(actionRow, metadata, listOf(bookmarks, views, aiGenerated, sanity, date, resolution))
            }
            authorRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                extendTouchAreas(authorRow, authorText, listOf(title, authorName, workId))
            }
            for (entry in listOf(title, views, aiGenerated, sanity, date, resolution)) {
                entry.setOnClickListener { showWorkDetails() }
            }
            views.text = numberFormat.format(work.total_view)
            views.contentDescription = context.getString(R.string.detail_views, views.text)
            views.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_visibility, 0, 0, 0)
            bindMetadata()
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
                        Snackbars
                            .make(context.getString(message, work.user.name), Snackbar.LENGTH_LONG)
                            ?.setAction(R.string.undo) {
                                if (wasFollowing) {
                                    model.setFollowPrivacy(wasPrivate, showReminder = false)
                                } else {
                                    model.unfollowUser(showReminder = false)
                                }
                            }?.show()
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

    private fun bindMetadata() {
        with(binding) {
            aiGenerated.isVisible = work.isAIGenerated
            aiGenerated.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_ai, 0, 0, 0)
            // The app's sanity scale (sanity level + R-18 level) is the one its SAN protection setting filters by.
            sanity.text = context.getString(R.string.detail_sanity, work.sanity)
            sanity.contentDescription = context.getString(R.string.detail_sanity_description, work.sanity)
            sanity.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_sanity, 0, 0, 0)
            if (work.isR18) {
                val error = ColorStateList.valueOf(MaterialColors.getColor(sanity, androidx.appcompat.R.attr.colorError))
                sanity.setTextColor(error)
                TextViewCompat.setCompoundDrawableTintList(sanity, error)
            }
            val id = work.id.toString()
            workId.text = id
            workId.contentDescription = context.getString(R.string.detail_work_id, id)
            workId.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_detail_id, 0, 0, 0)
            workId.setOnClickListener { showWorkDetails() }
            workId.setOnLongClickListener {
                ClipBoardUtil.putTextIntoClipboard(context, id)
                true
            }
            ViewCompat.replaceAccessibilityAction(
                workId,
                AccessibilityActionCompat.ACTION_LONG_CLICK,
                context.getString(R.string.detail_copy_work_id),
            ) { _, _ -> workId.performLongClick() }
        }
    }

    private fun showWorkDetails() {
        MaterialDialogs(context).show {
            setTitle(R.string.work_detail)
            setMessage(work.toDetailString())
            confirmButton()
        }
    }

    /**
     * Gives the shown [targets] full touch targets through [host] without making the header taller. The targets stay
     * inside [area] horizontally and inside [host] vertically, so they never reach the buttons beside them, and never
     * overlap.
     */
    private fun extendTouchAreas(
        host: ViewGroup,
        area: View,
        targets: List<View>,
    ) {
        val shown = targets.filter { it.isVisible && it.width > 0 }
        val size = context.resources.getDimensionPixelSize(MaterialR.dimen.mtrl_min_touch_target_size)
        val bounds = Rect(0, 0, area.width, area.height).also { host.offsetDescendantRectToMyCoords(area, it) }
        val boxes =
            shown.map { view ->
                Rect(0, 0, view.width, view.height)
                    .also { host.offsetDescendantRectToMyCoords(view, it) }
                    .let { TouchBox(it.left, it.top, it.right, it.bottom) }
            }
        val grown = expandTouchTargets(boxes, size, TouchBox(bounds.left, 0, bounds.right, host.height))
        host.touchDelegate =
            MultiTouchDelegate(host, grown.zip(shown) { box, view -> Rect(box.left, box.top, box.right, box.bottom) to view })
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
        caption.tagGroup.isVisible = work.tags.isNotEmpty()
        for (tag in work.tags) {
            val chip =
                ViewDetailTagBinding.inflate(inflater, caption.tagGroup, false).root.apply {
                    text = tag.vis()
                    if (tag.name == "R-18" || tag.name == "R-18G") {
                        setTextColor(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorError))
                    }
                    setOnClickListener { SearchRouter.startWordSearch(activity, tag.name) }
                    setOnLongClickListener {
                        showTagInfo(tag)
                        true
                    }
                    ViewCompat.replaceAccessibilityAction(
                        this,
                        AccessibilityActionCompat.ACTION_LONG_CLICK,
                        context.getString(R.string.detail_tag_info),
                    ) { _, _ -> performLongClick() }
                }
            caption.tagGroup.addView(chip)
        }
        caption.tagGroup.packTags()
    }

    private fun showTagInfo(tag: Tag) {
        MaterialDialogs(context).show {
            setTitle(R.string.detail_tag_info)
            setMessage(tag.vis("\n"))
            setNeutralButton(android.R.string.copy) { _, _ -> ClipBoardUtil.putTextIntoClipboard(context, tag.name) }
            confirmButton(R.string.add_to_block_tag_list) { _, _ ->
                blockTag(BlockTagEntity(name = tag.name, translateName = tag.translated_name.orEmpty()))
            }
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
        related.render(items, state, loadsMoreOnScroll = autoLoad == RelatedAutoLoad.All) {
            scrollToRelated()
            scheduleRelatedLoad()
        }
    }
}

internal val Illust.detailLink: String
    get() = "https://www.pixiv.net/artworks/$id"
