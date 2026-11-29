package com.perol.asdpl.pixivez.feature.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendingTagCacheTest {
    private val tags =
        listOf(
            TrendingTag(
                "tag",
                null,
                "https://i.pximg.net/a.jpg",
                com.perol.asdpl.pixivez.app.PixivTarget
                    .Work(1),
            ),
        )

    @Test
    fun reusesTagsWithinMaxAgePerMode() {
        TrendingTagCache.put(novel = false, tags = tags, now = 1_000)
        assertEquals(tags, TrendingTagCache.get(novel = false, now = 1_000 + 29 * 60 * 1000L))
        assertNull(TrendingTagCache.get(novel = true, now = 1_000))
        assertNull(TrendingTagCache.get(novel = false, now = 1_000 + 30 * 60 * 1000L))
    }
}
