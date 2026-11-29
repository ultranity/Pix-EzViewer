package com.perol.asdpl.pixivez.feature.illust

import android.app.Activity
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.PagerState

internal class PictureRelatedAdapter(
    activity: Activity,
    onLoadMore: () -> Unit,
) {
    val footer = PagerFooterAdapter(onLoadMore)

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
        onCommitted: () -> Unit,
    ) {
        grid.submitList(items) {
            footer.render(state, showInitialLoading = true)
            onCommitted()
        }
    }
}
