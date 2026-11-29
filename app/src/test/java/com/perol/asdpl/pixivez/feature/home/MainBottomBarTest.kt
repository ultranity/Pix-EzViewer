package com.perol.asdpl.pixivez.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainBottomBarTest {
    @Test
    fun showsAtTheTopEvenWithoutScroll() {
        assertEquals(true, mainBottomBarVisibility(dy = 0, canScrollUp = false))
        assertEquals(true, mainBottomBarVisibility(dy = 1, canScrollUp = false))
    }

    @Test
    fun followsScrollDirectionAwayFromTheTop() {
        assertEquals(false, mainBottomBarVisibility(dy = 1, canScrollUp = true))
        assertEquals(true, mainBottomBarVisibility(dy = -1, canScrollUp = true))
        assertNull(mainBottomBarVisibility(dy = 0, canScrollUp = true))
    }
}
