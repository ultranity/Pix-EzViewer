package com.perol.asdpl.pixivez.feature.search

import android.os.SystemClock
import com.perol.asdpl.pixivez.app.PixivTarget
import com.perol.asdpl.pixivez.data.model.NovelTrendTagsBean
import com.perol.asdpl.pixivez.data.model.TrendTagsBean

internal data class TrendingTag(
    val name: String,
    val translatedName: String?,
    val imageUrl: String,
    val target: PixivTarget,
)

internal fun TrendTagsBean.toTrendingTag() =
    TrendingTag(
        name = tag,
        translatedName = translated_name,
        imageUrl = illust.meta.first().square_medium,
        target = PixivTarget.Work(illust.id),
    )

internal fun NovelTrendTagsBean.toTrendingTag() =
    TrendingTag(
        name = tag,
        translatedName = translated_name,
        imageUrl = novel.image_urls.square_medium,
        target = PixivTarget.Novel(novel.id),
    )

/** Trending tags change slowly; reuse them across search page openings within the process. */
internal object TrendingTagCache {
    private const val MAX_AGE_MILLIS = 30 * 60 * 1000L

    private class Entry(
        val tags: List<TrendingTag>,
        val time: Long,
    )

    private val entries = mutableMapOf<Boolean, Entry>()

    @Synchronized
    fun get(
        novel: Boolean,
        now: Long = SystemClock.elapsedRealtime(),
    ): List<TrendingTag>? = entries[novel]?.takeIf { now - it.time < MAX_AGE_MILLIS }?.tags

    @Synchronized
    fun put(
        novel: Boolean,
        tags: List<TrendingTag>,
        now: Long = SystemClock.elapsedRealtime(),
    ) {
        if (tags.isNotEmpty()) entries[novel] = Entry(tags, now)
    }
}
