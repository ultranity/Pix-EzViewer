package com.perol.asdpl.pixivez.feature.illust

import android.app.Activity
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ViewPicturexRelatedFooterBinding
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterStatus
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.footerStatus

internal class PictureRelatedAdapter(
    activity: Activity,
    onLoadMore: () -> Unit,
) {
    val footer = PictureRelatedFooter(onLoadMore)

    val grid =
        SquareMediumAdapter(R.layout.view_relatedpic_item) { view, illust, items ->
            val position = items.indexOfFirst { it.id == illust.id }
            if (position >= 0) {
                PictureActivity.start(
                    activity,
                    items.map { it.id }.toIntArray(),
                    position,
                    squareThumbHint = true,
                    options = activity.sharedElementOptions(view),
                )
            }
        }

    fun render(
        items: List<Illust>,
        state: PagerState<Illust>,
        loadsMoreOnScroll: Boolean,
        onCommitted: () -> Unit,
    ) {
        grid.submitList(items) {
            val status = state.footerStatus(hasItems = true, showInitialLoading = true)
            footer.render(
                when (status) {
                    PagerFooterStatus.More -> status.takeUnless { loadsMoreOnScroll }
                    PagerFooterStatus.End -> status.takeIf { items.isEmpty() }
                    else -> status
                },
            )
            onCommitted()
        }
    }
}

internal class PictureRelatedFooter(
    private val onLoadMore: () -> Unit,
) : RecyclerView.Adapter<PictureRelatedFooter.Holder>() {
    private var status: PagerFooterStatus? = null

    fun render(next: PagerFooterStatus?) {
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
        val binding = ViewPicturexRelatedFooterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        binding.loadMore.setOnClickListener { onLoadMore() }
        return Holder(binding)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val state = requireNotNull(status)
        with(holder.binding) {
            loadMore.isVisible = state.canClick
            if (state.canClick) loadMore.setText(if (state == PagerFooterStatus.More) R.string.detail_load_more else state.label)
            loading.isVisible = state == PagerFooterStatus.Loading
            empty.isVisible = state == PagerFooterStatus.End
        }
    }

    class Holder(
        val binding: ViewPicturexRelatedFooterBinding,
    ) : RecyclerView.ViewHolder(binding.root)
}
