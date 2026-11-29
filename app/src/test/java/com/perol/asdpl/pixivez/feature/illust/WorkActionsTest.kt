package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.WorkAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkActionsTest {
    @Test
    fun downloadOnlyBookmarksWhenTheDownloadSwitchIsOn() {
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, false, false, LinkedActions(false, false)))
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, false, false, LinkedActions(false, true)))
        assertEquals(BookmarkOperations(add = true), resolveBookmark(BookmarkRequest.Download, false, false, LinkedActions(true, false)))
        assertEquals(
            BookmarkOperations(add = true, follow = true),
            resolveBookmark(BookmarkRequest.Download, false, false, LinkedActions(true, true)),
        )
    }

    @Test
    fun linkedDownloadKeepsExistingBookmarksAndFollows() {
        assertEquals(BookmarkOperations(follow = true), resolveBookmark(BookmarkRequest.Download, true, false, LinkedActions(true, true)))
        assertEquals(BookmarkOperations(add = true), resolveBookmark(BookmarkRequest.Download, false, true, LinkedActions(true, true)))
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, true, true, LinkedActions(true, true)))
    }

    @Test
    fun directBookmarkUsesItsOwnSwitchAndRemovalNeverFollows() {
        for (downloadLink in listOf(false, true)) {
            assertEquals(
                BookmarkOperations(add = true, follow = true),
                resolveBookmark(BookmarkRequest.Add, false, false, LinkedActions(downloadLink, true)),
            )
            assertEquals(
                BookmarkOperations(add = true),
                resolveBookmark(BookmarkRequest.Add, false, false, LinkedActions(downloadLink, false)),
            )
            assertEquals(
                BookmarkOperations(remove = true),
                resolveBookmark(BookmarkRequest.Remove, true, false, LinkedActions(downloadLink, true)),
            )
        }
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Remove, false, false, LinkedActions(true, true)))
    }

    @Test
    fun privateOrTaggedBookmarkCanUpdateAnExistingBookmark() {
        assertEquals(
            BookmarkOperations(add = true),
            resolveBookmark(BookmarkRequest.Add, true, false, LinkedActions(false, false), updateBookmark = true),
        )
    }

    @Test
    fun theDetailSwitchOnlyTurnsOffLinkedActionsOnTheDetailPage() {
        for (download in listOf(false, true)) {
            for (follow in listOf(false, true)) {
                for (ignore in listOf(false, true)) {
                    assertEquals(LinkedActions(download, follow), linkedActions(ActionSource.List, download, follow, ignore))
                }
                assertEquals(LinkedActions(download, follow), linkedActions(ActionSource.Detail, download, follow, false))
                assertEquals(LinkedActions(false, false), linkedActions(ActionSource.Detail, download, follow, true))
            }
        }
    }

    @Test
    fun ignoredLinkedActionsLeaveDetailDownloadsAndBookmarksAlone() {
        val ignored = linkedActions(ActionSource.Detail, true, true, true)
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, false, false, ignored))
        assertEquals(BookmarkOperations(add = true), resolveBookmark(BookmarkRequest.Add, false, false, ignored))
    }

    @Test
    fun oneTapActionBookmarksAndFollowsEvenWithBothSwitchesOff() {
        assertEquals(
            BookmarkOperations(add = true, follow = true),
            resolveBookmark(BookmarkRequest.Download, false, false, LinkedActions.All),
        )
        assertEquals(BookmarkOperations(follow = true), resolveBookmark(BookmarkRequest.Download, true, false, LinkedActions.All))
        assertTrue(WorkAction.BookmarkDownloadFollow in WorkAction.tapActions)
        assertTrue(WorkAction.BookmarkDownloadFollow in WorkAction.longPressActions)
    }

    @Test
    fun detailFabFollowsTheDownloadActionOnlyWhenEnabled() {
        WorkAction.tapActions.forEach { action ->
            assertEquals(WorkAction.Bookmark, detailFabAction(false, action))
            val expected = if (action == WorkAction.Download) WorkAction.Download else WorkAction.Bookmark
            assertEquals(expected, detailFabAction(true, action))
        }
    }
}
