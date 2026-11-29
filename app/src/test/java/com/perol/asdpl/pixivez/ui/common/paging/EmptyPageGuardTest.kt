package com.perol.asdpl.pixivez.ui.common.paging

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyPageGuardTest {
    @Test
    fun pausesAfterConsecutiveEmptyPagesAndAllowsMoreAfterManualResume() {
        val first = EmptyPageGuard().recordPage(hasVisibleItems = false)
        assertTrue(first.paused)

        val resumed = first.resume()
        assertFalse(resumed.paused)
        val emptyPage = resumed.recordPage(hasVisibleItems = false)
        assertFalse(emptyPage.paused)
        assertTrue(emptyPage.recordPage(hasVisibleItems = false).paused)
        assertFalse(
            emptyPage.recordPage(hasVisibleItems = true).recordPage(hasVisibleItems = false).paused,
        )
    }
}
