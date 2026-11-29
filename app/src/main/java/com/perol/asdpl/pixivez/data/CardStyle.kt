package com.perol.asdpl.pixivez.data

import kotlinx.serialization.Serializable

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
internal data class CardPosition(
    val x: Float,
    val y: Float,
)

@Serializable
internal data class CardStyle(
    val avatarVisible: Boolean = true,
    val avatarPosition: CardPosition = DEFAULT_AVATAR_POSITION,
    val avatarOpacity: Int = 85,
    val avatarSize: CardSize = CardSize.MEDIUM,
    val bookmarkVisible: Boolean = true,
    val bookmarkPosition: CardPosition = DEFAULT_BOOKMARK_POSITION,
    val bookmarkOpacity: Int = DEFAULT_BOOKMARK_OPACITY,
    val bookmarkSize: CardSize = CardSize.MEDIUM,
    val authorVisible: Boolean = false,
    val titleVisible: Boolean = false,
    val downloadStyle: CardDownloadStyle = CardDownloadStyle.RING,
) {
    companion object {
        val DEFAULT_AVATAR_POSITION = CardPosition(0f, 0f)
        val DEFAULT_BOOKMARK_POSITION = CardPosition(1f, 1f)
        const val DEFAULT_BOOKMARK_OPACITY = 40
    }
}
