package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardPlacementTest {
    @Test
    fun keepsWholeOverlayInsideWideAndTallImages() {
        val topEnd = CardPosition(1.1f, -0.5f)
        assertEquals(CardPosition(0.9f, 0.2f), topEnd.clampCenter(200, 100, 40))
        assertEquals(CardPosition(0.8f, 0.1f), topEnd.clampCenter(100, 200, 40))
        assertEquals(CardPosition(0.5f, 0.5f), topEnd.clampCenter(40, 40, 40))
    }

    @Test
    fun placesTheSameFractionOnDifferentCardSizes() {
        val position = CardPosition(0.25f, 0.75f)
        assertEquals(CardRect(40, 65, 20, 20), position.overlayRect(200, 100, 20))
        assertEquals(CardRect(15, 140, 20, 20), position.overlayRect(100, 200, 20))
    }

    @Test
    fun snapsToTheNineAnchorsUsingPixelDistance() {
        for (x in listOf(0f, 0.5f, 1f)) {
            for (y in listOf(0f, 0.5f, 1f)) {
                val anchor = CardPosition(x, y)
                val target = anchor.clampCenter(200, 100, 40)
                val nearby = CardPosition(target.x + 0.02f, target.y + 0.02f)
                assertEquals(CardSnap(target, anchor), nearby.snapCenter(200, 100, 40, threshold = 6))
            }
        }
        val free = CardPosition(0.55f, 0.5f)
        assertEquals(CardSnap(free, null), free.snapCenter(200, 100, 40, threshold = 6))
        val diagonallyOutside = CardPosition(0.525f, 0.55f)
        assertNull(diagonallyOutside.snapCenter(200, 100, 40, threshold = 6).anchor)
    }

    @Test
    fun badgeStaysAtTopEndOrMovesToClosestFreeSpace() {
        val badge = CardRect(76, 4, 20, 16)
        val left = CardRect(0, 0, 32, 32)
        val right = CardRect(60, 0, 40, 40)
        assertEquals(badge, badge.avoidOverlays(100, 100, 4, left, null))
        assertEquals(CardRect(36, 4, 20, 16), badge.avoidOverlays(100, 100, 4, left, right))
        assertEquals(CardRect(76, 44, 20, 16), badge.avoidOverlays(100, 100, 4, CardRect(20, 0, 40, 40), right))
    }
}
