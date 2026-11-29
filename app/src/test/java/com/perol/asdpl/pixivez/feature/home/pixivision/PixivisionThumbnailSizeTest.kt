package com.perol.asdpl.pixivez.feature.home.pixivision

import org.junit.Assert.assertEquals
import org.junit.Test

class PixivisionThumbnailSizeTest {
    @Test
    fun requestIsOneColumnOfTheWindowAtSixteenByNine() {
        assertEquals(540 to 303, pixivisionThumbnailSize(windowWidth = 1080, columns = 2))
        assertEquals(600 to 337, pixivisionThumbnailSize(windowWidth = 2400, columns = 4))
    }

    @Test
    fun zeroColumnsCountAsOne() {
        assertEquals(1080 to 607, pixivisionThumbnailSize(windowWidth = 1080, columns = 0))
    }
}
