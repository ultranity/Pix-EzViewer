package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.WorkAction
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailSheetStateTest {
    private val rule = newRule()

    @Test
    fun fittingArtworkNeverMovesTheSheet() {
        for (state in DetailSheetState.entries) {
            assertEquals(state, rule.next(state, imageFirst = false, dy = 40, atEnd = true))
            assertEquals(state, rule.next(state, imageFirst = false, dy = -400, atEnd = false))
        }
    }

    @Test
    fun scrollingDownHidesTheCollapsedSheetAndOpensItOnlyAtTheEnd() {
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 8, atEnd = false))
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 8, atEnd = false))
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 8, atEnd = true))
        assertEquals(DetailSheetState.HalfExpanded, newRule().next(DetailSheetState.Collapsed, IMAGE_FIRST, 8, atEnd = true))
    }

    @Test
    fun layoutPassesWithoutScrollingNeverOpenTheSheet() {
        for (state in DetailSheetState.entries) {
            assertEquals(state, rule.next(state, IMAGE_FIRST, 0, atEnd = true))
        }
    }

    @Test
    fun openedSheetStaysOpenWhileScrollingDown() {
        for (state in listOf(DetailSheetState.HalfExpanded, DetailSheetState.Expanded)) {
            assertEquals(state, rule.next(state, IMAGE_FIRST, 8, atEnd = false))
            assertEquals(state, rule.next(state, IMAGE_FIRST, 8, atEnd = true))
        }
    }

    @Test
    fun smallUpwardJitterKeepsTheState() {
        for (state in DetailSheetState.entries) {
            assertEquals(state, newRule().next(state, IMAGE_FIRST, -(COLLAPSE_DISTANCE - 1), atEnd = false))
        }
    }

    @Test
    fun deliberateUpwardScrollCollapsesOpenAndHiddenSheets() {
        for (state in listOf(DetailSheetState.Hidden, DetailSheetState.HalfExpanded, DetailSheetState.Expanded)) {
            val fresh = newRule()
            // Fling-sized steps add up across scroll callbacks.
            assertEquals(state, fresh.next(state, IMAGE_FIRST, -30, atEnd = false))
            assertEquals(DetailSheetState.Collapsed, fresh.next(state, IMAGE_FIRST, -30, atEnd = false))
        }
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, -400, atEnd = false))
    }

    @Test
    fun scrollingDownOrDraggingRestartsTheUpwardDistance() {
        val open = DetailSheetState.HalfExpanded
        assertEquals(open, rule.next(open, IMAGE_FIRST, -40, atEnd = false))
        assertEquals(open, rule.next(open, IMAGE_FIRST, 1, atEnd = false))
        assertEquals(open, rule.next(open, IMAGE_FIRST, -40, atEnd = false))
        rule.reset()
        assertEquals(open, rule.next(open, IMAGE_FIRST, -40, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, rule.next(open, IMAGE_FIRST, -8, atEnd = false))
    }

    @Test
    fun collapsingNearTheEndDoesNotReopenWhenTheLastPictureIsSeenAgain() {
        // Reaching the end opens; scrolling back up a little collapses it.
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 20, atEnd = true))
        rule.onSettled(DetailSheetState.HalfExpanded)
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.HalfExpanded, IMAGE_FIRST, -60, atEnd = false))
        rule.onSettled(DetailSheetState.Collapsed)
        // Back down to the end: the header comes back, the sheet stays collapsed.
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 40, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 20, atEnd = true))
        // A full screen away and back opens it again.
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, -REARM_DISTANCE, atEnd = false))
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, REARM_DISTANCE - 1, atEnd = false))
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 1, atEnd = true))
    }

    @Test
    fun draggingTheSheetDownAtTheEndKeepsItCollapsed() {
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 20, atEnd = true))
        rule.onSettled(DetailSheetState.HalfExpanded)
        // The user drags it down while the end is still in view.
        rule.reset()
        rule.onSettled(DetailSheetState.Collapsed)
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, -10, atEnd = false))
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 10, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 10, atEnd = true))
    }

    @Test
    fun aTapOpenedSheetCollapsedNearTheEndStaysCollapsedThere() {
        // Opened by a tap before the end, then collapsed by scrolling up after reaching it.
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.HalfExpanded, IMAGE_FIRST, 20, atEnd = true))
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.HalfExpanded, IMAGE_FIRST, -60, atEnd = false))
        rule.onSettled(DetailSheetState.Collapsed)
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 50, atEnd = false))
        assertEquals(DetailSheetState.Collapsed, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 10, atEnd = true))
    }

    @Test
    fun aListThatNeverScrolledToTheEndStillOpensThereFirstTime() {
        // Collapsing far from the end (the end has not been seen yet) leaves the end trigger in place.
        rule.onSettled(DetailSheetState.Collapsed)
        assertEquals(DetailSheetState.Hidden, rule.next(DetailSheetState.Collapsed, IMAGE_FIRST, 500, atEnd = false))
        assertEquals(DetailSheetState.HalfExpanded, rule.next(DetailSheetState.Hidden, IMAGE_FIRST, 5, atEnd = true))
    }

    private fun newRule() = DetailSheetScrollRule(COLLAPSE_DISTANCE).apply { rearmDistance = REARM_DISTANCE }

    @Test
    fun tapsLongPressesAndHorizontalSwipesAreNotArtworkSwipes() {
        assertEquals(null, swipe(dx = 2f, dy = 6f))
        assertEquals(null, swipe(dx = 200f, dy = 60f))
        // Past the slop but short and slow: not deliberate.
        assertEquals(null, swipe(dy = -30f, velocityY = -100f))
    }

    @Test
    fun longOrFlungVerticalDragsAreArtworkSwipes() {
        assertEquals(ArtworkSwipe.Up, swipe(dy = -60f))
        assertEquals(ArtworkSwipe.Down, swipe(dy = 60f))
        assertEquals(ArtworkSwipe.Up, swipe(dy = -20f, velocityY = -900f))
        // A fling must go the way the finger went.
        assertEquals(null, swipe(dy = -20f, velocityY = 900f))
    }

    @Test
    fun swipesTheListCouldScrollBelongToTheList() {
        assertEquals(null, swipe(dy = -60f, couldScrollDown = true))
        assertEquals(null, swipe(dy = 60f, couldScrollUp = true))
        assertEquals(ArtworkSwipe.Down, swipe(dy = 60f, couldScrollDown = true))
    }

    @Test
    fun anySwipeOnFittingArtworkDismissesAnOpenedSheet() {
        for (direction in ArtworkSwipe.entries) {
            for (open in listOf(DetailSheetState.HalfExpanded, DetailSheetState.Expanded)) {
                assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkSwipe(open, imageFirst = false, direction))
            }
            assertEquals(
                DetailSheetState.Collapsed,
                detailSheetAfterArtworkSwipe(DetailSheetState.Collapsed, imageFirst = false, direction),
            )
        }
    }

    @Test
    fun imageFirstArtworkOnlyCollapsesOnASwipeDownAtItsStart() {
        for (state in DetailSheetState.entries) {
            assertEquals(state, detailSheetAfterArtworkSwipe(state, IMAGE_FIRST, ArtworkSwipe.Up))
        }
        for (state in listOf(DetailSheetState.Hidden, DetailSheetState.HalfExpanded, DetailSheetState.Expanded)) {
            assertEquals(DetailSheetState.Collapsed, detailSheetAfterArtworkSwipe(state, IMAGE_FIRST, ArtworkSwipe.Down))
        }
    }

    private fun swipe(
        dx: Float = 0f,
        dy: Float,
        velocityY: Float = 0f,
        couldScrollUp: Boolean = false,
        couldScrollDown: Boolean = false,
    ) = artworkSwipe(dx, dy, velocityY, touchSlop = 8, distance = 48, minimumFlingVelocity = 400, couldScrollUp, couldScrollDown)

    @Test
    fun onlyEnabledDownloadModeUsesDownloadAsThePrimaryAction() {
        for (action in WorkAction.entries) {
            assertEquals(WorkAction.Bookmark, detailFabAction(false, action))
            val expected = if (action == WorkAction.Download) WorkAction.Download else WorkAction.Bookmark
            assertEquals(expected, detailFabAction(true, action))
        }
    }

    private companion object {
        const val COLLAPSE_DISTANCE = 48
        const val REARM_DISTANCE = 600
        const val IMAGE_FIRST = true
    }
}
