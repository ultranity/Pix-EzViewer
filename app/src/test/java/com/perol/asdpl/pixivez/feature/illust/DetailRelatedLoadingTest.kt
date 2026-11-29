package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailRelatedLoadingTest {
    @Test
    fun firstPageRequiresTapInManualModeAndTapOrExpandedBodyInAutoMode() {
        val initial = PagerState<Unit>()
        assertRequests(initial, autoLoad = false, RelatedLoadRequest.First, null, null, null)
        assertRequests(initial, autoLoad = true, RelatedLoadRequest.First, RelatedLoadRequest.First, null, null)
    }

    @Test
    fun nextPageRequiresFooterInManualModeAndScrollInAutoMode() {
        val page = PagerState(items = listOf(Unit), nextUrl = "next")
        assertRequests(page, autoLoad = false, null, null, null, RelatedLoadRequest.More)
        assertRequests(page, autoLoad = true, null, null, RelatedLoadRequest.More, null)
    }

    @Test
    fun loadingAndEndStopEveryTrigger() {
        for (mode in listOf(false, true)) {
            for (state in listOf(LoadState.LoadingFirst, LoadState.LoadingMore, LoadState.End)) {
                assertRequests(PagerState<Unit>(loadState = state), mode, null, null, null, null)
            }
        }
    }

    @Test
    fun retryRequiresExplicitAction() {
        for (mode in listOf(false, true)) {
            val firstError = PagerState<Unit>(loadState = LoadState.Error(IllegalStateException(), isFirstPage = true))
            val nextError = PagerState<Unit>(nextUrl = "next", loadState = LoadState.Error(IllegalStateException(), isFirstPage = false))
            assertRequests(firstError, mode, RelatedLoadRequest.Retry, null, null, RelatedLoadRequest.Retry)
            assertRequests(nextError, mode, null, null, null, RelatedLoadRequest.Retry)
        }
    }

    private fun assertRequests(
        state: PagerState<Unit>,
        autoLoad: Boolean,
        tap: RelatedLoadRequest?,
        expanded: RelatedLoadRequest?,
        scroll: RelatedLoadRequest?,
        footer: RelatedLoadRequest?,
    ) {
        assertEquals(tap, state.relatedLoadRequest(autoLoad, RelatedLoadTrigger.UserTap))
        assertEquals(expanded, state.relatedLoadRequest(autoLoad, RelatedLoadTrigger.BodyVisible))
        assertEquals(scroll, state.relatedLoadRequest(autoLoad, RelatedLoadTrigger.NearEnd))
        assertEquals(footer, state.relatedLoadRequest(autoLoad, RelatedLoadTrigger.Footer))
    }
}
