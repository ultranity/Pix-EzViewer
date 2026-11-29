package com.perol.asdpl.pixivez.feature.illust

import kotlin.math.roundToInt

/**
 * First-screen geometry of the detail page. [imageFirst] marks artwork whose pages do not all fit above the collapsed
 * sheet, or whose page heights are not all known yet: the sheet then keeps to its header until the user opens it or
 * reaches the end. [endPeek] is the sheet height when it opens there; the artwork's bottom padding matches it, so the
 * last picture's bottom edge rests above the open sheet.
 */
internal data class DetailFirstScreen(
    val imageWidth: Int,
    val imageHeight: Int,
    val peek: Int,
    val verticalOffset: Int,
    val imageFirst: Boolean,
    val endPeek: Int,
)

/**
 * @param otherPageHeights laid-out heights of the pages after the first, `null` while a page's height is unknown.
 * @param minimumBody the least body height that makes opening the sheet worthwhile.
 */
internal fun detailFirstScreen(
    windowHeight: Int,
    artworkWidth: Int,
    artworkTop: Int,
    minimumPeek: Int,
    minimumBody: Int,
    imageWidth: Int,
    imageHeight: Int,
    otherPageHeights: List<Int?>,
): DetailFirstScreen {
    val widthFitHeight = artworkWidth.toFloat() * imageHeight / imageWidth
    val fittedHeight = widthFitHeight.roundToInt().coerceAtLeast(1)
    val availableHeight = windowHeight - artworkTop - minimumPeek
    val maximumPeek = (windowHeight * 0.6f).roundToInt().coerceAtLeast(minimumPeek)
    val singlePage = otherPageHeights.isEmpty()

    if (singlePage && widthFitHeight > availableHeight && widthFitHeight <= availableHeight * 1.35f) {
        val fittedWidth = artworkWidth * availableHeight / widthFitHeight
        return DetailFirstScreen(
            imageWidth = fittedWidth.roundToInt().coerceAtLeast(1),
            imageHeight = availableHeight,
            peek = minimumPeek,
            verticalOffset = 0,
            imageFirst = false,
            endPeek = minimumPeek,
        )
    }

    val listHeight = fittedHeight + otherPageHeights.sumOf { it ?: 0 }
    if (listHeight > availableHeight || null in otherPageHeights) {
        // Until the last page is measured, assume it is shaped like the first.
        val spaceBelowLast = windowHeight - artworkTop - (otherPageHeights.lastOrNull() ?: fittedHeight)
        val endPeek =
            if (spaceBelowLast >= minimumPeek + minimumBody) {
                spaceBelowLast.coerceAtMost(maximumPeek)
            } else {
                // The last picture fills the screen anyway: show a useful part of the body below its bottom edge.
                (windowHeight * 0.4f).roundToInt().coerceIn(minimumPeek + minimumBody, maxOf(maximumPeek, minimumPeek + minimumBody))
            }
        return DetailFirstScreen(artworkWidth, fittedHeight, minimumPeek, verticalOffset = 0, imageFirst = true, endPeek = endPeek)
    }

    val bottomSpace = windowHeight - artworkTop - listHeight
    val peek = bottomSpace.coerceIn(minimumPeek, maximumPeek)
    return DetailFirstScreen(
        imageWidth = artworkWidth,
        imageHeight = fittedHeight,
        peek = peek,
        verticalOffset = ((bottomSpace - peek) / 2).coerceAtLeast(0),
        imageFirst = false,
        endPeek = peek,
    )
}
