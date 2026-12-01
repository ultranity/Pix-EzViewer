package com.perol.asdpl.pixivez.ui.common.view

import android.content.Context
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.OrientationHelper
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SnapHelper
import kotlin.math.abs

/** Width of one item, margins excluded, when [columns] items share [space] pixels. */
internal fun columnItemWidth(
    space: Int,
    columns: Int,
    margins: Int,
): Int = (space / columns.coerceAtLeast(1) - margins).coerceAtLeast(0)

/** Offset of an item [itemWidth] wide, margins included, centered in [space] pixels. */
internal fun centeredItemStart(
    space: Int,
    itemWidth: Int,
): Int = ((space - itemWidth) / 2).coerceAtLeast(0)

/**
 * A horizontal list whose items are each one column wide, so a row that scrolls sideways lines up
 * with a vertical grid of [columns] columns of the same width. The width is applied while measuring,
 * so every item is laid out at its final size from the first pass. A lone item, such as a header
 * card before the first page arrives, is centered instead of sitting in the first column.
 */
internal open class ColumnLayoutManager(
    context: Context,
    private val columns: () -> Int,
) : LinearLayoutManager(context, HORIZONTAL, false) {
    override fun onLayoutChildren(
        recycler: RecyclerView.Recycler,
        state: RecyclerView.State,
    ) {
        super.onLayoutChildren(recycler, state)
        if (state.itemCount != 1 || childCount != 1) return
        val child = getChildAt(0) ?: return
        val params = child.layoutParams as RecyclerView.LayoutParams
        val start = getDecoratedLeft(child) - params.leftMargin
        val itemWidth = getDecoratedMeasuredWidth(child) + params.leftMargin + params.rightMargin
        offsetChildrenHorizontal(paddingLeft + centeredItemStart(width - paddingLeft - paddingRight, itemWidth) - start)
    }

    override fun measureChildWithMargins(
        child: View,
        widthUsed: Int,
        heightUsed: Int,
    ) {
        val params = child.layoutParams as RecyclerView.LayoutParams
        params.width = columnItemWidth(width - paddingLeft - paddingRight, columns(), params.leftMargin + params.rightMargin)
        super.measureChildWithMargins(child, widthUsed, heightUsed)
    }
}

/**
 * Settles a horizontal list with an item flush to its start edge, keeping a [ColumnLayoutManager]
 * row aligned with the grid columns. Flings scroll freely and snap once they come to rest.
 */
internal class StartSnapHelper : SnapHelper() {
    private var list: RecyclerView? = null

    override fun attachToRecyclerView(recyclerView: RecyclerView?) {
        list = recyclerView
        super.attachToRecyclerView(recyclerView)
    }

    override fun calculateDistanceToFinalSnap(
        layoutManager: RecyclerView.LayoutManager,
        targetView: View,
    ): IntArray {
        val helper = OrientationHelper.createHorizontalHelper(layoutManager)
        return intArrayOf(helper.getDecoratedStart(targetView) - helper.startAfterPadding, 0)
    }

    override fun findSnapView(layoutManager: RecyclerView.LayoutManager): View? {
        // At the end of a finite list the last items cannot reach the start edge; leave them in view.
        if (list?.canScrollHorizontally(1) != true) return null
        val helper = OrientationHelper.createHorizontalHelper(layoutManager)
        return (0 until layoutManager.childCount)
            .mapNotNull(layoutManager::getChildAt)
            .minByOrNull { abs(helper.getDecoratedStart(it) - helper.startAfterPadding) }
    }

    override fun findTargetSnapPosition(
        layoutManager: RecyclerView.LayoutManager,
        velocityX: Int,
        velocityY: Int,
    ) = RecyclerView.NO_POSITION
}
