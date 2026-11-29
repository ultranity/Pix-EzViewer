package com.perol.asdpl.pixivez.feature.illust.list

import com.perol.asdpl.pixivez.data.model.Illust

fun xorCondition(
    showTrue: Boolean,
    showFalse: Boolean,
    bool: Boolean,
): Boolean = (!(showTrue && showFalse)) && (showTrue xor bool)

data class FilterState(
    val maxSanity: Int = 7,
    val restrictSanity: Int = 7,
    val blockTags: Set<String> = emptySet(),
    val blockUsers: Set<Int> = emptySet(),
    val showBlocked: Boolean = false,
    val showPrivate: Boolean = true,
    val showPublic: Boolean = true,
    val showBookmarked: Boolean = true,
    val showNotBookmarked: Boolean = true,
    val showDownloaded: Boolean = true,
    val showNotDownloaded: Boolean = true,
    val showIllust: Boolean = true,
    val showManga: Boolean = true,
    val showUgoira: Boolean = true,
    val showFollowed: Boolean = true,
    val showNotFollowed: Boolean = true,
    val showAINone: Boolean = true,
    val showAIHalf: Boolean = true,
    val showAIFull: Boolean = true,
) {
    val filterDownloads: Boolean
        get() = !showDownloaded || !showNotDownloaded
}

enum class WorkVisibility { Normal, Blocked, Blurred }

fun FilterState.evaluate(
    item: Illust,
    isDownloaded: Boolean,
): WorkVisibility? {
    val blocked = item.user.id in blockUsers || item.tags.any { it.name in blockTags }
    val blurred = item.sanity > maxSanity
    if (!showBlocked && (blocked || blurred)) return null
    if (xorCondition(showPrivate, showPublic, item.sanity > restrictSanity) ||
        xorCondition(showBookmarked, showNotBookmarked, item.is_bookmarked) ||
        xorCondition(showFollowed, showNotFollowed, item.user.is_followed) ||
        xorCondition(showDownloaded, showNotDownloaded, isDownloaded) ||
        (!showAINone && item.illust_ai_type == 0) ||
        (!showAIHalf && item.illust_ai_type == 1) ||
        (!showAIFull && item.illust_ai_type == 2) ||
        (!showIllust && item.type == "illust") ||
        (!showManga && item.type == "manga") ||
        (!showUgoira && item.type == "ugoira")
    ) {
        return null
    }
    return when {
        blocked -> WorkVisibility.Blocked
        blurred -> WorkVisibility.Blurred
        else -> WorkVisibility.Normal
    }
}

enum class LocalSort {
    IllustId,
    Bookmark,
    View,
    Comments,
    CreateTime,
    ;

    val comparator: Comparator<Illust>
        get() =
            when (this) {
                IllustId -> compareBy { it.id }
                Bookmark -> compareBy { it.total_bookmarks }
                View -> compareBy { it.total_view }
                Comments -> compareBy { it.total_comments }
                CreateTime -> compareBy { it.create_date }
            }
}
