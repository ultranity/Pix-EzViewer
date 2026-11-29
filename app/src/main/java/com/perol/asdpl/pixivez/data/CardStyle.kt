package com.perol.asdpl.pixivez.data

import kotlinx.serialization.Serializable

internal enum class CardSize {
    SMALL,
    MEDIUM,
    LARGE,
}

@Serializable
internal data class CardPosition(
    val x: Float,
    val y: Float,
)

@Serializable
internal data class CardStyle(
    val avatarVisible: Boolean = true,
    val avatarPosition: CardPosition? = null,
    val avatarOpacity: Int = 85,
    val avatarSize: CardSize = CardSize.MEDIUM,
    val avatarRadius: Float = 1f,
    val avatarDocked: Boolean = false,
    val bookmarkVisible: Boolean = true,
    val bookmarkPosition: CardPosition? = null,
    val bookmarkOpacity: Int = DEFAULT_BOOKMARK_OPACITY,
    val bookmarkSize: CardSize = CardSize.MEDIUM,
    val bookmarkRadius: Float = 1f,
    val bookmarkDocked: Boolean = false,
    val authorVisible: Boolean = false,
    val titleVisible: Boolean = false,
    val badgeVisible: Boolean = true,
    val badgePosition: CardPosition? = null,
    val badgeOpacity: Int = DEFAULT_BADGE_OPACITY,
    val badgeSize: CardSize = CardSize.MEDIUM,
    val badgeRadius: Float = 0.5f,
) {
    companion object {
        const val DEFAULT_BOOKMARK_OPACITY = 40
        const val DEFAULT_BADGE_OPACITY = 40
    }
}

internal enum class CardStylePreset(
    val style: CardStyle,
) {
    DEFAULT(CardStyle()),
    MINIMAL(CardStyle(avatarVisible = false, badgeVisible = false, bookmarkSize = CardSize.SMALL)),
    INFO_BAR(CardStyle(authorVisible = true, titleVisible = true, avatarDocked = true, bookmarkDocked = true)),
    ;

    companion object {
        fun matching(style: CardStyle): CardStylePreset? = entries.firstOrNull { it.style == style }
    }
}
