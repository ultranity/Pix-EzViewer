/*
 * E-Hentai client based on the MIT-licensed request format in kitUIN/PicImageSearch.
 * Copyright (c) 2021 kitUIN.
 */
package com.perol.asdpl.pixivez.feature.search.image

import okhttp3.Request
import org.jsoup.Jsoup

internal object EHentaiEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.E_HENTAI

    override suspend fun search(image: SearchImage): EngineResult {
        val response =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://upld.e-hentai.org/image_lookup.php")
                    .post(image.multipart("sfile", "f_sfile" to "File Search", "fs_similar" to "on"))
                    .header("Referer", "https://e-hentai.org/")
                    .build(),
            )
        val result = parseEHentaiResponse(response.body, response.url.toString())
        return result.copy(browserUrl = response.url.toString())
    }
}

internal fun parseEHentaiResponse(
    body: String,
    baseUrl: String,
): EngineResult {
    val document = Jsoup.parse(body, baseUrl)
    val rows = document.select(".itg > tbody > tr, .itg > tr, .itg > .gl1t")
    val items =
        rows.mapNotNull { row ->
            val title = row.selectFirst(".glink")?.text()?.takeIf(String::isNotBlank) ?: return@mapNotNull null
            val titleLink = row.selectFirst(".glink")
            val source =
                titleLink
                    ?.parent()
                    ?.closest("a")
                    ?.absUrl("href")
                    ?.takeIf(String::isNotBlank) ?: titleLink?.absUrl("href")?.takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
            val image = row.selectFirst(".glthumb img, .gl1e img, .gl3t img")
            ImageSearchItem(
                sourceUrl = source,
                thumbnailUrl =
                    image
                        ?.let { it.absUrl("data-src").ifBlank { it.absUrl("src") } }
                        ?.takeIf(String::isNotBlank),
                title = title,
                extra = row.selectFirst(".cs, .cn")?.text()?.takeIf(String::isNotBlank),
            )
        }
    if (items.isEmpty() &&
        !body.contains("No unfiltered results", ignoreCase = true) &&
        !(
            body.contains("Showing galleries with file:", ignoreCase = true) &&
                body.contains("You must start a new search to alter this.", ignoreCase = true)
        )
    ) {
        throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    }
    return EngineResult(items)
}
