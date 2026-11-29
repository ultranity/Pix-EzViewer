/*
 * trace.moe client based on the MIT-licensed request format in kitUIN/PicImageSearch.
 * Copyright (c) 2021 kitUIN.
 */
package com.perol.asdpl.pixivez.feature.search.image

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import okhttp3.Request

internal object TraceMoeEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.TRACE_MOE

    override suspend fun search(image: SearchImage): EngineResult {
        val response =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://api.trace.moe/search?anilistInfo&cutBorders=true")
                    .post(image.multipart())
                    .build(),
            )
        return parseTraceMoeResponse(response.body)
    }
}

internal fun parseTraceMoeResponse(body: String): EngineResult {
    val root = parseEngineJson(body) ?: throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    if (root.string("error")?.isNotBlank() == true) throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    val results = root["result"] as? JsonArray ?: throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    val items =
        results.mapNotNull { result ->
            val entry = result as? JsonObject ?: return@mapNotNull null
            val anilist = entry["anilist"] as? JsonObject
            val title = anilist?.get("title") as? JsonObject
            val imageUrl = entry.string("image")
            val sourceUrl =
                anilist?.string("siteUrl")
                    ?: anilist
                        ?.string("id")
                        ?.toIntOrNull()
                        ?.takeIf { it > 0 }
                        ?.let { "https://anilist.co/anime/$it" }
                    ?: entry.string("video")
                    ?: imageUrl
                    ?: return@mapNotNull null
            val animeTitle =
                listOf("english", "native", "romaji", "chinese").firstNotNullOfOrNull { title?.string(it) }
            val episode =
                when (val value = entry["episode"]) {
                    is JsonArray -> value.mapNotNull { it.textValue() }.joinToString(", ")
                    else -> value?.textValue()
                }?.takeIf { it.isNotBlank() && it != "0" }
            ImageSearchItem(
                sourceUrl = sourceUrl,
                thumbnailUrl = imageUrl,
                similarity = entry.string("similarity")?.toDoubleOrNull()?.times(100.0),
                title = animeTitle ?: entry.string("filename"),
                episode = episode,
                fromSeconds = entry.string("from")?.toDoubleOrNull(),
                toSeconds = entry.string("to")?.toDoubleOrNull(),
            )
        }
    return EngineResult(items)
}
