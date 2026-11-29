/*
 * ascii2d client based on the MIT-licensed request format in kitUIN/PicImageSearch.
 * Copyright (c) 2021 kitUIN.
 */
package com.perol.asdpl.pixivez.feature.search.image

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Document

internal object Ascii2dEngine : ImageSearchEngine {
    override val id = ImageSearchEngineId.ASCII_2D

    override suspend fun search(image: SearchImage): EngineResult {
        val color =
            fetchImageSearch(
                Request
                    .Builder()
                    .url("https://ascii2d.net/search/file")
                    .post(image.multipart())
                    .build(),
                acceptedErrorCodes = setOf(403),
            )
        val colorDocument = Jsoup.parse(color.body, color.url.toString())
        val colorResult = parseAscii2dResponse(colorDocument, color.code, color.cloudflareChallenge, id.browserUrl)
        val featureUrl =
            colorDocument
                .selectFirst("a[href*=/bovw/]")
                ?.absUrl("href")
                ?.toHttpUrlOrNull()
                ?.takeIf { it.isHttps && it.host == "ascii2d.net" && it.encodedPath.startsWith("/bovw/") }
        val response =
            if (featureUrl == null) {
                null
            } else {
                fetchImageSearch(
                    Request
                        .Builder()
                        .url(featureUrl)
                        .get()
                        .build(),
                    acceptedErrorCodes = setOf(403),
                )
            }
        val featureResult =
            response?.let {
                val document = Jsoup.parse(it.body, it.url.toString())
                parseAscii2dResponse(document, it.code, it.cloudflareChallenge, it.url.toString())
            }
        val results = (colorResult.items + featureResult?.items.orEmpty()).distinctBy { it.sourceUrl }
        return EngineResult(results, browserUrl = response?.url?.toString() ?: color.url.toString())
    }
}

internal fun parseAscii2dResponse(
    body: String,
    baseUrl: String,
): EngineResult = parseAscii2dResponse(Jsoup.parse(body, baseUrl), 200, false, baseUrl)

private fun parseAscii2dResponse(
    document: Document,
    code: Int,
    challenge: Boolean,
    browserUrl: String,
): EngineResult {
    if (challenge || isAscii2dChallenge(document)) throw ImageSearchFailure(SearchProblem.CLOUDFLARE, browserUrl)
    if (code !in 200..299) throw ImageSearchFailure(SearchProblem.NETWORK, browserUrl)
    val rows = document.select("div.row.item-box")
    if (rows.isEmpty()) throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE, browserUrl)
    val items =
        rows.mapNotNull { row ->
            val imageUrl = row.selectFirst("img")?.absUrl("src")
            val info = row.selectFirst("div.detail-box.gray-link")
            val links = info?.select("a").orEmpty()
            val primary = links.firstOrNull()
            val author = links.getOrNull(1)
            val fallback = row.selectFirst("div.pull-xs-right a")
            val source =
                primary?.absUrl("href")?.takeIf(String::isNotBlank)
                    ?: fallback?.absUrl("href")?.takeIf(String::isNotBlank)
                    ?: return@mapNotNull null
            ImageSearchItem(
                sourceUrl = source,
                thumbnailUrl = imageUrl?.takeIf(String::isNotBlank),
                title = primary?.text()?.takeIf(String::isNotBlank) ?: info?.selectFirst("h6")?.text()?.takeIf(String::isNotBlank),
                author = author?.text()?.takeIf(String::isNotBlank),
            )
        }
    return EngineResult(items)
}

private fun isAscii2dChallenge(document: Document): Boolean =
    document.title().contains("Just a moment", ignoreCase = true) ||
        document.text().contains("Enable JavaScript and cookies to continue", ignoreCase = true)
