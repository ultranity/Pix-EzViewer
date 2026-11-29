package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.CardCorner
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import kotlin.math.roundToInt

internal val CardCorner.isTop: Boolean
    get() = this == CardCorner.TOP_START || this == CardCorner.TOP_END

internal val CardCorner.isStart: Boolean
    get() = this == CardCorner.TOP_START || this == CardCorner.BOTTOM_START

internal data class CardPlacement(
    val avatarSize: Int,
    val statusSize: Int,
    val statusInset: Int,
    val countCorner: CardCorner,
    val countInset: Int,
    val imageMinHeight: Int,
)

internal fun CardStyle.resolvePlacement(widthDp: Int): CardPlacement {
    var avatar = if (avatarVisible) avatarSize.step(24) else 0
    var status = if (bookmarkVisible) bookmarkSize.step(32) else 20
    val available = (widthDp - 2 * CARD_INSET).coerceAtLeast(0)
    if (avatar > 0 && avatarCorner.isTop == bookmarkCorner.isTop) {
        val total = avatar + status
        if (total + CARD_INSET > available) {
            val space = (available - CARD_INSET).coerceAtLeast(0)
            avatar = (space * (avatar.toFloat() / total)).roundToInt()
            status = space - avatar
        }
    } else {
        avatar = avatar.coerceAtMost(available)
        status = status.coerceAtMost(available)
    }

    val sameCorner = avatar > 0 && avatarCorner == bookmarkCorner
    val topStart =
        maxOf(
            if (avatarCorner == CardCorner.TOP_START) avatar else 0,
            if (bookmarkCorner == CardCorner.TOP_START) status else 0,
        )
    val topEnd =
        maxOf(
            if (avatarCorner == CardCorner.TOP_END) avatar else 0,
            if (bookmarkCorner == CardCorner.TOP_END) status else 0,
        )
    val bottom = maxOf(if (avatarCorner.isTop) 0 else avatar, if (bookmarkCorner.isTop) 0 else status)
    val countCorner = if (topEnd > topStart) CardCorner.TOP_START else CardCorner.TOP_END
    val countSize = minOf(topStart, topEnd)
    return CardPlacement(
        avatarSize = avatar,
        statusSize = status,
        statusInset = if (sameCorner) avatar + 2 * CARD_INSET else CARD_INSET,
        countCorner = countCorner,
        countInset = if (countSize == 0) CARD_INSET else countSize + 2 * CARD_INSET,
        imageMinHeight = maxOf(topStart, topEnd) + bottom + 3 * CARD_INSET,
    )
}

internal const val CARD_INSET = 4

private fun CardSize.step(small: Int) = small + ordinal * 8
