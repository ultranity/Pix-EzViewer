package com.perol.asdpl.pixivez.feature.novel

import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NovelFollowEmptyStateTest {
    @Test
    fun emptyMessageRequiresAFinishedFollowListWithoutItems() {
        assertTrue(PagerState<Unit>(loadState = LoadState.End).isEmptyFollowPage(NOVEL_TAG.Follow))
        assertFalse(PagerState(listOf(Unit), loadState = LoadState.End).isEmptyFollowPage(NOVEL_TAG.Follow))
        assertFalse(PagerState<Unit>(loadState = LoadState.End).isEmptyFollowPage(NOVEL_TAG.Rank))
    }

    @Test
    fun pendingOrFailedRequestsDoNotShowTheEmptyMessage() {
        val states =
            listOf(
                LoadState.Idle,
                LoadState.LoadingFirst,
                LoadState.LoadingMore,
                LoadState.Error(IllegalStateException(), isFirstPage = true),
            )
        states.forEach { state ->
            assertFalse(PagerState<Unit>(loadState = state).isEmptyFollowPage(NOVEL_TAG.Follow))
        }
    }
}
