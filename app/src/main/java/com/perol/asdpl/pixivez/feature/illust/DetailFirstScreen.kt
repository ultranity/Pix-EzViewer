package com.perol.asdpl.pixivez.feature.illust

import kotlin.math.roundToInt

internal data class DetailFirstScreen(
    val imageWidth: Int,
    val imageHeight: Int,
    val peek: Int,
    val verticalOffset: Int,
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
    val availableHeight = windowHeight - artworkTop - minimumPeek
    val scaleToHeight =
        singlePage &&
            widthFitHeight > availableHeight &&
            widthFitHeight <= availableHeight * 1.35f

    if (scaleToHeight) {
        val fittedHeight = availableHeight
        val fittedWidth = artworkWidth * fittedHeight / widthFitHeight
        return DetailFirstScreen(
            imageWidth = fittedWidth.roundToInt().coerceAtLeast(1),
            imageHeight = fittedHeight,
            peek = minimumPeek,
            verticalOffset = 0,
        )
    }

    val fittedHeight = widthFitHeight.roundToInt().coerceAtLeast(1)
    val bottomSpace = windowHeight - artworkTop - fittedHeight
    val peek = bottomSpace.coerceIn(minimumPeek, (windowHeight * 0.6f).roundToInt().coerceAtLeast(minimumPeek))
    return DetailFirstScreen(
        imageWidth = artworkWidth,
        imageHeight = fittedHeight,
        peek = peek,
        verticalOffset = ((bottomSpace - peek) / 2).coerceAtLeast(0),
    )
}
