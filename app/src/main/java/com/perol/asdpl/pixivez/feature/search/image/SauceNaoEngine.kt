/*
 * SauceNAO client based on the MIT-licensed request format in kitUIN/PicImageSearch.
 * Copyright (c) 2021 kitUIN.
 */
package com.perol.asdpl.pixivez.feature.search.image

import com.perol.asdpl.pixivez.app.PixivTarget
import com.perol.asdpl.pixivez.app.parsePixivTarget
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

private val sauceSearchUrl = "https://saucenao.com/search.php".toHttpUrl()

internal class SauceNaoEngine(
    apiKey: String?,
) : ImageSearchEngine {
    override val id = ImageSearchEngineId.SAUCE_NAO
    private val key = apiKey?.takeIf(String::isNotBlank)

    override suspend fun search(image: SearchImage): EngineResult {
        val response = fetchImageSearch(request(image), acceptedErrorCodes = setOf(400, 403, 429))
        if (response.cloudflareChallenge) throw ImageSearchFailure(SearchProblem.CLOUDFLARE, id.browserUrl)
        return if (key == null) {
            parseSauceNaoHtml(response.body, response.url, response.code)
        } else {
            parseSauceNaoResponse(response.body, response.code)
        }
    }

    fun request(image: SearchImage): Request {
        val url =
            key?.let {
                sauceSearchUrl
                    .newBuilder()
                    .addQueryParameter("output_type", "2")
                    .addQueryParameter("numres", "20")
                    .addQueryParameter("db", "999")
                    .addQueryParameter("minsim", "0")
                    .addQueryParameter("api_key", it)
                    .build()
            } ?: sauceSearchUrl
        return Request
            .Builder()
            .url(url)
            .post(image.multipart())
            .build()
    }
}

internal fun parseSauceNaoHtml(
    body: String,
    url: HttpUrl,
    httpCode: Int,
): EngineResult {
    val document = Jsoup.parse(body, url.toString())
    val rows = document.select("div.result:has(table.resulttable)")
    if (rows.isEmpty()) {
        val message = document.text()
        when {
            message.contains("Daily Search Limit Exceeded", ignoreCase = true) ->
                throw ImageSearchFailure(SearchProblem.SAUCE_DAILY_LIMIT)
            message.contains("Search Rate Too High", ignoreCase = true) ->
                throw ImageSearchFailure(SearchProblem.SAUCE_SHORT_LIMIT)
        }
    }
    if (httpCode == 429) throw ImageSearchFailure(SearchProblem.RATE_LIMIT)
    if (httpCode !in 200..299 || (rows.isEmpty() && document.selectFirst("#yourimage img") == null)) {
        throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    }
    val items =
        rows.mapNotNull { row ->
            val links =
                (row.select(".resultcontent a[href]") + row.select(".resultmiscinfo a[href]")).mapNotNull { link ->
                    link.absUrl("href").validWebUrl()?.takeUnless { it.toHttpUrl().host == sauceSearchUrl.host }
                }
            val source =
                links.firstOrNull { parsePixivTarget(it) is PixivTarget.Work }
                    ?: links.firstOrNull { parsePixivTarget(it) !is PixivTarget.Artist }
                    ?: return@mapNotNull null
            val thumbnail = row.selectFirst(".resultimage img")
            val title = row.selectFirst(".resulttitle")
            ImageSearchItem(
                sourceUrl = source,
                thumbnailUrl = thumbnail?.let { it.absUrl(if (it.hasAttr("data-src")) "data-src" else "src") },
                similarity =
                    row
                        .selectFirst(".resultsimilarityinfo")
                        ?.text()
                        ?.removeSuffix("%")
                        ?.trim()
                        ?.toDoubleOrNull(),
                title =
                    title?.text()?.takeUnless { it.isBlank() || title.select("strong").any { it.text().endsWith(":") } }
                        ?: row.sauceField("Material"),
                author = row.sauceField("Member", "Author", "Creator", "Creator(s)", "Artist", "User"),
                hiddenByEngine = row.hasClass("hidden"),
            )
        }
    val queryImage = document.selectFirst("#yourimage img")?.absUrl("src")
    return EngineResult(items, browserUrl = sauceBrowserUrl(queryImage))
}

