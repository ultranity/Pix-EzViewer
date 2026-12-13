package com.perol.asdpl.pixivez.feature.search

import com.perol.asdpl.pixivez.data.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchAutocompleteCacheTest {
    @Test
    fun cacheNormalizesKeysAndEvictsEldestEntry() {
        var now = 1_000L
        val cache = AutocompleteCache(maxEntries = 2, ttlMillis = 10_000L, clock = { now })
        val first = listOf(Tag("miku", "初音未来"))
        val second = listOf(Tag("rin", "镜音铃"))
        val third = listOf(Tag("luka", "巡音流歌"))

        cache.put("  Miku ", first)
        assertEquals(first, cache.get("miku"))

        cache.put("rin", second)
        // Touch "miku" so "rin" becomes the least recently used entry.
        assertEquals(first, cache.get("MIKU"))

        cache.put("luka", third)
        assertEquals(first, cache.get("miku"))
        assertNull(cache.get("rin"))
        assertEquals(third, cache.get("luka"))
    }

    @Test
    fun cacheExpiresEntriesPastTtl() {
        var now = 5_000L
        val cache = AutocompleteCache(maxEntries = 4, ttlMillis = 1_000L, clock = { now })
        val tags = listOf(Tag("pixiv", null))

        cache.put("pixiv", tags)
        assertEquals(tags, cache.get("pixiv"))

        now += 1_000L
        assertNull(cache.get("pixiv"))
    }
}
