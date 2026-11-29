package com.perol.asdpl.pixivez.ui.common.paging

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NextUrlPagerTest {
    @Test
    fun concurrentLoadMoreOnlyRequestsOnePage() =
        runTest {
            val response = CompletableDeferred<Page<Int>>()
            val requests = mutableListOf<String>()
            val pager =
                NextUrlPager(
                    firstPage = { Page(listOf(1), "second") },
                    nextPage = {
                        requests.add(it)
                        response.await()
                    },
                )

            assertNull(pager.loadMore())
            pager.refresh()
            launch { pager.loadMore() }
            launch { pager.loadMore() }
            runCurrent()

            assertEquals(LoadState.LoadingMore, pager.state.value.loadState)
            assertEquals(listOf("second"), requests)
            response.complete(Page(listOf(2), "third"))
            runCurrent()

            assertEquals(PagerState(listOf(1, 2), "third", LoadState.Idle), pager.state.value)
        }

    @Test
    fun refreshRejectsOldLoadMoreEvenWhenItCompletesAfterRefresh() =
        runTest {
            val oldMore = CompletableDeferred<Page<Int>>()
            val refreshedFirst = CompletableDeferred<Page<Int>>()
            var firstRequests = 0
            val pager =
                NextUrlPager(
                    firstPage = {
                        if (firstRequests++ == 0) {
                            Page(listOf(1), "old cursor")
                        } else {
                            refreshedFirst.await()
                        }
                    },
                    nextPage = { oldMore.await() },
                )

            pager.refresh()
            val beforeRefresh = pager.state.value.items
            val more = launch { assertNull(pager.loadMore()) }
            runCurrent()
            launch { pager.refresh() }
            runCurrent()
            assertEquals(LoadState.LoadingFirst, pager.state.value.loadState)
            assertNull(pager.loadMore())

            refreshedFirst.complete(Page(listOf(3), "new cursor"))
            runCurrent()
            oldMore.complete(Page(listOf(2), "stale cursor"))
            more.join()

            assertEquals(listOf(1), beforeRefresh)
            assertEquals(PagerState(listOf(3), "new cursor", LoadState.Idle), pager.state.value)
        }

    @Test
    fun newSearchDoesNotShowPreviousResultsAfterAnError() =
        runTest {
            val newSearch = CompletableDeferred<Page<Int>>()
            var firstRequests = 0
            val pager =
                NextUrlPager(
                    firstPage = { if (firstRequests++ == 0) Page(listOf(1), "old cursor") else newSearch.await() },
                    nextPage = { error("Old cursor must be discarded") },
                )

            pager.refresh()
            launch { pager.refresh(clearItems = true) }
            runCurrent()
            assertEquals(PagerState<Int>(loadState = LoadState.LoadingFirst), pager.state.value)
            val error = IllegalStateException("New search failed")
            newSearch.completeExceptionally(error)
            runCurrent()

            val failed = pager.state.value
            val failure = failed.loadState as LoadState.Error
            assertEquals(emptyList<Int>(), failed.items)
            assertNull(failed.nextUrl)
            assertEquals(true, failure.isFirstPage)
            assertEquals(error.message, failure.throwable.message)
            assertNull(pager.loadMore())
        }

    @Test
    fun laterRefreshRejectsEarlierFirstPageError() =
        runTest {
            val oldFirst = CompletableDeferred<Page<Int>>()
            var requests = 0
            val pager =
                NextUrlPager(
                    firstPage = { if (requests++ == 0) oldFirst.await() else Page(listOf(2), null) },
                    nextPage = { error("No cursor") },
                )

            val older = launch { assertNull(pager.refresh()) }
            runCurrent()
            pager.refresh()
            oldFirst.completeExceptionally(IllegalStateException("stale error"))
            older.join()

            assertEquals(PagerState(listOf(2), null, LoadState.End), pager.state.value)
        }

    @Test
    fun retryRepeatsTheFailedRequestAndPreservesLoadedItems() =
        runTest {
            val firstError = IllegalStateException("first failed")
            val moreError = IllegalStateException("more failed")
            var firstAttempts = 0
            val moreAttempts = mutableListOf<String>()
            val pager =
                NextUrlPager(
                    firstPage = {
                        if (firstAttempts++ == 0) throw firstError
                        Page(listOf(1), "second")
                    },
                    nextPage = { url ->
                        moreAttempts.add(url)
                        if (moreAttempts.size == 1) throw moreError
                        Page(listOf(2), null)
                    },
                )

            assertNull(pager.refresh())
            val first = pager.state.value.loadState as LoadState.Error
            assertSame(firstError, first.throwable)
            assertEquals(true, first.isFirstPage)
            assertNull(pager.loadMore())
            pager.retry()
            assertEquals(PagerState(listOf(1), "second", LoadState.Idle), pager.state.value)

            assertNull(pager.loadMore())
            val more = pager.state.value.loadState as LoadState.Error
            assertSame(moreError, more.throwable)
            assertEquals(false, more.isFirstPage)
            assertEquals(listOf(1), pager.state.value.items)
            assertEquals("second", pager.state.value.nextUrl)
            pager.retry()

            assertEquals(listOf("second", "second"), moreAttempts)
            assertEquals(PagerState(listOf(1, 2), null, LoadState.End), pager.state.value)
        }

    @Test
    fun endIgnoresLoadMoreAndRetryAndItemsDoNotAliasTheResponse() =
        runTest {
            val response = mutableListOf(1, 2)
            val pager =
                NextUrlPager(
                    firstPage = { Page(response, " ") },
                    nextPage = { error("No cursor") },
                )
            pager.refresh()
            response += 3

            assertEquals(PagerState(listOf(1, 2), null, LoadState.End), pager.state.value)
            assertNull(pager.loadMore())
            assertNull(pager.retry())
        }

    @Test
    fun cancellationRestoresLastCompletedStateAndCanLoadAgain() =
        runTest {
            var requests = 0
            val pager =
                NextUrlPager(
                    firstPage = { Page(listOf(1), "second") },
                    nextPage = {
                        if (requests++ == 0) awaitCancellation()
                        Page(listOf(2), null)
                    },
                )
            pager.refresh()
            val loading = launch { pager.loadMore() }
            runCurrent()
            loading.cancelAndJoin()

            assertEquals(PagerState(listOf(1), "second", LoadState.Idle), pager.state.value)
            pager.loadMore()
            assertEquals(PagerState(listOf(1, 2), null, LoadState.End), pager.state.value)
        }
}
