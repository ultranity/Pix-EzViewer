package com.perol.asdpl.pixivez.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainActivityPagerRestoreTest {
    @Test
    fun firstLaunchUsesConfiguredFirstPage() {
        assertEquals(0, resolveInitialPagerPage(restoredPage = null, restoringViewState = false, firstPage = 0))
        assertEquals(2, resolveInitialPagerPage(restoredPage = null, restoringViewState = false, firstPage = 2))
    }

    @Test
    fun restoredPageOverridesFirstPageInBothDirections() {
        // Novel tab 3 (index 2) -> Illust -> restore -> Novel must keep index 2 rather than resetting to firstPage 0.
        assertEquals(2, resolveInitialPagerPage(restoredPage = 2, restoringViewState = true, firstPage = 0))
        // Illust tab 2 (index 1) -> Novel -> restore -> Illust must keep index 1 rather than resetting to firstPage 0.
        assertEquals(1, resolveInitialPagerPage(restoredPage = 1, restoringViewState = true, firstPage = 0))
        // Even if switching after activity restore, saved page still takes precedence.
        assertEquals(2, resolveInitialPagerPage(restoredPage = 2, restoringViewState = false, firstPage = 0))
    }

    @Test
    fun restoringViewHierarchyWithoutExplicitPageDoesNotClobberViewPagerState() {
        assertNull(resolveInitialPagerPage(restoredPage = null, restoringViewState = true, firstPage = 0))
    }
}
