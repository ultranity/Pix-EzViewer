package com.perol.asdpl.pixivez.feature.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MainChromeTest {
    @Test
    fun showsAtTheTopEvenWithoutScroll() {
        assertEquals(true, mainChromeVisibility(dy = 0, canScrollUp = false))
        assertEquals(true, mainChromeVisibility(dy = 1, canScrollUp = false))
    }

    @Test
    fun followsScrollDirectionAwayFromTheTop() {
        assertEquals(false, mainChromeVisibility(dy = 1, canScrollUp = true))
        assertEquals(true, mainChromeVisibility(dy = -1, canScrollUp = true))
        assertNull(mainChromeVisibility(dy = 0, canScrollUp = true))
    }
}
