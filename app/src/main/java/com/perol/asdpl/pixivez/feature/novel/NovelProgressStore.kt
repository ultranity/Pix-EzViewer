package com.perol.asdpl.pixivez.feature.novel

import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

// 阅读进度:novelId → (块位置, 像素偏移)。JSON 存 SharedPreferences,LRU 上限 200
@Serializable
data class NovelProgress(
    val position: Int,
    val offset: Int,
    val at: Long,
)

fun trimLru(
    map: Map<Int, NovelProgress>,
    limit: Int,
): Map<Int, NovelProgress> =
    if (map.size <= limit) {
        map
    } else {
        map.entries
            .sortedByDescending { it.value.at }
            .take(limit)
            .associate { it.key to it.value }
    }

object NovelProgressStore {
    private const val LIMIT = 200

    private fun all(): Map<Int, NovelProgress> =
        runCatching {
            gson.decodeFromString<Map<Int, NovelProgress>>(
                appSettings.novelProgressJson ?: return emptyMap(),
            )
        }.getOrDefault(emptyMap())

    fun load(novelId: Int): NovelProgress? = all()[novelId]

    fun save(
        novelId: Int,
        position: Int,
        offset: Int,
    ) {
        val next =
            trimLru(
                all() + (novelId to NovelProgress(position, offset, System.currentTimeMillis())),
                LIMIT,
            )
        appSettings.novelProgressJson = gson.encodeToString(next)
    }
}
