package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardPosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardPlacementTest {
    @Test
    fun zeroToOneKeepsTheOverlayInsideAndBeyondReachesHalfOutside() {
        assertEquals(CardRect(0, 0, 40, 40), CardPosition(0f, 0f).overlayRect(200, 100, 40))
        assertEquals(CardRect(160, 60, 40, 40), CardPosition(1f, 1f).overlayRect(200, 100, 40))
        val farOut = CardPosition(1.5f, -1f).clampToImage(200, 100, 40, 40)
        assertEquals(1.125f, farOut.x, 1e-4f)
        assertEquals(-1f / 3, farOut.y, 1e-4f)
        assertEquals(CardRect(180, -20, 40, 40), farOut.overlayRect(200, 100, 40))
    }

    @Test
    fun placesTheSameFractionOnDifferentCardSizes() {
        val position = CardPosition(0.25f, 0.75f)
        assertEquals(CardRect(45, 60, 20, 20), position.overlayRect(200, 100, 20))
        assertEquals(CardRect(20, 135, 20, 20), position.overlayRect(100, 200, 20))
    }

    @Test
    fun convertsPixelCentersBackToPositions() {
        assertEquals(CardPosition(0.5f, 0.5f), cardPositionOf(100f, 50f, 200, 100, 40, 40))
        assertEquals(CardPosition(0f, 1f), cardPositionOf(20f, 80f, 200, 100, 40, 40))
    }

    @Test
    fun snapsToTheNineAnchorsUsingPixelDistance() {
        for (x in listOf(0f, 0.5f, 1f)) {
            for (y in listOf(0f, 0.5f, 1f)) {
                val anchor = CardPosition(x, y)
                val inward = { v: Float -> if (v == 1f) -1f else 1f }
                val nearby = CardPosition(x + inward(x) * 2f / 160, y + inward(y) * 2f / 60)
                assertEquals(CardSnap(anchor, anchor), nearby.snapCenter(200, 100, 40, 40, threshold = 6))
            }
        }
        val free = CardPosition(0.55f, 0.5f)
        assertEquals(CardSnap(free, null), free.snapCenter(200, 100, 40, 40, threshold = 6))
        val diagonal = CardPosition(0.5f + 4f / 160, 0.5f + 5f / 60)
        assertNull(diagonal.snapCenter(200, 100, 40, 40, threshold = 6).anchor)
    }

    @Test
    fun positionsPastTheEdgeDoNotSnapBack() {
        val past = CardPosition(-0.01f, 0.5f)
        assertEquals(CardSnap(past, null), past.snapCenter(200, 100, 40, 40, threshold = 8))
    }

    @Test
    fun docksBothActionsAnywhereInsideTheVisibleTextBar() {
        val bar = CardRect(0, 100, 200, 40)
        val inside = cardPositionOf(100f, 120f, 200, 100, 40, 40)
        val outside = cardPositionOf(100f, 90f, 200, 100, 40, 40)

        for (dock in CardDock.entries) {
            val target = CardDockTarget(dock, bar)
            assertEquals(dock, inside.snapCenter(200, 100, 40, 40, threshold = 8, dockTarget = target).dock)
            assertNull(outside.snapCenter(200, 100, 40, 40, threshold = 8, dockTarget = target).dock)
        }
        assertNull(inside.snapCenter(200, 100, 40, 40, threshold = 8).dock)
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
