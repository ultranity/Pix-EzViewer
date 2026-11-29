package com.perol.asdpl.pixivez.feature.home

import com.perol.asdpl.pixivez.R
import org.junit.Assert.assertEquals
import org.junit.Test

class MainDestinationTest {
    @Test
    fun menuItemsMatchTheTwoPagers() {
        val menuIds = listOf(R.id.nav_main, R.id.nav_trend, R.id.nav_follow)
        assertEquals(menuIds, MainDestination.entries.map { it.menuId })
        menuIds.forEachIndexed { page, menuId ->
            assertEquals(page, MainDestination.fromMenuItem(menuId).ordinal)
        }
    }
}
