package com.perol.asdpl.pixivez.ui.common.paging

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PagerSessionRegistryTest {
    @Test
    fun continuationsAreIsolatedByListAndDisappearWhenTheListCloses() =
        runTest {
            val first = "first-list"
            val second = "second-list"
            PagerSessionRegistry.register(first) { known -> intArrayOf(1, 2).filterNot(known::contains).toIntArray() }
            PagerSessionRegistry.register(second) { intArrayOf(3) }
            try {
                val firstLoad = requireNotNull(PagerSessionRegistry.loadMore(first))
                assertArrayEquals(intArrayOf(2), firstLoad(setOf(1)))
                assertArrayEquals(intArrayOf(3), requireNotNull(PagerSessionRegistry.loadMore(second))(setOf(1)))

                PagerSessionRegistry.unregister(first)
                assertNull(PagerSessionRegistry.loadMore(first))
                assertArrayEquals(intArrayOf(3), requireNotNull(PagerSessionRegistry.loadMore(second))(setOf(1, 2)))
            } finally {
                PagerSessionRegistry.unregister(first)
                PagerSessionRegistry.unregister(second)
            }
        }
}
