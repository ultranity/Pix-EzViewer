package com.perol.asdpl.pixivez.feature.search.image

import com.perol.asdpl.pixivez.app.parsePixivTarget
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

internal interface ImageSearchEngine {
    val id: ImageSearchEngineId

    suspend fun search(image: SearchImage): EngineResult
}

internal enum class ImageSearchEngineId(
    val label: String,
    val browserUrl: String,
    val threshold: Double? = null,
) {
    SAUCE_NAO("SauceNAO", "https://saucenao.com/", 75.0),
    ASCII_2D("ascii2d", "https://ascii2d.net/"),
    IQDB("IQDB", "https://iqdb.org/", 80.0),
    TRACE_MOE("trace.moe", "https://trace.moe/", 85.0),
    E_HENTAI("E-Hentai", "https://e-hentai.org/"),
    GOOGLE_LENS("Google Lens", "https://lens.google.com/"),
    YANDEX("Yandex", "https://yandex.com/images/"),
}

internal class SearchImage(
    private val bytes: ByteArray,
) {
    fun multipart(
        field: String = "file",
        vararg fields: Pair<String, String>,
    ): MultipartBody =
        MultipartBody
            .Builder()
            .setType(MultipartBody.FORM)
            .apply {
                fields.forEach { (name, value) -> addFormDataPart(name, value) }
                addFormDataPart(field, "image.jpg", bytes.toRequestBody("image/jpeg".toMediaType()))
            }.build()
}

internal data class EngineResult(
    val items: List<ImageSearchItem>,
    val browserUrl: String? = null,
    val handoff: Boolean = false,
)

internal data class ImageSearchItem(
    val sourceUrl: String,
    val thumbnailUrl: String? = null,
    val similarity: Double? = null,
    val title: String? = null,
    val author: String? = null,
    val episode: String? = null,
    val fromSeconds: Double? = null,
    val toSeconds: Double? = null,
    val extra: String? = null,
    val hiddenByEngine: Boolean? = null,
) {
    val pixivTarget get() = parsePixivTarget(sourceUrl)
    val sourceHost get() = sourceUrl.toHttpUrlOrNull()?.host
}

internal fun EngineResult.validateUrls(): EngineResult =
    copy(
        browserUrl = browserUrl?.validWebUrl(),
        items =
            items.mapNotNull { item ->
                val source = item.sourceUrl.validWebUrl() ?: return@mapNotNull null
                item.copy(
                    sourceUrl = source,
                    thumbnailUrl = item.thumbnailUrl?.validWebUrl(),
                    similarity = item.similarity?.takeIf { it in 0.0..100.0 },
                )
            },
    )

internal fun String.validWebUrl(): String? = toHttpUrlOrNull()?.takeIf { it.username.isEmpty() && it.password.isEmpty() }?.toString()

internal fun EngineResult.splitBySimilarity(engine: ImageSearchEngineId): Pair<List<ImageSearchItem>, List<ImageSearchItem>> =
    items.partition { item ->
        val similarity = item.similarity
        val threshold = engine.threshold
        item.hiddenByEngine?.not() ?: (similarity == null || threshold == null || similarity >= threshold)
    }

internal fun enabledImageSearchEngines(disabled: Set<String>): Set<ImageSearchEngineId> =
    ImageSearchEngineId.entries.filterNotTo(linkedSetOf()) { it.name in disabled }

internal enum class SearchProblem {
    NETWORK,
    INVALID_RESPONSE,
    RATE_LIMIT,
    SAUCE_DAILY_LIMIT,
    SAUCE_SHORT_LIMIT,
    SAUCE_INVALID_KEY,
    CLOUDFLARE,
}

internal class ImageSearchFailure(
    val problem: SearchProblem,
    val browserUrl: String? = null,
) : IOException()

internal fun parseEngineJson(body: String): JsonObject? =
    try {
        Json.parseToJsonElement(body) as? JsonObject
    } catch (_: SerializationException) {
        null
    }

internal fun JsonElement.textValue(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

internal fun JsonObject.string(name: String): String? = this[name]?.textValue()
