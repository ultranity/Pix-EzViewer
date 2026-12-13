package com.perol.asdpl.pixivez.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainActivityPagerRestoreTest {
    @Test
    fun firstLaunchUsesConfiguredFirstPage() {
        assertEquals(
            0,
            resolveInitialPagerPage(
                restoredPage = null,
                hasExplicitPagerState = false,
                restoringLegacyViewState = false,
                firstPage = 0,
            ),
        )
        assertEquals(
            2,
            resolveInitialPagerPage(
                restoredPage = null,
                hasExplicitPagerState = false,
                restoringLegacyViewState = false,
                firstPage = 2,
            ),
        )
    }

    @Test
    fun restoredPageOverridesFirstPageInBothDirections() {
        // Novel tab 3 (index 2) -> Illust -> recreate -> Novel keeps index 2 rather than resetting to firstPage 0.
        assertEquals(
            2,
            resolveInitialPagerPage(
                restoredPage = 2,
                hasExplicitPagerState = true,
                restoringLegacyViewState = false,
                firstPage = 0,
            ),
        )
        // Illust tab 2 (index 1) -> Novel -> recreate -> Illust keeps index 1 rather than resetting to firstPage 0.
        assertEquals(
            1,
            resolveInitialPagerPage(
                restoredPage = 1,
                hasExplicitPagerState = true,
                restoringLegacyViewState = false,
                firstPage = 0,
            ),
        )
    }

    @Test
    fun firstSwitchToNeverVisitedModeAfterRecreationUsesConfiguredFirstPage() {
        // Activity recreated with explicit pager state for the active mode, then user switches for the first time
        // to the other mode (which has no saved page): must initialize to appSettings.firstPage.
        assertEquals(
            2,
            resolveInitialPagerPage(
                restoredPage = null,
                hasExplicitPagerState = true,
                restoringLegacyViewState = false,
                firstPage = 2,
            ),
        )
        assertEquals(
            1,
            resolveInitialPagerPage(
                restoredPage = null,
                hasExplicitPagerState = true,
                restoringLegacyViewState = false,
                firstPage = 1,
            ),
        )
    }

    @Test
    fun restoringLegacyViewHierarchyWithoutExplicitStateDoesNotClobberViewPager() {
        assertNull(
            resolveInitialPagerPage(
                restoredPage = null,
                hasExplicitPagerState = false,
                restoringLegacyViewState = true,
                firstPage = 2,
            ),
        )
    }
}
