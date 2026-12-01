package com.perol.asdpl.pixivez.ui.common.view

import org.junit.Assert.assertEquals
import org.junit.Test

class ColumnItemWidthTest {
    @Test
    fun itemFillsOneColumnMinusItsMargins() {
        // A 1080 px list in two columns with the work card gutters (4 dp + 2 dp at 3x density).
        assertEquals(522, columnItemWidth(space = 1080, columns = 2, margins = 18))
    }

    @Test
    fun widthNeverTurnsIntoALayoutParamsConstant() {
        // -1 and -2 mean MATCH_PARENT and WRAP_CONTENT; an unmeasured list must not produce them.
        assertEquals(0, columnItemWidth(space = 0, columns = 2, margins = 18))
        assertEquals(0, columnItemWidth(space = 10, columns = 2, margins = 18))
    }

    @Test
    fun zeroColumnsCountAsOne() {
        assertEquals(1062, columnItemWidth(space = 1080, columns = 0, margins = 18))
    }

    @Test
    fun loneItemIsCentered() {
        // One 540 px column card in a 1080 px list leaves 270 px on each side.
        assertEquals(270, centeredItemStart(space = 1080, itemWidth = 540))
        assertEquals(0, centeredItemStart(space = 1080, itemWidth = 1080))
        assertEquals(0, centeredItemStart(space = 0, itemWidth = 540))
    }
}
