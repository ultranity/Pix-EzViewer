package com.perol.asdpl.pixivez.feature.illust

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailFirstScreenTest {
    @Test
    fun mockupArtworkShapesRespectStatusBarInset() {
        val cases =
            listOf(
                ArtworkCase("16:9", 1600, 900, singlePage = true),
                ArtworkCase("1:1", 1000, 1000, singlePage = true),
                ArtworkCase("3:4", 1200, 1600, singlePage = true),
                ArtworkCase("9:16", 900, 1600, singlePage = true),
                ArtworkCase("1:3", 1000, 3000, singlePage = true),
                ArtworkCase("multi-page 3:4", 1200, 1600, singlePage = false),
            )

        for (artwork in cases) {
            for ((statusBarTop, expected) in expectedByStatusBar(artwork)) {
                assertEquals(
                    artwork.name + ", artwork top " + statusBarTop,
                    expected,
                    detailFirstScreen(
                        windowHeight = WINDOW_HEIGHT,
                        artworkWidth = ARTWORK_WIDTH,
                        artworkTop = statusBarTop,
                        minimumPeek = MINIMUM_PEEK,
                        imageWidth = artwork.width,
                        imageHeight = artwork.height,
                        singlePage = artwork.singlePage,
                    ),
                )
            }
        }
    }

    @Test
    fun peekIsCappedAndModestTallArtworkFitsAvailableHeight() {
        assertEquals(
            DetailFirstScreen(ARTWORK_WIDTH, 208, 494, 43, imageFirst = false),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 1600, 900, singlePage = true),
        )
        assertEquals(
            DetailFirstScreen(ARTWORK_WIDTH, 493, 295, 0, imageFirst = false),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 1200, 1600, singlePage = true),
        )
        assertEquals(
            DetailFirstScreen(362, 644, MINIMUM_PEEK, 0, imageFirst = false),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 900, 1600, singlePage = true),
        )
        assertEquals(
            DetailFirstScreen(ARTWORK_WIDTH, 1110, MINIMUM_PEEK, 0, imageFirst = true),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 1000, 3000, singlePage = true),
        )
    }

    @Test
    fun longAndMultiPageArtworkKeepTheSheetToItsHeader() {
        // Just past the scale-to-height limit (644 * 1.35 = 869.4) the image stays full width and scrolls.
        assertEquals(
            DetailFirstScreen(ARTWORK_WIDTH, 870, MINIMUM_PEEK, 0, imageFirst = true),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 370, 870, singlePage = true),
        )
        // Several pages never take the smart peek, even when the first page alone would fit.
        assertEquals(
            DetailFirstScreen(ARTWORK_WIDTH, 208, MINIMUM_PEEK, 0, imageFirst = true),
            detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, 36, MINIMUM_PEEK, 1600, 900, singlePage = false),
        )
    }

    private fun expectedByStatusBar(artwork: ArtworkCase): List<Pair<Int, DetailFirstScreen>> =
        when (artwork.name) {
            "16:9" ->
                listOf(
                    36 to DetailFirstScreen(ARTWORK_WIDTH, 208, 494, 43, imageFirst = false),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 208, 494, 61, imageFirst = false),
                )
            "1:1" ->
                listOf(
                    36 to DetailFirstScreen(ARTWORK_WIDTH, 370, 418, 0, imageFirst = false),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 370, 454, 0, imageFirst = false),
                )
            "3:4" ->
                listOf(
                    36 to DetailFirstScreen(ARTWORK_WIDTH, 493, 295, 0, imageFirst = false),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 493, 331, 0, imageFirst = false),
                )
            "multi-page 3:4" ->
                listOf(
                    36 to DetailFirstScreen(ARTWORK_WIDTH, 493, MINIMUM_PEEK, 0, imageFirst = true),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 493, MINIMUM_PEEK, 0, imageFirst = true),
                )
            "9:16" ->
                listOf(
                    36 to DetailFirstScreen(362, 644, MINIMUM_PEEK, 0, imageFirst = false),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 658, 166, 0, imageFirst = false),
                )
            "1:3" ->
                listOf(
                    36 to DetailFirstScreen(ARTWORK_WIDTH, 1110, MINIMUM_PEEK, 0, imageFirst = true),
                    0 to DetailFirstScreen(ARTWORK_WIDTH, 1110, MINIMUM_PEEK, 0, imageFirst = true),
                )
            else -> error("Unexpected artwork case " + artwork.name)
        }

    private data class ArtworkCase(
        val name: String,
        val width: Int,
        val height: Int,
        val singlePage: Boolean,
    )

    private companion object {
        const val WINDOW_HEIGHT = 824
        const val ARTWORK_WIDTH = 370
        const val MINIMUM_PEEK = 144
    }
}
