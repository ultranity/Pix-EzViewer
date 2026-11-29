package com.perol.asdpl.pixivez.ui.common

import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

fun RecyclerView.linear(
    vertical: Boolean = true,
    reverse: Boolean = false,
): RecyclerView {
    layoutManager =
        LinearLayoutManager(
            context,
            if (vertical) LinearLayoutManager.VERTICAL else LinearLayoutManager.HORIZONTAL,
            reverse,
        )
    return this
}
