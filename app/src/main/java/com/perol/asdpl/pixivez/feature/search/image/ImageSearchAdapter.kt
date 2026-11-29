package com.perol.asdpl.pixivez.feature.search.image

import android.content.Context
import android.net.Uri
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.model.GlideUrl
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.ItemImageSearchExpandBinding
import com.perol.asdpl.pixivez.databinding.ItemImageSearchHeaderBinding
import com.perol.asdpl.pixivez.databinding.ItemImageSearchMatchBinding
import com.perol.asdpl.pixivez.databinding.ItemImageSearchMessageBinding
import com.perol.asdpl.pixivez.databinding.ItemImageSearchQueryBinding
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.NumberFormat

internal sealed interface ImageSearchRow {
    val key: Any

    data class Query(
        val uri: Uri,
    ) : ImageSearchRow {
        override val key = "query"
    }

    data class Message(
        @StringRes val text: Int,
    ) : ImageSearchRow {
        override val key = "message"
    }

    data class Header(
        val engine: ImageSearchEngineId,
        val state: EngineState,
    ) : ImageSearchRow {
        override val key = engine
    }

    data class Match(
        val engine: ImageSearchEngineId,
        val index: Int,
        val item: ImageSearchItem,
    ) : ImageSearchRow {
        override val key = engine to index
    }

    data class Handoff(
        val engine: ImageSearchEngineId,
        val url: String,
    ) : ImageSearchRow {
        override val key = engine to "handoff"
    }

    data class Expand(
        val engine: ImageSearchEngineId,
        val count: Int,
    ) : ImageSearchRow {
        override val key = engine to "expand"
    }
}

internal fun imageSearchRows(state: ImageSearchState): List<ImageSearchRow> =
    buildList {
        val uri = state.uri ?: return@buildList
        add(ImageSearchRow.Query(uri))
        val message =
            when {
                state.unreadable -> R.string.image_search_unreadable
                state.engines.isEmpty() -> R.string.image_search_none_enabled
                state.engines.values.all { it is EngineState.Failed } -> R.string.image_search_all_failed
                else -> null
            }
        message?.let { add(ImageSearchRow.Message(it)) }
        for (id in ImageSearchEngineId.entries) {
            val engine = state.engines[id] ?: continue
            add(ImageSearchRow.Header(id, engine))
            if (engine !is EngineState.Found) continue
            val result = engine.result
            if (result.handoff) {
                add(ImageSearchRow.Handoff(id, requireNotNull(result.browserUrl)))
                continue
            }
            val (matches, lowSimilarity) = result.splitBySimilarity(id)
            val expanded = id in state.expanded
            val visibleMatches = if (expanded) matches + lowSimilarity else matches
            visibleMatches.forEachIndexed { index, match -> add(ImageSearchRow.Match(id, index, match)) }
            if (lowSimilarity.isNotEmpty() && !expanded) add(ImageSearchRow.Expand(id, lowSimilarity.size))
        }
    }

