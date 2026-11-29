package com.perol.asdpl.pixivez.feature.illust.list

import org.junit.Assert.assertEquals
import org.junit.Test

class CardCornerSizeTest {
    @Test
    fun sliderInterpolatesBetweenThemeCornerAndHalfTheShortEdge() {
        assertEquals(4f, CardCornerSize(4f, 0f).pixels(40f), 0f)
        assertEquals(12f, CardCornerSize(4f, 0.5f).pixels(40f), 0f)
        assertEquals(20f, CardCornerSize(4f, 1f).pixels(40f), 0f)
        assertEquals(3f, CardCornerSize(4f, 0.5f).pixels(6f), 0f)
    }
}
