package com.perol.asdpl.pixivez.feature.illust

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchTargetSpanTest {
    @Test
    fun largeEnoughSpansStayAsTheyAre() {
        assertEquals(10..70, touchTargetSpan(10, 70, 48, 0, 200))
    }

    @Test
    fun shortSpansGrowAroundTheirCentre() {
        // A 20px tall count in a 60px row grows to 48px around its middle.
        assertEquals(6..54, touchTargetSpan(20, 40, 48, 0, 60))
    }

    @Test
    fun grownSpansStayInsideTheirLimits() {
        // At the start of the metadata area it grows only towards the end.
        assertEquals(0..48, touchTargetSpan(0, 30, 48, 0, 200))
        // Near the end it grows only towards the start, never past the limit.
        assertEquals(152..200, touchTargetSpan(180, 200, 48, 0, 200))
        // A limit smaller than the target keeps the target within it.
        assertEquals(0..40, touchTargetSpan(10, 30, 48, 0, 40))
    }
}
