package com.perol.asdpl.pixivez.base

import com.perol.asdpl.pixivez.base.UtilFunc.mapSetBits
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.BitSet

class BitSetTest {
    @Test(timeout = 1000)
    fun emptySetAndEmptyRange() {
        assertEquals(emptyList<Int>(), BitSet().mapSetBits(10) { it })
        assertEquals(emptyList<Int>(), BitSet().apply { set(0) }.mapSetBits(0) { it })
    }

    @Test(timeout = 1000)
    fun mapsFirstLastAndConsecutiveBitsInOrder() {
        val bits = BitSet().apply {
            set(0)
            set(3, 6)
            set(69)
            set(70)
            set(128)
        }

        assertEquals(listOf(0, 3, 4, 5, 69), bits.mapSetBits(70) { it })
        assertEquals(listOf("item 0"), bits.mapSetBits(1) { "item $it" })
    }
}
