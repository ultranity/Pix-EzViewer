/*
 * Ported from PicImageSearch by kitUIN (MIT).
 * Copyright (c) 2021 kitUIN.
 * https://github.com/kitUIN/PicImageSearch
 */
package com.perol.asdpl.pixivez.feature.search.image

import okhttp3.Request

internal object GoogleLensEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.GOOGLE_LENS

    override suspend fun search(image: SearchImage): EngineResult {
        val response =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://lens.google.com/v3/upload")
                    .header("User-Agent", IMAGE_SEARCH_BROWSER_USER_AGENT)
                    .post(image.multipart("encoded_image"))
                    .build(),
                readBody = false,
            )
        val url = response.url
        if (url.host !in setOf("www.google.com", "lens.google.com") ||
            url.queryParameter("vsrid").isNullOrBlank()
        ) {
            throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
        }
        return EngineResult(emptyList(), url.toString(), handoff = true)
    }
}