private fun Element.sauceField(vararg names: String): String? {
    val label =
        select(".resultcontent strong").firstOrNull { field ->
            names.any { it.equals(field.text().removeSuffix(":"), ignoreCase = true) }
        } ?: return null
    return generateSequence(label.nextSibling()) { it.nextSibling() }
        .takeWhile { it.nodeName() != "br" && it.nodeName() != "strong" }
        .joinToString("") {
            when (it) {
                is TextNode -> it.text()
                is Element -> it.text()
                else -> ""
            }
        }.trim()
        .takeIf(String::isNotBlank)
}

internal fun parseSauceNaoResponse(
    body: String,
    httpCode: Int = 200,
): EngineResult {
    val root = parseEngineJson(body)
    val header =
        root?.get("header") as? JsonObject
            ?: throw ImageSearchFailure(if (httpCode == 429) SearchProblem.RATE_LIMIT else SearchProblem.INVALID_RESPONSE)
    val status = header.number("status")
    val longRemaining = header.number("long_remaining")
    val shortRemaining = header.number("short_remaining")
    val message = header.string("message").orEmpty()
    when {
        status != null && status < 0 && (longRemaining == 0.0 || message.contains("daily", ignoreCase = true)) ->
            throw ImageSearchFailure(SearchProblem.SAUCE_DAILY_LIMIT)
        status != null && status < 0 && (shortRemaining == 0.0 || message.contains("30 seconds", ignoreCase = true)) ->
            throw ImageSearchFailure(SearchProblem.SAUCE_SHORT_LIMIT)
        httpCode == 429 -> throw ImageSearchFailure(SearchProblem.RATE_LIMIT)
        message.contains("api key", ignoreCase = true) || message.contains("anonymous account type", ignoreCase = true) ->
            throw ImageSearchFailure(SearchProblem.SAUCE_INVALID_KEY)
        status == null || status < 0 || httpCode !in 200..299 ->
            throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    }
    val results = root["results"] as? JsonArray ?: throw ImageSearchFailure(SearchProblem.INVALID_RESPONSE)
    val items =
        results.mapNotNull { entry ->
            val result = entry as? JsonObject ?: return@mapNotNull null
            val data = result["data"] as? JsonObject ?: return@mapNotNull null
            val resultHeader = result["header"] as? JsonObject ?: return@mapNotNull null
            val source =
                data
                    .string("pixiv_id")
                    ?.toIntOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { "https://www.pixiv.net/artworks/$it" }
                    ?: (data["ext_urls"] as? JsonArray)?.firstNotNullOfOrNull { value -> value.textValue()?.validWebUrl() }
                    ?: data.string("url")?.validWebUrl()
                    ?: data.string("source")?.validWebUrl()
                    ?: return@mapNotNull null
            ImageSearchItem(
                sourceUrl = source,
                thumbnailUrl = resultHeader.string("thumbnail"),
                similarity = resultHeader.number("similarity"),
                title = data.firstString("title", "material", "jp_name", "eng_name", "source", "created_at"),
                author =
                    data.firstString(
                        "author",
                        "member_name",
                        "creator",
                        "twitter_user_handle",
                        "author_name",
                        "user_name",
                        "artist",
                        "company",
                    ),
            )
        }
    return EngineResult(items = items, browserUrl = sauceBrowserUrl(header.string("query_image_display")))
}

private fun sauceBrowserUrl(image: String?): String? =
    image
        ?.takeIf(String::isNotBlank)
        ?.let(sauceSearchUrl::resolve)
        ?.takeIf { it.host == sauceSearchUrl.host && it.isHttps }
        ?.let {
            sauceSearchUrl
                .newBuilder()
                .addQueryParameter("url", it.toString())
                .build()
                .toString()
        }

private fun JsonObject.number(name: String): Double? = string(name)?.toDoubleOrNull()

private fun JsonObject.firstString(vararg names: String): String? =
    names.firstNotNullOfOrNull { name ->
        when (val value = this[name]) {
            is JsonArray -> value.mapNotNull { it.textValue() }.joinToString(", ").takeIf(String::isNotBlank)
            is JsonPrimitive -> value.contentOrNull?.takeIf(String::isNotBlank)
            else -> null
        }
    }
