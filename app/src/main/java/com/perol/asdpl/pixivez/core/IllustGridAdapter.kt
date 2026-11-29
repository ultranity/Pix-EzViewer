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

package com.perol.asdpl.pixivez.core

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.isVisible
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.recyclerview.selection.SelectionTracker
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.RequestManager
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.imageview.ShapeableImageView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.ViewRankingItemBinding
import com.perol.asdpl.pixivez.databinding.ViewRankingItemSBinding
import com.perol.asdpl.pixivez.databinding.ViewRecommandItemBinding
import com.perol.asdpl.pixivez.databinding.ViewRecommandItemSBinding
import com.perol.asdpl.pixivez.objects.FileUtil
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.objects.dp
import com.perol.asdpl.pixivez.services.Works
import com.perol.asdpl.pixivez.view.PixelationTransformation
import com.perol.asdpl.pixivez.view.ResizeTransformation

internal data class IllustGridConfig(val showAuthor: Boolean, val showButtons: Boolean) {
    val layout: Int
        get() = when {
            showAuthor && showButtons -> R.layout.view_ranking_item
            showAuthor -> R.layout.view_ranking_item_s
            showButtons -> R.layout.view_recommand_item
            else -> R.layout.view_recommand_item_s
        }
}

internal enum class GridPayload { Actions, WorkReference, Visibility }

internal object IllustGridDiff : DiffUtil.ItemCallback<Illust>() {
    override fun areItemsTheSame(oldItem: Illust, newItem: Illust) = oldItem.id == newItem.id

    // Cached works are mutable. In-place bookmark/follow changes arrive through their binders.
    // A replaced object must reach the holder even when its visible content matches.
    override fun areContentsTheSame(oldItem: Illust, newItem: Illust) =
        oldItem === newItem

    override fun getChangePayload(oldItem: Illust, newItem: Illust): Any? =
        if (oldItem.title == newItem.title &&
            oldItem.type == newItem.type &&
            oldItem.width == newItem.width &&
            oldItem.height == newItem.height &&
            oldItem.meta.size == newItem.meta.size &&
            oldItem.meta.first().medium == newItem.meta.first().medium &&
            oldItem.meta.first().square_medium == newItem.meta.first().square_medium &&
            oldItem.user.profile_image_urls == newItem.user.profile_image_urls
        ) {
            if (oldItem.is_bookmarked != newItem.is_bookmarked ||
                oldItem.user.is_followed != newItem.user.is_followed
            ) GridPayload.Actions else GridPayload.WorkReference
        } else null
}