internal class ImageSearchAdapter(
    private val retry: (ImageSearchEngineId) -> Unit,
    private val expand: (ImageSearchEngineId) -> Unit,
    private val openBrowser: (String) -> Unit,
    private val openItem: (ImageSearchItem) -> Unit,
    private val copyLink: (String) -> Unit,
) : ListAdapter<ImageSearchRow, ImageSearchAdapter.Holder>(Diff) {
    override fun getItemViewType(position: Int): Int =
        when (getItem(position)) {
            is ImageSearchRow.Query -> R.layout.item_image_search_query
            is ImageSearchRow.Message -> R.layout.item_image_search_message
            is ImageSearchRow.Header -> R.layout.item_image_search_header
            is ImageSearchRow.Match, is ImageSearchRow.Handoff -> R.layout.item_image_search_match
            is ImageSearchRow.Expand -> R.layout.item_image_search_expand
        }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            R.layout.item_image_search_query -> QueryHolder(ItemImageSearchQueryBinding.inflate(inflater, parent, false))
            R.layout.item_image_search_message -> MessageHolder(ItemImageSearchMessageBinding.inflate(inflater, parent, false))
            R.layout.item_image_search_header -> HeaderHolder(ItemImageSearchHeaderBinding.inflate(inflater, parent, false))
            R.layout.item_image_search_match -> MatchHolder(ItemImageSearchMatchBinding.inflate(inflater, parent, false))
            else -> ExpandHolder(ItemImageSearchExpandBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val row = getItem(position)
        when (row) {
            is ImageSearchRow.Query -> (holder as QueryHolder).bind(row)
            is ImageSearchRow.Message -> (holder as MessageHolder).binding.root.setText(row.text)
            is ImageSearchRow.Header -> (holder as HeaderHolder).bind(row)
            is ImageSearchRow.Match -> (holder as MatchHolder).bind(row.item)
            is ImageSearchRow.Handoff -> (holder as MatchHolder).bind(row)
            is ImageSearchRow.Expand -> (holder as ExpandHolder).bind(row)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        when (holder) {
            is QueryHolder -> Glide.with(holder.itemView).clear(holder.binding.root)
            is MatchHolder -> Glide.with(holder.itemView).clear(holder.binding.thumbnail)
        }
        super.onViewRecycled(holder)
    }

    abstract class Holder(
        view: View,
    ) : RecyclerView.ViewHolder(view)

    private class QueryHolder(
        val binding: ItemImageSearchQueryBinding,
    ) : Holder(binding.root) {
        fun bind(row: ImageSearchRow.Query) {
            Glide
                .with(binding.root)
                .load(row.uri)
                .diskCacheStrategy(DiskCacheStrategy.NONE)
                .into(binding.root)
        }
    }

    private class MessageHolder(
        val binding: ItemImageSearchMessageBinding,
    ) : Holder(binding.root)

    private inner class HeaderHolder(
        private val binding: ItemImageSearchHeaderBinding,
    ) : Holder(binding.root) {
        init {
            ViewCompat.setAccessibilityHeading(binding.engine, true)
        }

        fun bind(row: ImageSearchRow.Header) {
            val context = binding.root.context
            val state = row.state
            val handoff = (state as? EngineState.Found)?.result?.handoff == true
            val browserUrl =
                when (state) {
                    is EngineState.Failed -> state.browserUrl
                    is EngineState.Found -> state.result.browserUrl
                    EngineState.Loading -> null
                } ?: row.engine.browserUrl
            val status =
                when (state) {
                    EngineState.Loading -> context.getString(R.string.loading)
                    is EngineState.Failed -> context.getString(state.problem.message)
                    is EngineState.Found -> {
                        val count = state.result.items.size
                        if (count == 0) {
                            context.getString(R.string.image_search_no_matches)
                        } else {
                            context.resources.getQuantityString(R.plurals.image_search_count, count, count)
                        }
                    }
                }
            binding.engine.text = row.engine.label
            binding.status.text = status
            binding.status.isVisible = !handoff
            binding.loading.isVisible = state == EngineState.Loading
            binding.retry.isVisible = state is EngineState.Failed
            binding.retry.tooltipTextCompat(R.string.retry)
            binding.retry.setOnClickListener { retry(row.engine) }
            binding.browser.isVisible = state != EngineState.Loading && !handoff
            binding.browser.tooltipTextCompat(R.string.image_search_browser)
            binding.browser.setOnClickListener { openBrowser(browserUrl) }
        }
    }

    private inner class MatchHolder(
        val binding: ItemImageSearchMatchBinding,
    ) : Holder(binding.root) {
        fun bind(item: ImageSearchItem) {
            with(binding) {
                val context = root.context
                val label = item.title?.takeIf(String::isNotBlank)
                title.text = label ?: item.sourceHost ?: item.sourceUrl
                metadata.text =
                    listOfNotNull(item.author?.takeIf(String::isNotBlank), item.sourceHost?.takeIf { label != null }).joinToString(" · ")
                metadata.isVisible = metadata.text.isNotEmpty()
                extra.text = item.extra ?: item.episodeLine(context)
                extra.isVisible = extra.text.isNotEmpty()
                similarityBadge.isVisible = item.similarity != null
                similarity.text =
                    item.similarity?.let { NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }.format(it / 100) }
                thumbnail.isVisible = true
                val url = item.thumbnailUrl
                val thumbnailModel =
                    url?.let {
                        val host = it.toHttpUrlOrNull()?.host
                        if (host?.endsWith(".pximg.net") == true) it else GlideUrl(it)
                    }
                Glide.with(root).load(thumbnailModel).into(thumbnail)
                root.setOnClickListener { openItem(item) }
                root.bindCopyLink(item.sourceUrl)
            }
        }

        fun bind(row: ImageSearchRow.Handoff) {
            with(binding) {
                title.text = root.context.getString(R.string.image_search_handoff, row.engine.label)
                metadata.isVisible = false
                extra.isVisible = false
                similarityBadge.isVisible = false
                Glide.with(root).clear(thumbnail)
                thumbnail.isVisible = false
                root.setOnClickListener { openBrowser(row.url) }
                root.bindCopyLink(row.url)
            }
        }
    }

    private fun View.bindCopyLink(url: String) {
        setOnLongClickListener {
            copyLink(url)
            true
        }
        ViewCompat.replaceAccessibilityAction(
            this,
            AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK,
            context.getString(R.string.copy_link),
        ) { _, _ -> performLongClick() }
    }

    private inner class ExpandHolder(
        private val binding: ItemImageSearchExpandBinding,
    ) : Holder(binding.root) {
        fun bind(row: ImageSearchRow.Expand) {
            binding.root.text =
                itemView.resources.getQuantityString(R.plurals.image_search_show_low, row.count, row.count)
            binding.root.setOnClickListener { expand(row.engine) }
        }
    }

    private object Diff : DiffUtil.ItemCallback<ImageSearchRow>() {
        override fun areItemsTheSame(
            old: ImageSearchRow,
            new: ImageSearchRow,
        ): Boolean = old.key == new.key

        override fun areContentsTheSame(
            old: ImageSearchRow,
            new: ImageSearchRow,
        ): Boolean = old == new
    }
}

