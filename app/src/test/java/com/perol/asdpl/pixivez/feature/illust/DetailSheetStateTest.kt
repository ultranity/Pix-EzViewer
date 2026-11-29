package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.WorkAction
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailSheetStateTest {
    @Test
    fun artworkScrollHidesOnlyUntilTheUserScrollsBackOrReachesTheEnd() {
        assertEquals(DetailSheetState.Hidden, detailSheetAfterArtworkScroll(DetailSheetState.Collapsed, 8, atEnd = false))
        assertEquals(DetailSheetState.Hidden, detailSheetAfterArtworkScroll(DetailSheetState.Hidden, 8, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkScroll(DetailSheetState.Hidden, -8, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkScroll(DetailSheetState.Hidden, 8, atEnd = true))
        assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkScroll(DetailSheetState.Collapsed, 8, atEnd = true))
        assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkScroll(DetailSheetState.Collapsed, 0, atEnd = false))
    }

    @Test
    fun artworkScrollPreservesExplicitlyOpenedInfo() {
        for (state in listOf(DetailSheetState.HalfExpanded, DetailSheetState.Expanded)) {
            assertEquals(state, detailSheetAfterArtworkScroll(state, 8, atEnd = false))
            assertEquals(state, detailSheetAfterArtworkScroll(state, -8, atEnd = true))
        }
    }

    @Test
    fun onlyEnabledDownloadModeUsesDownloadAsThePrimaryAction() {
        for (action in WorkAction.entries) {
            assertEquals(WorkAction.Bookmark, detailFabAction(false, action))
            val expected = if (action == WorkAction.Download) WorkAction.Download else WorkAction.Bookmark
            assertEquals(expected, detailFabAction(true, action))
        }
    }
}
