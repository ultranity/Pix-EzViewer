package com.perol.asdpl.pixivez.data

import com.google.android.material.color.MaterialColors
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkColorsTest {
    @Test
    fun themeChoiceUsesThemeColor() {
        assertEquals(0xFF123456.toInt(), WorkColorChoice.resolve(WorkColorChoice.THEME, 0xFF123456.toInt(), 0xFF000000.toInt()))
    }

    @Test
    fun curatedChoiceIsHarmonizedWithPrimaryColor() {
        val base = 0xFFD32F2F.toInt()
        val primary = 0xFF0000FF.toInt()

        assertEquals(
            MaterialColors.harmonize(base, primary),
            WorkColorChoice.resolve(WorkColorChoice.RED, 0xFF000000.toInt(), primary),
        )
    }

    @Test
    fun unknownChoiceUsesThemeColor() {
        assertEquals(0xFF123456.toInt(), WorkColorChoice.resolve("old-value", 0xFF123456.toInt(), 0xFF000000.toInt()))
    }
}
