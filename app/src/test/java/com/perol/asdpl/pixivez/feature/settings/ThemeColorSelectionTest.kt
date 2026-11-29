package com.perol.asdpl.pixivez.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeColorSelectionTest {
    @Test
    fun preservesSavedPresetIndices() {
        assertEquals(1, ThemeColorSelection.presetIndex("1", 31))
        assertEquals(30, ThemeColorSelection.presetIndex("30", 31))
    }

    @Test
    fun customAndMalformedSelectionsUseTheCustomSlot() {
        assertEquals(0, ThemeColorSelection.presetIndex("#FF4081", 31))
        assertEquals(0, ThemeColorSelection.presetIndex("invalid", 31))
    }

    @Test
    fun outOfRangePresetIndicesUseTheNearestPreset() {
        assertEquals(0, ThemeColorSelection.presetIndex("-3", 31))
        assertEquals(30, ThemeColorSelection.presetIndex("900", 31))
    }
}
