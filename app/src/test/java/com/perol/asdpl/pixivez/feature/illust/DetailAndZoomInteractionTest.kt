package com.perol.asdpl.pixivez.feature.illust

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailAndZoomInteractionTest {
    @Test
    fun detailPagerPrefetchesBeforeReachingFinalWork() {
        assertFalse(shouldPrefetchMore(currentItem = 0, totalCount = 0))
        assertFalse(shouldPrefetchMore(currentItem = 10, totalCount = 30, prefetchMargin = 5))
        assertFalse(shouldPrefetchMore(currentItem = 23, totalCount = 30, prefetchMargin = 5))
        assertTrue(shouldPrefetchMore(currentItem = 24, totalCount = 30, prefetchMargin = 5))
        assertTrue(shouldPrefetchMore(currentItem = 29, totalCount = 30, prefetchMargin = 5))
        assertTrue(shouldPrefetchMore(currentItem = 0, totalCount = 3, prefetchMargin = 5))
    }

    @Test
    fun zoomDragDismissesOnDistanceOrFastDownwardFling() {
        val threshold = 420f
        assertFalse(shouldDismissOnDrag(dragDistancePx = 100f, velocityYPxPerSec = 200f, thresholdPx = threshold))
        assertFalse(shouldDismissOnDrag(dragDistancePx = 120f, velocityYPxPerSec = 1500f, thresholdPx = threshold))
        assertTrue(shouldDismissOnDrag(dragDistancePx = 420f, velocityYPxPerSec = 0f, thresholdPx = threshold))
        assertTrue(shouldDismissOnDrag(dragDistancePx = 200f, velocityYPxPerSec = 1200f, thresholdPx = threshold))
    }
}
