/*
 * Ported from PicImageSearch by kitUIN (MIT).
 * Copyright (c) 2021 kitUIN.
 * https://github.com/kitUIN/PicImageSearch
 */
package com.perol.asdpl.pixivez.feature.search.image

import okhttp3.Request

internal object YandexEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.YANDEX

    override suspend fun search(image: SearchImage): EngineResult {
        val response =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://yandex.com/images/search?rpt=imageview&cbir_page=sites")
                    .header("User-Agent", IMAGE_SEARCH_BROWSER_USER_AGENT)
                    .post(image.multipart("upfile", "prg" to "1"))
                    .build(),
                readBody = false,
            )
        val url = response.url
        if (url.host !in setOf("yandex.com", "www.yandex.com") ||
            url.queryParameter("cbir_id").isNullOrBlank()
        ) {
            throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
        }
        return EngineResult(emptyList(), url.toString(), handoff = true)
    }
}
