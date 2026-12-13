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

package com.perol.asdpl.pixivez.feature.illust.list

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.selection.SelectionTracker
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.download.WorkDownloads
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.illust.ActionFeedback
import com.perol.asdpl.pixivez.feature.illust.ActionSource
import com.perol.asdpl.pixivez.feature.illust.WorkActions
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.ui.common.dp
import com.perol.asdpl.pixivez.ui.common.view.PixelationTransformation
import com.perol.asdpl.pixivez.ui.common.view.ResizeTransformation

internal enum class GridPayload { Actions, WorkReference, Visibility, Style, Download }

internal object IllustGridDiff : DiffUtil.ItemCallback<WorkRow>() {
    override fun areItemsTheSame(
        oldItem: WorkRow,
        newItem: WorkRow,
    ) = oldItem.illust.id == newItem.illust.id

    override fun areContentsTheSame(
        oldItem: WorkRow,
        newItem: WorkRow,
    ) = oldItem.illust === newItem.illust && oldItem == newItem

    override fun getChangePayload(
        oldItem: WorkRow,
        newItem: WorkRow,
    ): Any? {
        val oldWork = oldItem.illust
        val newWork = newItem.illust
        if (oldWork !== newWork &&
            (
                oldWork.title != newWork.title ||
                    oldWork.type != newWork.type ||
                    oldWork.width != newWork.width ||
                    oldWork.height != newWork.height ||
                    oldWork.meta.size != newWork.meta.size ||
                    oldWork.meta.firstOrNull()?.medium != newWork.meta.firstOrNull()?.medium ||
                    oldWork.meta.firstOrNull()?.square_medium != newWork.meta.firstOrNull()?.square_medium ||
                    oldWork.user.name != newWork.user.name ||
                    oldWork.user.profile_image_urls != newWork.user.profile_image_urls
            )
        ) {
            return null
        }

        val actionsChanged =
            oldItem.bookmarked != newItem.bookmarked ||
                oldItem.followed != newItem.followed
        val visibilityChanged = oldItem.visibility != newItem.visibility
        return when {
            actionsChanged && visibilityChanged -> null
            actionsChanged -> GridPayload.Actions
            visibilityChanged -> GridPayload.Visibility
            else -> GridPayload.WorkReference
        }
    }
}

