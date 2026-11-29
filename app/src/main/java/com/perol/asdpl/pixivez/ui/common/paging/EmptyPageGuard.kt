package com.perol.asdpl.pixivez.ui.common.paging

internal data class EmptyPageGuard(
    val limit: Int = 1,
    val emptyPages: Int = 0,
) {
    val paused get() = emptyPages >= limit

    fun recordPage(hasVisibleItems: Boolean) = copy(emptyPages = if (hasVisibleItems) 0 else emptyPages + 1)

    fun resume() =
        if (paused) {
            EmptyPageGuard((limit * 2L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        } else {
            this
        }
}
