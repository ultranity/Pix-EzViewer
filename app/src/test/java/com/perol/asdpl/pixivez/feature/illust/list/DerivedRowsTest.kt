package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DerivedRowsTest {
    @Test
    fun newPageWaitsForRowsBuiltFromItsItems() =
        runTest {
            val loading = PagerState<String>(loadState = LoadState.LoadingFirst)
            val loaded = PagerState(items = listOf("a", "b"), nextUrl = "next")
            val pages = MutableStateFlow(loading)
            val rows = MutableStateFlow(loading.items to 0)
            val seen = mutableListOf<Pair<PagerState<String>, Int>>()
            val collecting = launch(UnconfinedTestDispatcher(testScheduler)) { pages.withDerivedRows(rows).toList(seen) }

            pages.value = loaded
            rows.value = loaded.items to 2
            rows.value = loaded.items to 1
            pages.value = loaded.copy(loadState = LoadState.LoadingMore)
            collecting.cancel()

            assertEquals(
                listOf(
                    loading to 0,
                    loaded to 2,
                    loaded to 1,
                    loaded.copy(loadState = LoadState.LoadingMore) to 1,
                ),
                seen,
            )
        }
}
