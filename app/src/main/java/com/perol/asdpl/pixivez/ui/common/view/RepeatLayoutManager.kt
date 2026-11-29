package com.perol.asdpl.pixivez.ui.common.view

import android.content.Context
import androidx.recyclerview.widget.RecyclerView

/**
 * An endless horizontal [ColumnLayoutManager]: after the last item the list continues with the first.
 *
 * Based on the RepeatLayoutManager by wangjian (2020-12-23).
 */
internal class RepeatLayoutManager(
    context: Context,
    columns: () -> Int,
) : ColumnLayoutManager(context, columns) {
    // Adapter positions wrap, so touch arbitration must not treat either end as a scroll boundary.
    override fun computeHorizontalScrollOffset(state: RecyclerView.State): Int = if (state.itemCount > 0) Int.MAX_VALUE / 2 else 0

    override fun computeHorizontalScrollRange(state: RecyclerView.State): Int = if (state.itemCount > 0) Int.MAX_VALUE else 0

    override fun onLayoutChildren(
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ) {
        if (itemCount <= 0) {
            removeAndRecycleAllViews(recycler)
            return
        }
        if (state.isPreLayout) return
        // Lay out again from the first visible item, so item updates keep the scroll position.
        val anchor = getChildAt(0)
        var position = anchor?.let { getPosition(it) % itemCount } ?: 0
        var itemStart = anchor?.let { getDecoratedLeft(it) } ?: paddingLeft
        detachAndScrapAttachedViews(recycler)
        repeat(itemCount) {
            if (itemStart >= width - paddingRight) return
            val itemView = recycler.getViewForPosition(position)
            addView(itemView)
            measureChildWithMargins(itemView, 0, 0)
            val right = itemStart + getDecoratedMeasuredWidth(itemView)
            layoutDecorated(itemView, itemStart, paddingTop, right, paddingTop + getDecoratedMeasuredHeight(itemView))
            itemStart = right
            position = (position + 1) % itemCount
        }
    }

    override fun scrollHorizontallyBy(
        dx: Int,
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ): Int {
        if (childCount == 0) return 0
        fill(recycler, dx > 0)
        offsetChildrenHorizontal(-dx)
        recycleHidden(recycler, dx > 0)
        return dx
    }

    private fun fill(
        recycler: RecyclerView.Recycler,
        toEnd: Boolean,
    ) {
        if (toEnd) {
            var anchorView = getChildAt(childCount - 1)!!
            while (anchorView.right < width - paddingRight) {
                val item = recycler.getViewForPosition((getPosition(anchorView) + 1) % itemCount)
                addView(item)
                measureChildWithMargins(item, 0, 0)
                val left = anchorView.right
                layoutDecorated(
                    item,
                    left,
                    paddingTop,
                    left + getDecoratedMeasuredWidth(item),
                    paddingTop + getDecoratedMeasuredHeight(item),
                )
                anchorView = item
            }
        } else {
            var anchorView = getChildAt(0)!!
            while (anchorView.left > paddingLeft) {
                val item = recycler.getViewForPosition((getPosition(anchorView) - 1 + itemCount) % itemCount)
                addView(item, 0)
                measureChildWithMargins(item, 0, 0)
                val right = anchorView.left
                layoutDecorated(
                    item,
                    right - getDecoratedMeasuredWidth(item),
                    paddingTop,
                    right,
                    paddingTop + getDecoratedMeasuredHeight(item),
                )
                anchorView = item
            }
        }
    }

    private fun recycleHidden(
        recycler: RecyclerView.Recycler,
        scrolledToEnd: Boolean,
    ) {
        if (scrolledToEnd) {
            while (true) {
                val view = getChildAt(0) ?: return
                if (view.right >= paddingLeft) return
                removeAndRecycleView(view, recycler)
            }
        } else {
            while (true) {
                val view = getChildAt(childCount - 1) ?: return
                if (view.left <= width - paddingRight) return
                removeAndRecycleView(view, recycler)
            }
        }
    }
}
