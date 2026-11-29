package com.perol.asdpl.pixivez.feature.user

import org.junit.Assert.assertEquals
import org.junit.Test

class UserHeaderCollapseFractionTest {
    @Test
    fun expandedOffsetMapsToZero() {
        assertEquals(0f, userHeaderCollapseFraction(0, 200), 0f)
    }

    @Test
    fun partialOffsetMapsToFraction() {
        assertEquals(0.5f, userHeaderCollapseFraction(-100, 200), 0f)
    }

    @Test
    fun collapsedOffsetMapsToOne() {
        assertEquals(1f, userHeaderCollapseFraction(-200, 200), 0f)
    }

    @Test
    fun invalidRangeMapsToZero() {
        assertEquals(0f, userHeaderCollapseFraction(-100, 0), 0f)
        assertEquals(0f, userHeaderCollapseFraction(-100, -200), 0f)
    }

    @Test
    fun offsetIsClampedToRange() {
        assertEquals(1f, userHeaderCollapseFraction(-300, 200), 0f)
    }
}
