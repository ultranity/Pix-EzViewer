package com.perol.asdpl.pixivez.ui.common.paging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagerFooterTest {
    private val firstPage = PagerState<String>()
    private val nextPage = PagerState(items = listOf("item"), nextUrl = "next")

    @Test
    fun footerOffersManualPagingOnlyWhenThereIsANextPage() {
        assertNull(firstPage.footerStatus(hasItems = false))
        assertNull(nextPage.copy(loadState = LoadState.LoadingFirst).footerStatus(hasItems = true))
        assertEquals(PagerFooterStatus.More, nextPage.footerStatus(hasItems = true))
        assertEquals(PagerFooterStatus.More, nextPage.footerStatus(hasItems = false))
        assertEquals(
            PagerFooterStatus.Loading,
            nextPage.copy(loadState = LoadState.LoadingMore).footerStatus(hasItems = false),
        )
    }

    @Test
    fun footerShowsFirstPageLoadingWhenItIsTheOnlyIndicator() {
        val loading = firstPage.copy(loadState = LoadState.LoadingFirst)
        assertEquals(PagerFooterStatus.Loading, loading.footerStatus(hasItems = false, showInitialLoading = true))
    }

    @Test
    fun workGridUsesItsExistingEmptyStateForAListWithoutRows() {
        val failed = nextPage.copy(loadState = LoadState.Error(IllegalStateException(), isFirstPage = false))
        val ended = nextPage.copy(nextUrl = null, loadState = LoadState.End)

        assertEquals(PagerFooterStatus.Retry, failed.footerStatus(hasItems = true))
        assertEquals(PagerFooterStatus.End, ended.footerStatus(hasItems = true))
        assertNull(failed.footerStatus(hasItems = false))
        assertNull(ended.footerStatus(hasItems = false))
    }
}
