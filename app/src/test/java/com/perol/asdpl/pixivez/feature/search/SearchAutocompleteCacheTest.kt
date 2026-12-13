package com.perol.asdpl.pixivez.feature.search

import com.perol.asdpl.pixivez.data.model.Tag
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class SearchAutocompleteCacheTest {
    @Test
    fun cacheNormalizesCaseAndWhitespace() {
        var now = 1_000L
        val cache = AutocompleteCache(maxEntries = 4, ttlMillis = 60_000L, clock = { now })
        val tags = listOf(Tag("original", "原创"))

        cache.put("  Original ", tags)

        assertEquals(tags, cache.get("original"))
        assertEquals(tags, cache.get("ORIGINAL"))
        assertNull(cache.get("other"))
    }

    @Test
    fun cacheEvictsLeastRecentlyUsedEntry() {
        var now = 1_000L
        val cache = AutocompleteCache(maxEntries = 2, ttlMillis = 60_000L, clock = { now })
        val first = listOf(Tag("miku", null))
        val second = listOf(Tag("rin", null))
        val third = listOf(Tag("luka", null))

        cache.put("miku", first)
        cache.put("rin", second)
        assertEquals(first, cache.get("miku"))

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

    @Test
    fun switchingWordClearsStaleSuggestionsAndErrorStateWhileKeepingValidCache() =
        runTest {
            val catTags = listOf(Tag("cat", "猫"))
            val dogTags = listOf(Tag("dog", "犬"))
            var fetches = 0
            val controller =
                AutocompleteController(
                    scope = this,
                    fetch = { word ->
                        fetches++
                        when (word) {
                            "cat" -> catTags
                            "dog" -> dogTags
                            "bad" -> throw IOException("network error")
                            else -> emptyList()
                        }
                    },
                    debounceMs = 100L,
                )

            controller.submit("cat")
            advanceUntilIdle()
            assertEquals(catTags, controller.suggestions.value?.getOrNull())
            assertEquals(1, fetches)

            // Switching from "cat" to uncached "dog" must immediately clear stale "cat" suggestions.
            controller.submit("dog")
            assertNull(controller.suggestions.value)
            advanceUntilIdle()
            assertEquals(dogTags, controller.suggestions.value?.getOrNull())
            assertEquals(2, fetches)

            // Error state is also cleared immediately when switching to another uncached word.
            controller.submit("bad")
            advanceUntilIdle()
            assertTrue(controller.suggestions.value?.isFailure == true)
            controller.submit("bird")
            assertNull(controller.suggestions.value)

            // Returning to cached "cat" resolves immediately without another network call.
            controller.submit("cat")
            assertEquals(catTags, controller.suggestions.value?.getOrNull())
            assertEquals(3, fetches)
        }

    @Test
    fun lateResponseFromPreviousWordDoesNotOverwriteNewerQuery() =
        runTest {
            val catDeferred = CompletableDeferred<List<Tag>>()
            val dogTags = listOf(Tag("dog", "犬"))
            val controller =
                AutocompleteController(
                    scope = this,
                    fetch = { word ->
                        if (word == "cat") catDeferred.await() else dogTags
                    },
                    debounceMs = 50L,
                )

            controller.submit("cat")
            advanceTimeBy(60L)
            controller.submit("dog")
            advanceUntilIdle()
            assertEquals(dogTags, controller.suggestions.value?.getOrNull())

            // Even if the earlier "cat" response completes later, it must not overwrite "dog".
            catDeferred.complete(listOf(Tag("cat", "猫")))
            advanceUntilIdle()
            assertEquals(dogTags, controller.suggestions.value?.getOrNull())
        }
}