internal class IllustGridAdapter(
    private val glide: RequestManager,
    private val onOpenWork: (View, Illust) -> Unit,
    private val onOpenAuthor: (View, User) -> Unit,
    private val isSelecting: () -> Boolean,
    private val onSelectWork: (Illust) -> Unit,
    private val onBookmarkTap: (Illust) -> Unit,
    private val onDownloadTap: (Illust) -> Unit,
    private val onBookmarkDownloadFollowTap: (Illust) -> Unit,
    private val slideIn: Boolean,
    private val singleAuthor: Boolean,
) : ListAdapter<WorkRow, IllustGridAdapter.Holder>(IllustGridDiff) {
    var hasPendingRows = false
        private set
    private var recyclerView: RecyclerView? = null
    private var lastAnimatedPosition = RecyclerView.NO_POSITION
    var selectionTracker: SelectionTracker<Long>? = null

    private var style = appSettings.cardStyle.value.forList()
    private var downloads = WorkDownloadStates.current

    fun updateStyle(style: CardStyle) {
        val listStyle = style.forList()
        if (this.style == listStyle) return
        this.style = listStyle
        notifyItemRangeChanged(0, itemCount, GridPayload.Style)
    }

    private fun CardStyle.forList(): CardStyle = if (singleAuthor && avatarVisible) copy(avatarVisible = false) else this

    // One range notification: a history import can change every row, and per-row notifications stall the list.
    fun updateDownloads(states: WorkDownloads) {
        val previous = downloads
        downloads = states
        var first = -1
        var last = -1
        currentList.forEachIndexed { position, row ->
            if (previous.state(row.illust) != states.state(row.illust)) {
                if (first < 0) first = position
                last = position
            }
        }
        if (first >= 0) notifyItemRangeChanged(first, last - first + 1, GridPayload.Download)
    }

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    /** Runs [onCommitted] once [rows] is the current list, right away when it already is. */
    fun submitRows(
        rows: List<WorkRow>,
        onCommitted: () -> Unit,
    ) {
        hasPendingRows = true
        submitList(rows) {
            hasPendingRows = false
            onCommitted()
        }
    }

    fun selectableWorkIdAt(position: Int): Long? = currentList.getOrNull(position)?.selectionId

    fun positionOfWorkId(id: Long) = currentList.indexOfFirst { it.illust.id.toLong() == id }

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        this.recyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewIllustCardBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = onBindViewHolder(holder, position, emptyList())

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
        payloads: List<Any>,
    ) {
        val row = getItem(position)
        val item = row.illust
        val visibility = row.visibility
        val fullBind = payloads.isEmpty()
        if (fullBind || GridPayload.Style in payloads) holder.applyStyle(style, item, glide, fullBind)
        if (fullBind || GridPayload.Download in payloads) {
            holder.card.bindDownload(downloads.state(item), animate = !fullBind)
        }
        if (!fullBind && payloads.all { it == GridPayload.Download }) return
        holder.bindWork(item)
        if (fullBind || GridPayload.Visibility in payloads) {
            val grid = requireNotNull(recyclerView)
            val spanCount = (grid.layoutManager as StaggeredGridLayoutManager).spanCount
            holder.bindImage(item, visibility, grid.width / spanCount, glide)
        }
        if (fullBind) holder.bindDetails(item, glide)
        if (fullBind || GridPayload.Actions in payloads) holder.bindActions(row)
        holder.bindSelection(
            visibility != WorkVisibility.Blocked &&
                selectionTracker?.isSelected(item.id.toLong()) == true,
        )
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        super.onViewAttachedToWindow(holder)
        val position = holder.bindingAdapterPosition
        if (slideIn && position > lastAnimatedPosition) {
            lastAnimatedPosition = position
            holder.animateEntry()
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.recycle(glide)
        super.onViewRecycled(holder)
    }

    private fun performAction(
        view: View,
        work: Illust,
        action: WorkAction,
    ) {
        when (action) {
            WorkAction.Open -> onOpenWork(view, work)
            WorkAction.Bookmark -> WorkActions.toggleBookmark(work, ActionSource.List)
            WorkAction.Download -> onDownloadTap(work)
            WorkAction.BookmarkDownloadFollow -> onBookmarkDownloadFollowTap(work)
            WorkAction.Select -> onSelectWork(work)
            WorkAction.Details ->
                MaterialAlertDialogBuilder(view.context)
                    .setTitle(R.string.work_detail)
                    .setMessage(work.toDetailString())
                    .setPositiveButton(R.string.save) { _, _ -> onDownloadTap(work) }
                    .setNeutralButton(R.string.bookmark) { _, _ -> WorkActions.bookmark(work, ActionSource.List) }
                    .setNegativeButton(R.string.follow) { _, _ -> InteractionUtil.follow(work) }
                    .show()
        }
    }

    internal class Holder(
        private val views: ViewIllustCardBinding,
    ) : RecyclerView.ViewHolder(views.root) {
        val card = WorkCard(views)
        private val context = itemView.context
        private val primary = ThemeUtil.getColorPrimary(context)
        private val quality = appSettings.imageQuality
        private var work: Illust? = null
        private var entryAnimation: ObjectAnimator? = null
        private val bookmarkFeedback = ActionFeedback(views.bookmark)
        private var boundBookmark: Boolean? = null

        init {
            views.root.apply {
                isCheckable = true
                setStrokeColor(primary)
                setOnClickListener { view ->
                    withWork {
                        val adapter = bindingAdapter as IllustGridAdapter
                        if (!adapter.isSelecting()) {
                            when (val action = appSettings.listTapAction) {
                                WorkAction.Bookmark -> adapter.onBookmarkTap(it)
                                WorkAction.Download -> adapter.onDownloadTap(it)
                                else -> adapter.performAction(view, it, action)
                            }
                        }
                    }
                }
                setOnLongClickListener { view ->
                    val adapter = bindingAdapter as? IllustGridAdapter
                    adapter != null &&
                        !adapter.isSelecting() &&
                        withWork { adapter.performAction(view, it, appSettings.listLongPressAction) }
                }
            }
            views.bookmark.setOnClickListener { view ->
                withWork {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    WorkActions.toggleBookmark(it, ActionSource.List)
                }
            }
            views.bookmark.setOnLongClickListener { view ->
                withWork {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    (bindingAdapter as IllustGridAdapter).onDownloadTap(it)
                }
            }
            views.avatar.setOnClickListener { view ->
                withWork { (bindingAdapter as IllustGridAdapter).onOpenAuthor(view, it.user) }
            }
            views.avatar.setOnLongClickListener { view ->
                withWork {
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    if (it.user.is_followed) {
                        InteractionUtil.unfollow(it.user)
                    } else {
                        InteractionUtil.follow(it)
                    }
                }
            }
        }

        private inline fun withWork(action: (Illust) -> Unit): Boolean {
            val item = work ?: return false
            if (bindingAdapterPosition == RecyclerView.NO_POSITION) return false
            action(item)
            return true
        }

        fun bindWork(item: Illust) {
            if (work?.id != item.id) resetBookmarkFeedback()
            work = item
        }

        private fun resetBookmarkFeedback() {
            bookmarkFeedback.reset()
            boundBookmark = null
        }

        fun bindActions(row: WorkRow) {
            if (boundBookmark?.let { it != row.bookmarked } == true && itemView.isShown) bookmarkFeedback.play()
            boundBookmark = row.bookmarked
            card.bindActions(row.bookmarked, row.followed)
        }

        fun recycle(glide: RequestManager) {
            work = null
            resetBookmarkFeedback()
            glide.clear(views.image)
            glide.clear(views.avatar)
            card.bindDownload(null)
            entryAnimation?.cancel()
            entryAnimation = null
            itemView.translationY = 0f
        }

        fun animateEntry() {
            entryAnimation?.cancel()
            entryAnimation =
                ObjectAnimator
                    .ofFloat(
                        itemView,
                        View.TRANSLATION_Y,
                        itemView.measuredHeight.toFloat(),
                        0f,
                    ).apply {
                        duration = 400
                        interpolator = DecelerateInterpolator(1.3f)
                        start()
                    }
        }

        fun bindSelection(selected: Boolean) {
            views.root.isActivated = selected
            views.root.isChecked = selected
            views.root.strokeWidth = if (selected) 2.dp else 0
            card.bindSelection(selected)
        }

        fun applyStyle(
            style: CardStyle,
            item: Illust,
            glide: RequestManager,
            fullBind: Boolean,
        ) {
            val avatarWasVisible = views.avatar.isVisible
            card.applyStyle(style)
            if (!fullBind && avatarWasVisible != style.avatarVisible) bindAvatar(item, glide)
        }

        fun bindDetails(
            item: Illust,
            glide: RequestManager,
        ) {
            card.bindText(item.title, item.user.name)
            bindAvatar(item, glide)
        }

        private fun bindAvatar(
            item: Illust,
            glide: RequestManager,
        ) {
            if (views.avatar.isVisible) {
                glide.load(item.user.profile_image_urls.medium).centerCrop().into(views.avatar)
            } else {
                glide.clear(views.avatar)
            }
        }

        @SuppressLint("SetTextI18n")
        fun bindImage(
            item: Illust,
            visibility: WorkVisibility,
            cellWidth: Int,
            glide: RequestManager,
        ) {
            val needSmall = Works.needSmall(item, quality)
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val spanRatio = if (landscape) 4.1 else 2.1
            val fullSpan = !needSmall && item.width.toDouble() / item.height > spanRatio
            (itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan =
                visibility != WorkVisibility.Blocked &&
                fullSpan

            val pageCount = item.meta.size
            card.bindBadge(
                when {
                    item.type == "ugoira" -> "GIF"
                    pageCount <= 1 -> null
                    item.type == "illust" -> pageCount.toString()
                    else -> "C$pageCount"
                },
            )

            val image = views.image
            image.updateLayoutParams<ConstraintLayout.LayoutParams> {
                dimensionRatio =
                    when {
                        needSmall -> "1:1"
                        item.width > 0 && item.height > 0 -> "${item.width}:${item.height}"
                        else -> null
                    }
                height = if (dimensionRatio == null) ViewGroup.LayoutParams.WRAP_CONTENT else 0
            }

            if (visibility == WorkVisibility.Blocked) {
                glide
                    .load(R.drawable.ic_action_block)
                    .placeholder(R.drawable.ai)
                    .transition(withCrossFade())
                    .into(image)
                return
            }

            val urls = item.meta.first()
            val request = glide.workThumbnail(if (needSmall) urls.square_medium else urls.medium, cellWidth).dontAnimate()
            if (visibility == WorkVisibility.Blurred) {
                request
                    .placeholder(R.drawable.h)
                    .transform(ResizeTransformation(8), PixelationTransformation())
            } else {
                request.placeholder(ThemeUtil.HALF_TRANS.toDrawable()).error(R.drawable.ai)
            }
            request.into(image)
        }
    }
}
