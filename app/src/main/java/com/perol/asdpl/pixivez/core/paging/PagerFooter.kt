package com.perol.asdpl.pixivez.core.paging

import com.chad.brvah.loadmore.LoadMoreStatus
import com.perol.asdpl.pixivez.base.LBaseQuickAdapter

internal fun LBaseQuickAdapter<*, *>.renderPagerFooter(state: PagerState<*>) {
    val status = when (state.loadState) {
        LoadState.Idle -> if (state.nextUrl == null) return else LoadMoreStatus.Complete
        is LoadState.Error -> LoadMoreStatus.Fail
        LoadState.End -> LoadMoreStatus.End
        else -> return
    }
    val module = loadMoreModule
    if (!module.showLoadMoreView()) {
        // BRVAH resets the footer when the first list is installed. Insert it before updating it.
        module.isEnableLoadMore = false
        loadMoreComplete()
        module.isEnableLoadMore = true
    }
    if (module.loadMoreStatus == status) return
    when (status) {
        LoadMoreStatus.Complete -> loadMoreComplete()
        LoadMoreStatus.Fail -> loadMoreFail()
        LoadMoreStatus.End -> loadMoreEnd()
        else -> Unit
    }
}
