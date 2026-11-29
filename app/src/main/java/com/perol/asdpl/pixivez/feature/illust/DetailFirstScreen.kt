package com.perol.asdpl.pixivez.feature.illust

import kotlin.math.roundToInt

/**
 * First-screen geometry of the detail page. [imageFirst] marks artwork that does not fit above the collapsed sheet
 * (several pages, or a single image too tall to scale down): the sheet then keeps to its header until the user asks
 * for it or reaches the end of the artwork.
 */
internal data class DetailFirstScreen(
    val imageWidth: Int,
    val imageHeight: Int,
    val peek: Int,
    val verticalOffset: Int,
    val imageFirst: Boolean,
)

internal fun detailFirstScreen(
    windowHeight: Int,
    artworkWidth: Int,
    artworkTop: Int,
    minimumPeek: Int,
    imageWidth: Int,
    imageHeight: Int,
    singlePage: Boolean,
): DetailFirstScreen {
    val widthFitHeight = artworkWidth.toFloat() * imageHeight / imageWidth
    val fittedHeight = widthFitHeight.roundToInt().coerceAtLeast(1)
    val availableHeight = windowHeight - artworkTop - minimumPeek
    if (!singlePage || widthFitHeight > availableHeight * 1.35f) {
        return DetailFirstScreen(artworkWidth, fittedHeight, minimumPeek, verticalOffset = 0, imageFirst = true)
    }

    if (widthFitHeight > availableHeight) {
        val fittedWidth = artworkWidth * availableHeight / widthFitHeight
        return DetailFirstScreen(
            imageWidth = fittedWidth.roundToInt().coerceAtLeast(1),
            imageHeight = availableHeight,
            peek = minimumPeek,
            verticalOffset = 0,
            imageFirst = false,
        )
    }

    val bottomSpace = windowHeight - artworkTop - fittedHeight
    val peek = bottomSpace.coerceIn(minimumPeek, (windowHeight * 0.6f).roundToInt().coerceAtLeast(minimumPeek))
    return DetailFirstScreen(
        imageWidth = artworkWidth,
        imageHeight = fittedHeight,
        peek = peek,
        verticalOffset = ((bottomSpace - peek) / 2).coerceAtLeast(0),
        imageFirst = false,
    )
}
