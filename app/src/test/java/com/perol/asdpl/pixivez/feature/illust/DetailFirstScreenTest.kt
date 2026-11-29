package com.perol.asdpl.pixivez.feature.illust

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailFirstScreenTest {
    @Test
    fun mockupArtworkShapesRespectStatusBarInset() {
        val cases =
            listOf(
                ArtworkCase("16:9", 1600, 900),
                ArtworkCase("1:1", 1000, 1000),
                ArtworkCase("3:4", 1200, 1600),
                ArtworkCase("9:16", 900, 1600),
                ArtworkCase("1:3", 1000, 3000),
                ArtworkCase("multi-page 3:4", 1200, 1600, List(23) { 493 }),
            )

        for (artwork in cases) {
            for ((statusBarTop, expected) in expectedByStatusBar(artwork)) {
                assertEquals(
                    artwork.name + ", artwork top " + statusBarTop,
                    expected,
                    screen(statusBarTop, artwork.width, artwork.height, artwork.otherPages),
                )
            }
        }
    }

    @Test
    fun peekIsCappedAndModestTallArtworkFitsAvailableHeight() {
        assertEquals(fits(ARTWORK_WIDTH, 208, 494, 43), screen(36, 1600, 900))
        assertEquals(fits(ARTWORK_WIDTH, 493, 295, 0), screen(36, 1200, 1600))
        assertEquals(fits(362, 644, MINIMUM_PEEK, 0), screen(36, 900, 1600))
        assertEquals(imageFirst(1110, LONG_END_PEEK), screen(36, 1000, 3000))
    }

    @Test
    fun longSingleImagesAreImageFirst() {
        // Just past the scale-to-height limit (644 * 1.35 = 869.4) the image stays full width and scrolls.
        assertEquals(imageFirst(870, LONG_END_PEEK), screen(36, 370, 870))
    }

    @Test
    fun pagesThatFitTogetherShowTheSheetLikeASingleFittingImage() {
        // Two 16:9 pages: 416 of the 644 available. The sheet takes the space below them.
        assertEquals(fits(ARTWORK_WIDTH, 208, 372, 0), screen(36, 1600, 900, listOf(208)))
        // Exactly filling the available height still fits.
        assertEquals(fits(ARTWORK_WIDTH, 322, MINIMUM_PEEK, 0), screen(36, 370, 322, listOf(322)))
    }

    @Test
    fun pagesThatOverflowAreImageFirstAndOpenBelowTheLastPicture() {
        // Three 3:4 pages; the sheet opens to the 295 left below the last one.
        assertEquals(imageFirst(493, 295), screen(36, 1200, 1600, listOf(493, 493)))
        // Overflow is strict for several pages: no scale-to-height tolerance.
        assertEquals(imageFirst(322, 465), screen(36, 370, 322, listOf(323)))
        // A tall last page leaves no room, so the sheet opens to 40% below its bottom edge.
        assertEquals(imageFirst(208, LONG_END_PEEK), screen(36, 1600, 900, listOf(208, 700)))
    }

    @Test
    fun pagesOfUnknownHeightKeepTheArtworkImageFirst() {
        // The last page is assumed to be shaped like the first until it is measured.
        assertEquals(imageFirst(208, 494), screen(36, 1600, 900, listOf(null)))
        // Known pages that already overflow decide it without the rest.
        assertEquals(imageFirst(493, 295), screen(36, 1200, 1600, listOf(493, null)))
    }

    private fun screen(
        artworkTop: Int,
        width: Int,
        height: Int,
        otherPages: List<Int?> = emptyList(),
    ) = detailFirstScreen(WINDOW_HEIGHT, ARTWORK_WIDTH, artworkTop, MINIMUM_PEEK, MINIMUM_BODY, width, height, otherPages)

    private fun fits(
        width: Int,
        height: Int,
        peek: Int,
        offset: Int,
    ) = DetailFirstScreen(width, height, peek, offset, imageFirst = false, endPeek = peek)

    private fun imageFirst(
        height: Int,
        endPeek: Int,
    ) = DetailFirstScreen(ARTWORK_WIDTH, height, MINIMUM_PEEK, 0, imageFirst = true, endPeek = endPeek)

    private fun expectedByStatusBar(artwork: ArtworkCase): List<Pair<Int, DetailFirstScreen>> =
        when (artwork.name) {
            "16:9" -> listOf(36 to fits(ARTWORK_WIDTH, 208, 494, 43), 0 to fits(ARTWORK_WIDTH, 208, 494, 61))
            "1:1" -> listOf(36 to fits(ARTWORK_WIDTH, 370, 418, 0), 0 to fits(ARTWORK_WIDTH, 370, 454, 0))
            "3:4" -> listOf(36 to fits(ARTWORK_WIDTH, 493, 295, 0), 0 to fits(ARTWORK_WIDTH, 493, 331, 0))
            "multi-page 3:4" -> listOf(36 to imageFirst(493, 295), 0 to imageFirst(493, 331))
            "9:16" -> listOf(36 to fits(362, 644, MINIMUM_PEEK, 0), 0 to fits(ARTWORK_WIDTH, 658, 166, 0))
            "1:3" -> listOf(36 to imageFirst(1110, LONG_END_PEEK), 0 to imageFirst(1110, LONG_END_PEEK))
            else -> error("Unexpected artwork case " + artwork.name)
        }

    private data class ArtworkCase(
        val name: String,
        val width: Int,
        val height: Int,
        val otherPages: List<Int?> = emptyList(),
    )

    private companion object {
        const val WINDOW_HEIGHT = 824
        const val ARTWORK_WIDTH = 370
        const val MINIMUM_PEEK = 144
        const val MINIMUM_BODY = 48

        // 40% of the window when the last picture leaves no room below it.
        const val LONG_END_PEEK = 330
    }
}
