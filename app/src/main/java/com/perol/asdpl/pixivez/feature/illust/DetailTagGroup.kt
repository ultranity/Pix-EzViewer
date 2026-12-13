package com.perol.asdpl.pixivez.feature.illust

import androidx.core.view.children
import com.google.android.material.chip.ChipGroup

/** The chips are bound once per work. Reflow from the source order whenever the sheet changes width. */
internal fun ChipGroup.packTags() {
    if (childCount < 2) return
    val chips = children.toList()
    addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
        if (right - left == oldRight - oldLeft) return@addOnLayoutChangeListener
        val order = packedTagOrder(chips.map { it.measuredWidth }, width - paddingLeft - paddingRight, chipSpacingHorizontal)
        if (order.indices.any { getChildAt(it) !== chips[order[it]] }) {
            order.forEach { bringChildToFront(chips[it]) }
        }
    }
}

/** Fill earlier gaps in source order. Only favor wide tags when that saves a whole row. */
internal fun packedTagOrder(
    widths: List<Int>,
    width: Int,
    spacing: Int,
): List<Int> {
    class Row {
        var remaining = width
        val indices = mutableListOf<Int>()
    }

    fun pack(indices: Iterable<Int>): List<Row> {
        val rows = mutableListOf<Row>()
        for (index in indices) {
            val size = widths[index]
            val row = rows.firstOrNull { it.remaining >= size } ?: Row().also(rows::add)
            row.indices.add(index)
            row.remaining -= size + spacing
        }
        return rows
    }

    val rows = pack(widths.indices)
    if (rows.size <= 2) return rows.flatMap { it.indices }
    val wideFirst = pack(widths.indices.sortedByDescending { widths[it] })
    if (wideFirst.size >= rows.size) return rows.flatMap { it.indices }
    // Keep the first tag first and the rest in their original order within each row.
    return wideFirst.sortedBy { it.indices.min() }.flatMap { it.indices.sorted() }
}
