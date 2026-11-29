package com.perol.asdpl.pixivez.ui.common.view

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class PixelationTransformationTest {
    @Test
    fun samplesFourPixelBlocksAndCoversPartialEdges() {
        val width = 6
        val height = 5
        val pixels =
            IntArray(width * height) { index ->
                ((index % width) * 10 shl 16) or ((index / width) * 20 shl 8) or 7
            }
        val expected =
            IntArray(pixels.size) { index ->
                val red = if (index % width < 4) 0 else 35
                val green = if (index / width < 4) 0 else 70
                0xff000000.toInt() or (red shl 16) or (green shl 8) or 7
            }
        assertArrayEquals(expected, pixelate(pixels, width, height))
    }
}
