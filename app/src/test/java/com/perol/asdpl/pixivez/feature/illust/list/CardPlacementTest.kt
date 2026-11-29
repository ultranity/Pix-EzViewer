package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardCorner
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CardPlacementTest {
    @Test
    fun defaultLeavesTopEndFreeForThePageBadge() {
        val placement = CardStyle().resolvePlacement(150)
        assertEquals(32, placement.avatarSize)
        assertEquals(40, placement.statusSize)
        assertEquals(CARD_INSET, placement.statusInset)
        assertEquals(CardCorner.TOP_END, placement.countCorner)
        assertEquals(CARD_INSET, placement.countInset)
    }

    @Test
    fun matchingCornersFitBothControlsWithinANarrowColumn() {
        val style =
            CardStyle(
                avatarCorner = CardCorner.TOP_END,
                bookmarkCorner = CardCorner.TOP_END,
                avatarSize = CardSize.LARGE,
                bookmarkSize = CardSize.LARGE,
            )
        val width = 54
        val placement = style.resolvePlacement(width)

        assertEquals(placement.avatarSize + 2 * CARD_INSET, placement.statusInset)
        assertTrue(placement.statusInset + placement.statusSize + CARD_INSET <= width)
        assertEquals(CardCorner.TOP_START, placement.countCorner)
    }

    @Test
    fun bothTopCornersOccupiedMovesPageBadgeBelowTheSmallerControl() {
        val placement = CardStyle(bookmarkCorner = CardCorner.TOP_END).resolvePlacement(150)
        assertEquals(CardCorner.TOP_START, placement.countCorner)
        assertEquals(placement.avatarSize + 2 * CARD_INSET, placement.countInset)
    }

    @Test
    fun hiddenBookmarkUsesASmallIndicatorAndHiddenAvatarDoesNotOccupyACorner() {
        val style =
            CardStyle(
                avatarVisible = false,
                bookmarkVisible = false,
                bookmarkSize = CardSize.LARGE,
            )
        val placement = style.resolvePlacement(150)

        assertEquals(0, placement.avatarSize)
        assertEquals(20, placement.statusSize)
        assertEquals(CARD_INSET, placement.statusInset)
    }
}
