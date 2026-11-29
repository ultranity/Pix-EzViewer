package com.perol.asdpl.pixivez.feature.illust

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PicturePagerIdsTest {
    @Test
    fun appendNewIdsKeepsExistingOrderAndAddsEachNewIdOnce() {
        assertArrayEquals(
            intArrayOf(12, 13, 14, 15),
            appendNewIds(intArrayOf(12, 13), intArrayOf(13, 14, 14, 15)),
        )
    }

    @Test
    fun appendNewIdsReturnsOriginalSequenceWhenThereAreNoNewIds() {
        assertArrayEquals(
            intArrayOf(12, 13),
            appendNewIds(intArrayOf(12, 13), intArrayOf(12, 13)),
        )
    }
}