internal class IllustGridAdapter(
    config: IllustGridConfig,
    private val glide: RequestManager,
    private val onOpenWork: (View, Illust) -> Unit,
    private val onOpenAuthor: (View, User) -> Unit,
    private val slideIn: Boolean,
) : ListAdapter<Illust, IllustGridAdapter.Holder>(IllustGridDiff) {
    private var submittedRows: List<WorkRow>? = null
    var hasPendingRows = false
        private set
    private var visibilityById = emptyMap<Int, WorkVisibility>()
    private var recyclerView: RecyclerView? = null
    private var lastAnimatedPosition = RecyclerView.NO_POSITION
    var selectionTracker: SelectionTracker<Long>? = null

    var config = config
        set(value) {
            if (field == value) return
            field = value
            lastAnimatedPosition = RecyclerView.NO_POSITION
            // The new item view type replaces holders while keeping ConcatAdapter and selection attached.
            notifyItemRangeChanged(0, itemCount)
        }

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    fun submitRows(rows: List<WorkRow>, onCommitted: () -> Unit) {
        if (submittedRows === rows) return
        submittedRows = rows
        hasPendingRows = true
        val nextVisibility = rows.associate { it.illust.id to it.visibility }
        val previousVisibility = visibilityById
        // Keep visibility for any old holder until the differ commits removals.
        visibilityById = previousVisibility + nextVisibility
        currentList.forEachIndexed { position, item ->
            val next = nextVisibility[item.id]
            if (next != null && next != previousVisibility[item.id]) {
                notifyItemChanged(position, GridPayload.Visibility)
            }
        }
        submitList(rows.map(WorkRow::illust)) {
            visibilityById = nextVisibility
            hasPendingRows = false
            onCommitted()
        }
    }

    fun selectableWorkIdAt(position: Int): Long? = currentList.getOrNull(position)
        ?.takeUnless { visibilityById.getValue(it.id) == WorkVisibility.Blocked }
        ?.id?.toLong()

    fun positionOfWorkId(id: Long) = currentList.indexOfFirst { it.id.toLong() == id }

    override fun getItemViewType(position: Int) = config.layout

    override fun onAttachedToRecyclerView(recyclerView: RecyclerView) {
        super.onAttachedToRecyclerView(recyclerView)
        this.recyclerView = recyclerView
    }

    override fun onDetachedFromRecyclerView(recyclerView: RecyclerView) {
        this.recyclerView = null
        super.onDetachedFromRecyclerView(recyclerView)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
        Holder(Cells.inflate(parent, viewType))

    override fun onBindViewHolder(holder: Holder, position: Int) =
        onBindViewHolder(holder, position, emptyList())

    override fun onBindViewHolder(holder: Holder, position: Int, payloads: List<Any>) {
        val item = getItem(position)
        val visibility = visibilityById.getValue(item.id)
        holder.bindWork(item)
        if (payloads.isEmpty() || GridPayload.Visibility in payloads) {
            val grid = requireNotNull(recyclerView)
            val spanCount = (grid.layoutManager as StaggeredGridLayoutManager).spanCount
            holder.bindImage(item, visibility, grid.width / spanCount, glide)
        }
        if (payloads.isEmpty()) holder.bindDetails(item, glide)
        if (payloads.isEmpty() || GridPayload.Actions in payloads) holder.bindActions(item)
        holder.bindSelection(visibility != WorkVisibility.Blocked &&
            selectionTracker?.isSelected(item.id.toLong()) == true)
    }

    override fun onViewAttachedToWindow(holder: Holder) {
        super.onViewAttachedToWindow(holder)
        holder.startObserving()
        val position = holder.bindingAdapterPosition
        if (slideIn && position > lastAnimatedPosition) {
            lastAnimatedPosition = position
            holder.animateEntry()
        }
    }

    override fun onViewDetachedFromWindow(holder: Holder) {
        holder.stopObserving()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.recycle(glide)
        super.onViewRecycled(holder)
    }

    private fun clickWork(view: View, work: Illust) {
        val tracker = selectionTracker
        if (tracker?.hasSelection() == true) {
            if (visibilityById.getValue(work.id) != WorkVisibility.Blocked) {
                val id = work.id.toLong()
                if (tracker.isSelected(id)) tracker.deselect(id) else tracker.select(id)
            }
        } else if (appSettings.collectMode == 2) {
            download(view, work)
            if (!work.is_bookmarked) InteractionUtil.like(work)
            if (!work.user.is_followed) InteractionUtil.follow(work)
        } else {
            onOpenWork(view, work)
        }
    }

    internal class Holder(private val views: Cells) : RecyclerView.ViewHolder(views.card) {
        private val context = itemView.context
        private val primary = ThemeUtil.getColorPrimary(context)
        private val highlight = ThemeUtil.getColorHighlight(context)
        private val quality = appSettings.imageQuality
        private val bookmark = MutableLiveData<Boolean>()
        private val follow = MutableLiveData<Boolean>()
        private var observing = false
        private var displayedBookmark = false
        private var displayedFollow = false
        private var work: Illust? = null
        private var entryAnimation: ObjectAnimator? = null
        private val refreshActions = Runnable {
            val adapter = bindingAdapter as? IllustGridAdapter ?: return@Runnable
            val position = bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION && adapter.currentList.getOrNull(position) === work) {
                adapter.notifyItemChanged(position, GridPayload.Actions)
            }
        }

        init {
            views.card.apply {
                isCheckable = true
                setCheckedIconResource(R.drawable.ic_done_black)
                checkedIconTint = ColorStateList.valueOf(primary)
                checkedIconGravity = MaterialCardView.CHECKED_ICON_GRAVITY_TOP_START
                setStrokeColor(primary)
                setOnClickListener { view ->
                    withWork { (bindingAdapter as IllustGridAdapter).clickWork(view, it) }
                }
            }
            views.like?.setOnClickListener {
                withWork(::toggleBookmark)
            }
            views.like?.setOnLongClickListener {
                withWork { InteractionUtil.like(it, forcePrivate = true) }
            }
            views.save?.setOnClickListener { view ->
                withWork {
                    download(view, it)
                    if (appSettings.collectMode == 1 && !it.is_bookmarked) InteractionUtil.like(it)
                }
            }
            views.heart?.setOnClickListener { view ->
                withWork {
                    if (appSettings.collectMode == 1) {
                        download(view, it)
                        if (!it.is_bookmarked) InteractionUtil.like(it)
                    } else {
                        toggleBookmark(it)
                    }
                }
            }
            views.heart?.setOnLongClickListener { view ->
                appSettings.collectMode != 1 && withWork { download(view, it) }
            }
            views.author?.setOnClickListener { view ->
                withWork { (bindingAdapter as IllustGridAdapter).onOpenAuthor(view, it.user) }
            }
            views.author?.setOnLongClickListener {
                withWork {
                    if (it.user.is_followed) InteractionUtil.unfollow(it.user)
                    else InteractionUtil.follow(it)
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
            if (work === item) return
            val attached = observing
            stopObserving()
            work = item
            if (attached) startObserving()
        }

        fun startObserving() {
            val item = requireNotNull(work)
            observing = true
            bindActions(item)
            bookmark.observeForever(statusObserver)
            item.addBinder(item.id.toString(), bookmark)
            if (views.author != null) {
                follow.observeForever(statusObserver)
                item.user.addBinder(item.id.toString(), follow)
            }
        }

        // Bind and attach can run during layout. Post adapter updates to the next main-loop turn.
        private val statusObserver = Observer<Boolean> {
            val item = requireNotNull(work)
            if (displayedBookmark != item.is_bookmarked ||
                (views.author != null && displayedFollow != item.user.is_followed)
            ) {
                itemView.removeCallbacks(refreshActions)
                itemView.post(refreshActions)
            }
        }

        fun stopObserving() {
            if (!observing) return
            val item = requireNotNull(work)
            observing = false
            item.removeBinder(bookmark)
            item.user.removeBinder(follow)
            bookmark.removeObserver(statusObserver)
            follow.removeObserver(statusObserver)
            itemView.removeCallbacks(refreshActions)
        }

        fun recycle(glide: RequestManager) {
            stopObserving()
            work = null
            glide.clear(views.image)
            views.author?.let(glide::clear)
            entryAnimation?.cancel()
            entryAnimation = null
            itemView.translationY = 0f
        }

        fun animateEntry() {
            entryAnimation?.cancel()
            entryAnimation = ObjectAnimator.ofFloat(
                itemView, View.TRANSLATION_Y, itemView.measuredHeight.toFloat(), 0f,
            ).apply {
                duration = 400
                interpolator = DecelerateInterpolator(1.3f)
                start()
            }
        }

        fun bindSelection(selected: Boolean) {
            views.card.isActivated = selected
            views.card.isChecked = selected
            views.card.strokeWidth = if (selected) 2.dp else 0
        }

        fun bindDetails(item: Illust, glide: RequestManager) {
            views.title?.text = item.title
            views.author?.let {
                glide.load(item.user.profile_image_urls.medium).circleCrop().into(it)
            }
        }

        fun bindActions(item: Illust) {
            displayedBookmark = item.is_bookmarked
            displayedFollow = item.user.is_followed
            views.like?.setTextColor(if (displayedBookmark) highlight else primary)
            views.author?.strokeColor = ColorStateList.valueOf(if (displayedFollow) highlight else primary)
            val downloaded = FileUtil.isDownloaded(item)
            views.save?.setTextColor(if (downloaded) highlight else primary)
            views.heart?.apply {
                setImageResource(if (displayedBookmark) R.drawable.ic_love else R.drawable.ic_love_outline)
                strokeColor = ColorStateList.valueOf(if (downloaded) highlight else ThemeUtil.HALF_TRANS)
            }
        }

        @SuppressLint("SetTextI18n")
        fun bindImage(item: Illust, visibility: WorkVisibility, cellWidth: Int, glide: RequestManager) {
            val needSmall = Works.needSmall(item, quality)
            val landscape = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val spanRatio = if (landscape) 4.1 else 2.1
            val fullSpan = !needSmall && item.width.toDouble() / item.height > spanRatio
            (itemView.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan =
                visibility != WorkVisibility.Blocked && fullSpan

            val pageCount = item.meta.size
            views.count.isVisible = item.type == "ugoira" || pageCount > 1
            views.count.text = when (item.type) {
                "ugoira" -> "GIF"
                "illust" -> pageCount.toString()
                else -> "C$pageCount"
            }

            val image = views.image
            (image.layoutParams as? ConstraintLayout.LayoutParams)?.let { params ->
                params.dimensionRatio = when {
                    needSmall -> "1:1"
                    item.width > 0 && item.height > 0 -> "${item.width}:${item.height}"
                    else -> null
                }
                params.height = if (params.dimensionRatio == null) ViewGroup.LayoutParams.WRAP_CONTENT else 0
                image.layoutParams = params
            }

            if (visibility == WorkVisibility.Blocked) {
                glide.load(R.drawable.ic_action_block).placeholder(R.drawable.ai)
                    .transition(withCrossFade()).into(image)
                return
            }

            val urls = item.meta.first()
            // Cache the downsampled resource to avoid decoding it again during a fling.
            val request = glide.load(if (needSmall) urls.square_medium else urls.medium)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .format(DecodeFormat.PREFER_RGB_565)
                .dontAnimate()
            if (cellWidth > 0) request.override(cellWidth)
            if (visibility == WorkVisibility.Blurred) {
                request.placeholder(R.drawable.h)
                    .transform(ResizeTransformation(8), PixelationTransformation())
            } else {
                request.placeholder(ThemeUtil.HALF_TRANS.toDrawable()).error(R.drawable.ai)
            }
            request.into(image)
        }
    }

    internal class Cells(
        val card: MaterialCardView,
        val image: ImageView,
        val count: TextView,
        val title: TextView? = null,
        val author: ShapeableImageView? = null,
        val like: MaterialButton? = null,
        val save: MaterialButton? = null,
        val heart: ShapeableImageView? = null,
    ) {
        companion object {
            fun inflate(parent: ViewGroup, layout: Int): Cells {
                val inflater = LayoutInflater.from(parent.context)
                return when (layout) {
                    R.layout.view_ranking_item -> ViewRankingItemBinding.inflate(inflater, parent, false).run {
                        Cells(root, itemImg, textviewNum, title, imageviewUser, like, save)
                    }
                    R.layout.view_ranking_item_s -> ViewRankingItemSBinding.inflate(inflater, parent, false).run {
                        Cells(root, itemImg, textviewNum, author = imageviewUser, heart = imageviewLike)
                    }
                    R.layout.view_recommand_item -> ViewRecommandItemBinding.inflate(inflater, parent, false).run {
                        Cells(root, itemImg, textviewNum, title, like = like, save = save)
                    }
                    R.layout.view_recommand_item_s -> ViewRecommandItemSBinding.inflate(inflater, parent, false).run {
                        Cells(root, itemImg, textviewNum, heart = imageviewLike)
                    }
                    else -> error("Unknown illustration grid layout: $layout")
                }
            }
        }
    }
}

private fun download(view: View, work: Illust) {
    view.context.withDownloadRoot { Works.imageDownloadAll(work) }
}

private fun toggleBookmark(work: Illust) {
    if (work.is_bookmarked) InteractionUtil.unlike(work) else InteractionUtil.like(work)
}
