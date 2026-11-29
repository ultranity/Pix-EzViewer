package com.perol.asdpl.pixivez.feature.search.image

import com.perol.asdpl.pixivez.app.PixivTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ImageSearchModelsTest {
    @Test
    fun pixivResultsUseExistingLinkParser() {
        assertEquals(PixivTarget.Work(123), ImageSearchItem("https://www.pixiv.net/en/artworks/123").pixivTarget)
        assertEquals(
            PixivTarget.Work(456),
            ImageSearchItem("https://www.pixiv.net/member_illust.php?mode=medium&illust_id=456").pixivTarget,
        )
        assertEquals(PixivTarget.Artist(789), ImageSearchItem("https://www.pixiv.net/users/789").pixivTarget)
        assertNull(ImageSearchItem("https://pixiv.net.example.com/artworks/123").pixivTarget)
        assertNull(ImageSearchItem("https://www.pixiv.net/artworks/0").pixivTarget)
    }

    @Test
    fun foldingUsesEachEnginesThresholdAndKeepsUnscoredMatchesVisible() {
        val high = ImageSearchItem("https://example.org/high", similarity = 80.0)
        val unscored = ImageSearchItem("https://example.org/unscored")
        val low = ImageSearchItem("https://example.org/low", similarity = 79.9)
        val result = EngineResult(listOf(high, unscored, low))

        assertEquals(listOf(high, unscored) to listOf(low), result.splitBySimilarity(ImageSearchEngineId.IQDB))
        assertEquals(listOf(unscored) to listOf(high, low), result.splitBySimilarity(ImageSearchEngineId.TRACE_MOE))
        assertEquals(result.items to emptyList<ImageSearchItem>(), result.splitBySimilarity(ImageSearchEngineId.ASCII_2D))
    }

    @Test
    fun untrustedResultsOnlyOpenWebUrlsAndInvalidScoresAreUnscored() {
        val payload =
            EngineResult(
                listOf(
                    ImageSearchItem("javascript:alert(1)"),
                    ImageSearchItem("https://user:password@example.org/secret"),
                    ImageSearchItem("https://example.org/art", "file:///sdcard/example.jpg", Double.NaN),
                ),
                "file:///sdcard/result.html",
            )

        assertEquals(EngineResult(listOf(ImageSearchItem("https://example.org/art"))), payload.validateUrls())
    }

    @Test
    fun settingsDefaultToAllSupportedEnginesAndRespectAnExplicitEmptySelection() {
        val engines = ImageSearchEngineId.entries.toSet()
        assertEquals(engines, enabledImageSearchEngines(emptySet()))
        assertEquals(engines - ImageSearchEngineId.IQDB, enabledImageSearchEngines(setOf("IQDB", "unknown")))
        assertEquals(emptySet<ImageSearchEngineId>(), enabledImageSearchEngines(engines.mapTo(mutableSetOf()) { it.name }))
    }
}
