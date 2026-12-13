package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.data.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailTagGroupTest {
    @Test
    fun showsOnlyDistinctTranslationsAndKeepsTheCompleteNameInTheDialog() {
        for (translation in listOf(null, "", "  ", "海")) {
            val tag = Tag("海", translation)
            assertEquals("海", tag.vis())
            assertEquals("海", tag.vis("\n"))
        }
        val tag = Tag("星が見える丘", "能够看见星星的山丘")
        assertEquals("星が見える丘|能够看见星星的山丘", tag.vis())
        assertEquals("星が見える丘\n能够看见星星的山丘", tag.vis("\n"))
    }

    @Test
    fun keepsSourceOrderWhenItFitsAndCountsEveryGap() {
        val widths = listOf(40, 30, 20)
        assertEquals(listOf(0, 1, 2), packedTagOrder(widths, width = 100, spacing = 5))
        assertEquals(listOf(0, 2, 1), packedTagOrder(widths, width = 74, spacing = 5))
        assertEquals(listOf(0, 1, 2), packedTagOrder(widths, width = 75, spacing = 5))
    }

    @Test
    fun fillsGapsWithoutReversingEqualChipsOrChangingTheFirstTag() {
        val widths = listOf(60, 70, 36, 26, 26)
        assertEquals(listOf(0, 2, 1, 3, 4), packedTagOrder(widths, width = 100, spacing = 4))
        assertEquals(listOf(0, 1, 2, 3, 4), packedTagOrder(widths, width = 260, spacing = 4))
    }

    @Test
    fun pairsWideAndShortChipsWhenItSavesARow() {
        // In source order the two short tags leave each of the wider ones on its own row.
        assertEquals(listOf(0, 2, 1, 3), packedTagOrder(listOf(36, 36, 60, 60), width = 100, spacing = 4))
    }

    @Test
    fun handlesEmptyAndFullWidthTags() {
        assertEquals(emptyList<Int>(), packedTagOrder(emptyList(), width = 100, spacing = 4))
        assertEquals(listOf(0, 2, 1), packedTagOrder(listOf(32, 100, 40), width = 100, spacing = 4))
    }
}
