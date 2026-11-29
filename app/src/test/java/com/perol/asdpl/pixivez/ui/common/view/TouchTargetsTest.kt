package com.perol.asdpl.pixivez.ui.common.view

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchTargetsTest {
    private val limit = TouchBox(0, 0, 200, 60)

    @Test
    fun largeEnoughBoxesStayAsTheyAre() {
        assertEquals(listOf(TouchBox(10, 0, 70, 60)), expandTouchTargets(listOf(TouchBox(10, 0, 70, 60)), 48, limit))
    }

    @Test
    fun smallBoxesGrowAroundTheirCentreInsideTheLimit() {
        // A 20px tall item in a 60px row grows to 48px around its middle.
        assertEquals(listOf(TouchBox(60, 6, 108, 54)), expandTouchTargets(listOf(TouchBox(70, 20, 98, 40)), 48, limit))
        // At the start of the area it grows only towards the end; near the end only towards the start.
        assertEquals(listOf(TouchBox(0, 0, 48, 48)), expandTouchTargets(listOf(TouchBox(0, 0, 30, 20)), 48, limit))
        assertEquals(listOf(TouchBox(152, 12, 200, 60)), expandTouchTargets(listOf(TouchBox(180, 40, 200, 60)), 48, limit))
    }

    @Test
    fun neighboursOnOneLineMeetHalfway() {
        val grown = expandTouchTargets(listOf(TouchBox(0, 20, 30, 40), TouchBox(40, 20, 70, 40)), 48, limit)
        assertEquals(listOf(TouchBox(0, 6, 35, 54), TouchBox(35, 6, 79, 54)), grown)
    }

    @Test
    fun itemsOnStackedLinesMeetHalfwayBetweenTheLines() {
        // A count on the first line and the work ID below it on the second.
        val grown = expandTouchTargets(listOf(TouchBox(0, 4, 60, 24), TouchBox(0, 28, 60, 48)), 48, limit)
        assertEquals(listOf(TouchBox(0, 0, 60, 26), TouchBox(0, 26, 60, 60)), grown)
    }
}
