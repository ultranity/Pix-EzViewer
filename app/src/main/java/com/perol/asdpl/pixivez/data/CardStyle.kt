package com.perol.asdpl.pixivez.data

import kotlinx.serialization.Serializable

internal enum class CardCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END,
}

internal enum class CardSize {
    SMALL,
    MEDIUM,
    LARGE,
}

internal enum class CardDownloadStyle {
    RING,
    DONE_ONLY,
}

@Serializable
internal data class CardStyle(
    val avatarVisible: Boolean = true,
    val avatarCorner: CardCorner = CardCorner.TOP_START,
    val avatarSize: CardSize = CardSize.MEDIUM,
    val bookmarkVisible: Boolean = true,
    val bookmarkCorner: CardCorner = CardCorner.BOTTOM_END,
    val bookmarkSize: CardSize = CardSize.MEDIUM,
    val authorVisible: Boolean = false,
    val titleVisible: Boolean = false,
    val downloadStyle: CardDownloadStyle = CardDownloadStyle.RING,
)
