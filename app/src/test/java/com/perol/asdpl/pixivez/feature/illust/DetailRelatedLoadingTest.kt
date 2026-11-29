package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailRelatedLoadingTest {
    @Test
    fun firstPageNeedsATapWhenOffAndAlsoLoadsInReachOtherwise() {
        val initial = PagerState<Unit>()
        assertRequests(initial, RelatedAutoLoad.Off, RelatedLoadRequest.First, null, null, null)
        assertRequests(initial, RelatedAutoLoad.FirstPage, RelatedLoadRequest.First, RelatedLoadRequest.First, null, null)
        assertRequests(initial, RelatedAutoLoad.All, RelatedLoadRequest.First, RelatedLoadRequest.First, null, null)
    }

    @Test
    fun laterPagesNeedTheFooterUnlessEverythingAutoLoads() {
        val page = PagerState(items = listOf(Unit), nextUrl = "next")
        assertRequests(page, RelatedAutoLoad.Off, null, null, null, RelatedLoadRequest.More)
        assertRequests(page, RelatedAutoLoad.FirstPage, null, null, null, RelatedLoadRequest.More)
        assertRequests(page, RelatedAutoLoad.All, null, null, RelatedLoadRequest.More, null)
    }

    @Test
    fun loadingAndEndStopEveryTrigger() {
        for (level in RelatedAutoLoad.entries) {
            for (state in listOf(LoadState.LoadingFirst, LoadState.LoadingMore, LoadState.End)) {
                assertRequests(PagerState<Unit>(loadState = state), level, null, null, null, null)
            }
        }
    }

    @Test
    fun retryRequiresExplicitAction() {
        for (level in RelatedAutoLoad.entries) {
            val firstError = PagerState<Unit>(loadState = LoadState.Error(IllegalStateException(), isFirstPage = true))
            val nextError = PagerState<Unit>(nextUrl = "next", loadState = LoadState.Error(IllegalStateException(), isFirstPage = false))
            assertRequests(firstError, level, RelatedLoadRequest.Retry, null, null, RelatedLoadRequest.Retry)
            assertRequests(nextError, level, null, null, null, RelatedLoadRequest.Retry)
        }
    }

    private fun assertRequests(
        state: PagerState<Unit>,
        level: RelatedAutoLoad,
        tap: RelatedLoadRequest?,
        inReach: RelatedLoadRequest?,
        scroll: RelatedLoadRequest?,
        footer: RelatedLoadRequest?,
    ) {
        assertEquals(tap, state.relatedLoadRequest(level, RelatedLoadTrigger.UserTap))
        assertEquals(inReach, state.relatedLoadRequest(level, RelatedLoadTrigger.BodyVisible))
        assertEquals(scroll, state.relatedLoadRequest(level, RelatedLoadTrigger.NearEnd))
        assertEquals(footer, state.relatedLoadRequest(level, RelatedLoadTrigger.Footer))
    }
}
