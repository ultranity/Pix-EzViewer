package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.WorkAction
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkActionsTest {
    @Test
    fun downloadOnlyBookmarksWhenTheDownloadSwitchIsOn() {
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, false, false, false, false))
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, false, false, false, true))
        assertEquals(BookmarkOperations(add = true), resolveBookmark(BookmarkRequest.Download, false, false, true, false))
        assertEquals(
            BookmarkOperations(add = true, follow = true),
            resolveBookmark(BookmarkRequest.Download, false, false, true, true),
        )
    }

    @Test
    fun linkedDownloadKeepsExistingBookmarksAndFollows() {
        assertEquals(BookmarkOperations(follow = true), resolveBookmark(BookmarkRequest.Download, true, false, true, true))
        assertEquals(BookmarkOperations(add = true), resolveBookmark(BookmarkRequest.Download, false, true, true, true))
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Download, true, true, true, true))
    }

    @Test
    fun directBookmarkUsesItsOwnSwitchAndRemovalNeverFollows() {
        for (downloadLink in listOf(false, true)) {
            assertEquals(
                BookmarkOperations(add = true, follow = true),
                resolveBookmark(BookmarkRequest.Add, false, false, downloadLink, true),
            )
            assertEquals(
                BookmarkOperations(add = true),
                resolveBookmark(BookmarkRequest.Add, false, false, downloadLink, false),
            )
            assertEquals(
                BookmarkOperations(remove = true),
                resolveBookmark(BookmarkRequest.Remove, true, false, downloadLink, true),
            )
        }
        assertEquals(BookmarkOperations(), resolveBookmark(BookmarkRequest.Remove, false, false, true, true))
    }

    @Test
    fun privateOrTaggedBookmarkCanUpdateAnExistingBookmark() {
        assertEquals(
            BookmarkOperations(add = true),
            resolveBookmark(BookmarkRequest.Add, true, false, false, false, updateBookmark = true),
        )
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
