/*
 * IQDB client based on the MIT-licensed request format in kitUIN/PicImageSearch.
 * Copyright (c) 2021 kitUIN.
 */
package com.perol.asdpl.pixivez.feature.search.image

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

internal object IqdbEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.IQDB

    override suspend fun search(image: SearchImage): EngineResult {
        val response =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://iqdb.org/")
                    .post(image.multipart())
                    .build(),
            )
        return parseIqdbResponse(response.body, response.url.toString())
    }
}

internal fun parseIqdbResponse(
    body: String,
    baseUrl: String,
): EngineResult {
    val document = Jsoup.parse(body, baseUrl)
    val tables = document.select("#pages > div > table")
    val queryTable = tables.first() ?: throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    val items = tables.drop(1).mapNotNull(::parseIqdbItem)
    val lowItems = document.select("#more1 > div.pages > div > table").mapNotNull(::parseIqdbItem)
    val uploadedImage =
        queryTable
            .selectFirst("img")
            ?.absUrl("src")
            ?.validWebUrl()
    val browserUrl =
        uploadedImage?.let {
            "https://iqdb.org/".toHttpUrl().newBuilder().addQueryParameter("url", it).build().toString()
        }
    return EngineResult(items + lowItems, browserUrl = browserUrl)
}

private fun parseIqdbItem(table: Element): ImageSearchItem? {
    if (table.selectFirst("th")?.text()?.contains("No relevant matches", ignoreCase = true) == true) return null
    val imageLink = table.selectFirst("td.image > a") ?: return null
    val source = imageLink.absUrl("href").takeIf(String::isNotBlank) ?: return null
    return ImageSearchItem(
        sourceUrl = source,
        thumbnailUrl = imageLink.selectFirst("img")?.absUrl("src")?.takeIf(String::isNotBlank),
        similarity =
            table
                .select("td")
                .lastOrNull { it.text().endsWith("% similarity") }
                ?.text()
                ?.substringBefore('%')
                ?.trim()
                ?.toDoubleOrNull(),
    )
}
