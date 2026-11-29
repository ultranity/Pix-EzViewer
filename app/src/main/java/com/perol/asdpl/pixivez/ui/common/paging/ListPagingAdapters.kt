package com.perol.asdpl.pixivez.ui.common.paging

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.ItemPagerFooterBinding

internal class SingleViewAdapter(
    private val view: View,
    private val width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    override fun getItemCount() = 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        view.layoutParams =
            requireNotNull((parent as RecyclerView).layoutManager)
                .generateDefaultLayoutParams()
                .apply {
                    width = this@SingleViewAdapter.width
                    (this as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan = true
                }
        return object : RecyclerView.ViewHolder(view) {}
    }

    override fun onBindViewHolder(
        holder: RecyclerView.ViewHolder,
        position: Int,
    ) = Unit
}

internal enum class PagerFooterStatus(
    val label: Int,
    val canClick: Boolean = false,
) {
    Loading(R.string.loading),
    More(R.string.list_load_more, canClick = true),
    Retry(R.string.list_load_more_failed, canClick = true),
    End(R.string.list_load_end),
}

internal fun PagerState<*>.footerStatus(
    hasItems: Boolean,
    showInitialLoading: Boolean = false,
): PagerFooterStatus? =
    when (loadState) {
        LoadState.Idle -> if (nextUrl != null) PagerFooterStatus.More else null
        LoadState.LoadingFirst -> if (showInitialLoading) PagerFooterStatus.Loading else null
        LoadState.LoadingMore -> PagerFooterStatus.Loading
        is LoadState.Error -> if (hasItems) PagerFooterStatus.Retry else null
        LoadState.End -> if (hasItems) PagerFooterStatus.End else null
    }

/**
 * Footer row placed after a list adapter in a [androidx.recyclerview.widget.ConcatAdapter].
 *
 * Call [render] from the list adapter's `submitList` commit callback. If the footer appears
 * before the first page is committed, it is the only row, the layout manager anchors to it, and
 * the incoming items are inserted above it, leaving the list scrolled to its end.
 */
internal class PagerFooterAdapter(
    private val onClick: () -> Unit,
) : RecyclerView.Adapter<PagerFooterAdapter.Holder>() {
    private var status: PagerFooterStatus? = null

    fun render(
        state: PagerState<*>,
        hasItems: Boolean = true,
        showInitialLoading: Boolean = false,
    ) = render(state.footerStatus(hasItems, showInitialLoading))

    private fun render(next: PagerFooterStatus?) {
        val previous = status
        if (previous == next) return
        status = next
        when {
            previous == null -> notifyItemInserted(0)
            next == null -> notifyItemRemoved(0)
            else -> notifyItemChanged(0)
        }
    }

    override fun getItemCount() = if (status == null) 0 else 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding = ItemPagerFooterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        (binding.root.layoutParams as? StaggeredGridLayoutManager.LayoutParams)?.isFullSpan = true
        return Holder(binding) { if (status?.canClick == true) onClick() }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(requireNotNull(status))

    class Holder(
        private val binding: ItemPagerFooterBinding,
        onClick: () -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        init {
            binding.root.setOnClickListener { onClick() }
        }

        fun bind(status: PagerFooterStatus) {
            val loading = status == PagerFooterStatus.Loading
            binding.progress.isVisible = loading
            binding.message.isVisible = !loading
            if (!loading) {
                binding.message.setText(status.label)
            }
            binding.root.isClickable = status.canClick
        }
    }
}

internal fun RecyclerView.loadMoreNearEnd(
    preload: Int = 12,
    canLoad: () -> Boolean,
    loadMore: () -> Unit,
): () -> Unit {
    val check =
        object : Runnable {
            override fun run() {
                if (!isAttachedToWindow || !isShown || !canLoad()) return
                if (hasPendingAdapterUpdates()) {
                    postOnAnimation(this)
                    return
                }
                val count = adapter?.itemCount ?: return
                val threshold = count - preload
                if ((0 until childCount).any {
                        val position = getChildAdapterPosition(getChildAt(it))
                        position != RecyclerView.NO_POSITION && position >= threshold
                    }
                ) {
                    loadMore()
                }
            }
        }
    val schedule = {
        removeCallbacks(check)
        post(check)
        Unit
    }
    addOnScrollListener(
        object : RecyclerView.OnScrollListener() {
            override fun onScrolled(
                recyclerView: RecyclerView,
                dx: Int,
                dy: Int,
            ) = schedule()
        },
    )
    return schedule
}