private fun View.tooltipTextCompat(
    @StringRes text: Int,
) = androidx.appcompat.widget.TooltipCompat
    .setTooltipText(this, context.getString(text))

private val SearchProblem.message: Int
    get() =
        when (this) {
            SearchProblem.NETWORK -> R.string.image_search_network_error
            SearchProblem.INVALID_RESPONSE -> R.string.image_search_response_error
            SearchProblem.RATE_LIMIT -> R.string.image_search_rate_limit
            SearchProblem.SAUCE_DAILY_LIMIT -> R.string.image_search_sauce_daily_limit
            SearchProblem.SAUCE_SHORT_LIMIT -> R.string.image_search_rate_limit
            SearchProblem.SAUCE_INVALID_KEY -> R.string.image_search_invalid_key
            SearchProblem.CLOUDFLARE -> R.string.image_search_cloudflare
        }

private fun ImageSearchItem.episodeLine(context: Context): String {
    val time =
        fromSeconds?.takeIf { it.isFinite() && it >= 0 }?.let { from ->
            val start = DateUtils.formatElapsedTime(from.toLong())
            val end = toSeconds?.takeIf { it.isFinite() && it.toLong() > from.toLong() }
            if (end == null) start else "$start–${DateUtils.formatElapsedTime(end.toLong())}"
        }
    return listOfNotNull(episode?.let { context.getString(R.string.image_search_episode, it) }, time).joinToString(" · ")
}
