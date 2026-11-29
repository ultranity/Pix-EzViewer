package com.perol.asdpl.pixivez.core

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkSelectionTest {
    @Test
    fun bulkActionsOnlyAffectVisibleIdsAndIgnoreOrder() {
        val filtered = setOf(3L, 2L)
        val selected = setOf(1L, 3L)

        assertEquals(setOf(1L, 2L, 3L), selected.changeSelection(filtered, SelectionChange.Select))
        assertEquals(setOf(1L, 2L), selected.changeSelection(filtered, SelectionChange.Invert))
        assertEquals(setOf(1L), selected.changeSelection(filtered, SelectionChange.Cancel))
    }

    @Test
    fun togglingARowChangesItsIdOnly() {
        assertEquals(setOf(9L, 2L), setOf(9L).withSelection(2L, true))
        assertEquals(setOf(9L), setOf(9L, 2L).withSelection(2L, false))
    }
}
