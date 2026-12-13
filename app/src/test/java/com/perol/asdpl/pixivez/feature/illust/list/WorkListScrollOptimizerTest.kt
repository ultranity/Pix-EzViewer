package com.perol.asdpl.pixivez.feature.illust.list

import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkListScrollOptimizerTest {
    @Test
    fun scrollImagePolicyStaysActiveDuringDraggingAndSlowSettling() {
        val policy = ScrollImagePolicy(fastFlingThresholdPx = 150, resumeThresholdPx = 50)

        assertNull(policy.onScrollStateChanged(RecyclerView.SCROLL_STATE_DRAGGING))
        assertFalse(policy.isPaused)
        assertNull(policy.onScrolled(dy = 220))
        assertFalse(policy.isPaused)

        assertNull(policy.onScrollStateChanged(RecyclerView.SCROLL_STATE_SETTLING))
        assertNull(policy.onScrolled(dy = 80))
        assertFalse(policy.isPaused)
    }

    @Test
    fun scrollImagePolicyPausesOnFastFlingAndResumesOnDecelerationOrIdle() {
        val policy = ScrollImagePolicy(fastFlingThresholdPx = 150, resumeThresholdPx = 50)

        policy.onScrollStateChanged(RecyclerView.SCROLL_STATE_SETTLING)
        assertEquals(true, policy.onScrolled(dy = 180))
        assertTrue(policy.isPaused)

        // Still settling above resume threshold -> stays paused.
        assertNull(policy.onScrolled(dy = 90))
        assertTrue(policy.isPaused)

        // Decelerated below resume threshold -> resumes before stopping.
        assertEquals(false, policy.onScrolled(dy = 40))
        assertFalse(policy.isPaused)

        // Fast upward fling pauses, then IDLE resumes immediately.
        assertEquals(true, policy.onScrolled(dy = -200))
        assertTrue(policy.isPaused)
        assertEquals(false, policy.onScrollStateChanged(RecyclerView.SCROLL_STATE_IDLE))
        assertFalse(policy.isPaused)
    }

    @Test
    fun computePreloadIndicesRespectsDirectionAndBounds() {
        assertEquals(
            10..19,
            computePreloadIndices(firstVisible = 4, lastVisible = 9, itemCount = 50, scrollingDown = true, lookahead = 10),
        )
        assertEquals(
            46..49,
            computePreloadIndices(firstVisible = 40, lastVisible = 45, itemCount = 50, scrollingDown = true, lookahead = 10),
        )
        assertTrue(
            computePreloadIndices(firstVisible = 44, lastVisible = 49, itemCount = 50, scrollingDown = true, lookahead = 10).isEmpty(),
        )

        assertEquals(
            0..3,
            computePreloadIndices(firstVisible = 4, lastVisible = 9, itemCount = 50, scrollingDown = false, lookahead = 10),
        )
        assertEquals(
            10..19,
            computePreloadIndices(firstVisible = 20, lastVisible = 25, itemCount = 50, scrollingDown = false, lookahead = 10),
        )
        assertTrue(
            computePreloadIndices(firstVisible = 0, lastVisible = 5, itemCount = 50, scrollingDown = false, lookahead = 10).isEmpty(),
        )
    }

    @Test
    fun preloadEligibilityOnlyAllowsNormalVisibility() {
        assertTrue(WorkVisibility.Normal.isPreloadEligible())
        assertFalse(WorkVisibility.Blocked.isPreloadEligible())
        assertFalse(WorkVisibility.Blurred.isPreloadEligible())
    }
}
