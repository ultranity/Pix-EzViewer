package com.perol.asdpl.pixivez.feature.search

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
