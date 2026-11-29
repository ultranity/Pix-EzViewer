package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardPosition
import org.junit.Assert.assertEquals
import org.junit.Test

class CardPositionSliderTest {
    private val slider = CardPositionSlider(length = 180, overlay = 36)

    @Test
    fun valuesUseStoredPositionPercentIncludingBothOverflowEnds() {
        assertEquals(-12.5f, slider.minimum, 0.0001f)
        assertEquals(112.5f, slider.maximum, 0.0001f)
        val clamped = CardPosition(-1f, 2f).clampToImage(180, 180, 36, 36)
        assertEquals(clamped.x, slider.toPosition(slider.minimum), 0.0001f)
        assertEquals(clamped.y, slider.toPosition(slider.maximum), 0.0001f)
        for (position in listOf(-0.12f, 0f, 0.5f, 0.73f, 1f, 1.12f)) {
            assertEquals(position, slider.toPosition(slider.toPercent(position)), 0.0001f)
        }
    }

    @Test
    fun sliderSnapsNearThreeAnchorsAndKeepsOtherPercentValues() {
        assertEquals(0f, slider.snap(-2.4f), 0f)
        assertEquals(0.5f, slider.snap(51.9f), 0f)
        assertEquals(1f, slider.snap(102.4f), 0f)
        assertEquals(0.53f, slider.snap(52.6f), 0f)
        assertEquals(-0.125f, slider.snap(slider.minimum), 0f)
        assertEquals(-0.125f, slider.snap(-100f), 0f)
        assertEquals(1.125f, slider.snap(120f), 0f)
    }

    @Test
    fun buttonsMoveOnePercentWithoutSnappingAndStopAtOverflowLimits() {
        assertEquals(0.51f, slider.step(0.5f, 1), 0.0001f)
        assertEquals(0.156f, slider.step(0.166f, -1), 0.0001f)
        assertEquals(-0.125f, slider.step(-0.12f, -1), 0.0001f)
        assertEquals(1.125f, slider.step(1.12f, 1), 0.0001f)
    }
}
