package com.perol.asdpl.pixivez.feature.home.trend

import org.junit.Assert.assertEquals
import org.junit.Test

class RankingTagOrderTest {
    @Test
    fun movesTagDownAndBackWithoutChangingItsSelectionOrIndex() {
        val tags =
            listOf(
                RankingTag("Daily", 0, true),
                RankingTag("Weekly", 1, false),
                RankingTag("Monthly", 2, true),
            )

        val moved = tags.moveTag(1, 2)

        assertEquals(listOf(0, 2, 1), moved.map { it.index })
        assertEquals(listOf(true, true, false), moved.map { it.isSelected })
        assertEquals(listOf(0, 1, 2), tags.map { it.index })
        assertEquals(tags, moved.moveTag(2, 1))
    }
}
