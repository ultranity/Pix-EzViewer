package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.model.FramesBean
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Sources of an ugoira, smallest first. Pixiv packs every ugoira into a 600×600 and a 1920×1080 ZIP; frames larger
 * than that exist only as separate `_ugoira<n>` originals, which the app packs into a ZIP itself.
 */
internal enum class UgoiraResolution(
    val token: String,
) {
    Medium("600x600"),
    Large("1920x1080"),
    Original("original"),
    ;

    companion object {
        fun of(token: String?): UgoiraResolution? = entries.firstOrNull { it.token == token }

        /** The source an `animation.json` `src` URL came from. */
        fun ofSource(src: String?): UgoiraResolution? =
            when {
                src == null -> null
                "/img-original/" in src -> Original
                "ugoira${Large.token}" in src -> Large
                "ugoira${Medium.token}" in src -> Medium
                else -> null
            }
    }
}

/** Pixiv scales frames to fit inside 1920×1080, so a work beyond it has larger originals. */
internal fun ugoiraExceedsLargeZip(
    width: Int,
    height: Int,
) = width > 1920 || height > 1080

/** Sources worth offering for a work: originals only when they are larger than the 1920×1080 ZIP. */
internal fun ugoiraResolutions(
    width: Int,
    height: Int,
): List<UgoiraResolution> =
    if (ugoiraExceedsLargeZip(width, height)) {
        UgoiraResolution.entries
    } else {
        listOf(UgoiraResolution.Medium, UgoiraResolution.Large)
    }

/** Playback stays on pixiv's ZIPs, which are one request each: the lowest image quality plays 600×600. */
internal fun ugoiraPlaybackResolution(imageQuality: Int) = if (imageQuality == 0) UgoiraResolution.Medium else UgoiraResolution.Large

/** The download quality setting (0 medium, 1 large, 2 original) applied to a work of [width]×[height]. */
internal fun ugoiraDownloadResolution(
    downloadQuality: Int,
    width: Int,
    height: Int,
): UgoiraResolution =
    when {
        downloadQuality <= 0 -> UgoiraResolution.Medium
        downloadQuality >= 2 && ugoiraExceedsLargeZip(width, height) -> UgoiraResolution.Original
        else -> UgoiraResolution.Large
    }

/** What playback shows right away and what it fetches meanwhile. */
internal data class UgoiraPlaybackPlan(
    val playNow: UgoiraResolution?,
    val fetch: UgoiraResolution?,
)

/**
 * Playback of [requested] given the complete ZIPs in [cached]: the requested one, or a better cached one, plays without
 * a fetch; otherwise the best cached one plays while [requested] loads. Original frames can be far larger than the
 * screen, so they play when [requested] or when nothing else is cached, such as frames an old version saved.
 */
internal fun planUgoiraPlayback(
    requested: UgoiraResolution,
    cached: Set<UgoiraResolution>,
): UgoiraPlaybackPlan {
    val playable =
        cached
            .filterTo(mutableSetOf()) { it != UgoiraResolution.Original || requested == UgoiraResolution.Original }
            .ifEmpty { cached }
    val best = playable.maxOrNull() ?: return UgoiraPlaybackPlan(null, requested)
    return when {
        requested in playable -> UgoiraPlaybackPlan(requested, null)
        best > requested -> UgoiraPlaybackPlan(best, null)
        else -> UgoiraPlaybackPlan(best, requested)
    }
}

/**
 * Where a work's ugoira lives outside the cache: [firstFrameUrl] (`…/img-original/…_ugoira0.jpg`) for fetching, and
 * [stem], the save path without extension, for files saved before: `<stem>.zip`, or the `<stem>/` folder old versions
 * filled with one file per frame. [width] and [height] are the work's size, which tells a local file's source.
 */
@Serializable
internal data class UgoiraSource(
    val firstFrameUrl: String,
    val stem: List<String>,
    val width: Int,
    val height: Int,
) {
    val zipPath: List<String> get() = stem.dropLast(1) + "${stem.last()}.zip"
}

/** [width]×[height] scaled down, never up, to fit inside [boxWidth]×[boxHeight]. */
internal fun fitInside(
    width: Int,
    height: Int,
    boxWidth: Int,
    boxHeight: Int,
): Pair<Int, Int> {
    if (width <= boxWidth && height <= boxHeight) return width to height
    val scale = minOf(boxWidth.toDouble() / width, boxHeight.toDouble() / height)
    return Math.round(width * scale).toInt() to Math.round(height * scale).toInt()
}

/**
 * The source of local frames of [frameWidth]×[frameHeight] for a work of [workWidth]×[workHeight]: the best source
 * whose frames have that size (pixiv fits its ZIPs inside 600×600 and 1920×1080), or by those bounds alone when the
 * work size is unknown or matches none.
 */
internal fun ugoiraResolutionOfFrames(
    frameWidth: Int,
    frameHeight: Int,
    workWidth: Int,
    workHeight: Int,
): UgoiraResolution {
    fun matches(size: Pair<Int, Int>) = kotlin.math.abs(size.first - frameWidth) <= 2 && kotlin.math.abs(size.second - frameHeight) <= 2
    if (workWidth > 0 && workHeight > 0) {
        if (ugoiraExceedsLargeZip(workWidth, workHeight) && matches(workWidth to workHeight)) return UgoiraResolution.Original
        if (matches(fitInside(workWidth, workHeight, 1920, 1080))) return UgoiraResolution.Large
        if (matches(fitInside(workWidth, workHeight, 600, 600))) return UgoiraResolution.Medium
    }
    return when {
        ugoiraExceedsLargeZip(frameWidth, frameHeight) -> UgoiraResolution.Original
        frameWidth > 600 || frameHeight > 600 -> UgoiraResolution.Large
        else -> UgoiraResolution.Medium
    }
}

/**
 * The local file for each metadata frame of work [id], among [names] (a folder's files or a ZIP's entries): the
 * frame's own name (`000000.jpg`, as in pixiv's ZIP), or `<id>_ugoira<n>.<ext>` as old versions saved originals one
 * by one, or the frame's name with another extension. Null when any frame is missing, so incomplete data is skipped.
 */
internal fun matchUgoiraFrames(
    id: Int,
    names: Collection<String>,
    frames: List<FramesBean>,
): List<String>? {
    if (frames.isEmpty()) return null
    val byStem = names.groupBy { it.substringBeforeLast('.') }
    return frames.mapIndexed { index, frame ->
        frame.file.takeIf { it in names }
            ?: byStem["${id}_ugoira$index"]?.firstOrNull()
            ?: byStem[frame.file.substringBeforeLast('.')]?.firstOrNull()
            ?: return null
    }
}

/** A cached ugoira ZIP: one per work and source. */
internal data class UgoiraKey(
    val id: Int,
    val resolution: UgoiraResolution,
) {
    /** The complete ZIP, which always has [UGOIRA_ANIMATION_ENTRY]. */
    val zipName: String get() = "${id}_${resolution.token}.zip"

    /** Bytes fetched so far (frames, for originals); a fetch continues from there. */
    val partName: String get() = "$zipName.part"
}

/**
 * Where a save of [resolution] comes from, from the first original frame (`…/img-original/…_ugoira0.jpg`): pixiv's
 * ZIP (`…/img-zip-ugoira/…_ugoira1920x1080.zip`, the layout PixivUtil2 relies on too), or the work page for original
 * frames, which are many URLs.
 */
internal fun ugoiraSourceUrl(
    id: Int,
    firstFrameUrl: String,
    resolution: UgoiraResolution,
): String {
    val marker = firstFrameUrl.lastIndexOf("_ugoira0.")
    if (resolution == UgoiraResolution.Original || marker < 0) return "https://www.pixiv.net/artworks/$id"
    return firstFrameUrl.substring(0, marker).replace("/img-original/", "/img-zip-ugoira/") + "_ugoira${resolution.token}.zip"
}

/** Whether a logged download URL is an ugoira save ([ugoiraSourceUrl]) rather than a file Ketch can fetch. */
internal fun isUgoiraSaveUrl(url: String) = "/img-zip-ugoira/" in url || "www.pixiv.net/artworks/" in url

/** What a partial ZIP was fetched from, kept next to it so a resume can tell whether the server file changed. */
@Serializable
internal data class UgoiraPartInfo(
    val url: String,
    /** The ETag, or else the Last-Modified date, sent back as `If-Range`. */
    val validator: String?,
)

internal fun encodeUgoiraPartInfo(info: UgoiraPartInfo): String = animationJson.encodeToString(UgoiraPartInfo.serializer(), info)

internal fun decodeUgoiraPartInfo(text: String): UgoiraPartInfo? =
    try {
        animationJson.decodeFromString(UgoiraPartInfo.serializer(), text)
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

/** The `If-Range` value that continues [info]'s partial file of [url]; null when it cannot be continued. */
internal fun ugoiraIfRange(
    info: UgoiraPartInfo?,
    url: String,
): String? = info?.takeIf { it.url == url }?.validator

/** URL of frame [index] from the URL of the first original frame (`…_ugoira0.jpg`). */
internal fun ugoiraFrameUrl(
    firstFrameUrl: String,
    index: Int,
): String {
    val marker = firstFrameUrl.lastIndexOf("_ugoira0.")
    require(marker >= 0) { "Not an ugoira frame URL: $firstFrameUrl" }
    return firstFrameUrl.substring(0, marker) + "_ugoira$index." + firstFrameUrl.substringAfterLast('.')
}

/**
 * Frame list inside every ZIP the app keeps or saves, so the file describes its own timing. The name and the object
 * with `frames` follow PixivUtil2's `.ugoira` files, which Honeyview plays; gallery-dl writes the same name with a
 * bare frame array, which [decodeUgoiraAnimation] also reads.
 */
internal const val UGOIRA_ANIMATION_ENTRY = "animation.json"

@Serializable
internal class UgoiraAnimation(
    val src: String? = null,
    val mime_type: String? = null,
    val frames: List<FramesBean> = emptyList(),
)

private val animationJson =
    Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

internal fun encodeUgoiraAnimation(
    src: String?,
    frames: List<FramesBean>,
): String {
    val mimeType =
        when (
            frames
                .firstOrNull()
                ?.file
                ?.substringAfterLast('.')
                ?.lowercase()
        ) {
            "png" -> "image/png"
            "gif" -> "image/gif"
            else -> "image/jpeg"
        }
    return animationJson.encodeToString(UgoiraAnimation.serializer(), UgoiraAnimation(src, mimeType, frames))
}

/** An `animation.json` in the PixivUtil2 or the gallery-dl shape; null when it lists no frames. */
internal fun decodeUgoiraAnimation(text: String): UgoiraAnimation? =
    try {
        val animation =
            when (val root = animationJson.parseToJsonElement(text)) {
                is JsonArray -> UgoiraAnimation(frames = animationJson.decodeFromJsonElement<List<FramesBean>>(root))
                is JsonObject -> animationJson.decodeFromJsonElement<UgoiraAnimation>(root)
                else -> null
            }
        animation?.takeIf { it.frames.isNotEmpty() && it.frames.all { frame -> frame.file.isNotEmpty() } }
    } catch (_: SerializationException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

/** The `Range` header that continues a fetch after [partialLength] bytes; none for a fresh fetch. */
internal fun ugoiraRangeHeader(partialLength: Long): String? = if (partialLength > 0) "bytes=$partialLength-" else null

/** What to do with the response to a fetch that already has some bytes. */
internal enum class UgoiraResume {
    /** The server continues where the partial file ends. */
    Append,

    /** The server sends the whole file: write it from the start. */
    Overwrite,

    /** The partial file already holds the whole file. */
    Complete,

    /** The partial file does not match the server's file: drop it and fetch again without a range. */
    Restart,
}

/** Decides from the status code and `Content-Range`; null for a failed request. */
internal fun ugoiraResume(
    partialLength: Long,
    code: Int,
    contentRange: String?,
): UgoiraResume? {
    // "bytes 100-199/200" for 206, "bytes */200" for 416.
    val range = contentRange?.trim()?.removePrefix("bytes")?.trim()
    return when (code) {
        206 -> {
            val start = range?.substringBefore('-')?.toLongOrNull()
            if (start == partialLength) UgoiraResume.Append else UgoiraResume.Restart
        }
        in 200..299 -> UgoiraResume.Overwrite
        416 -> {
            val total = range?.substringAfter('/', "")?.toLongOrNull()
            if (partialLength > 0 && total == partialLength) UgoiraResume.Complete else UgoiraResume.Restart
        }
        else -> null
    }
}

/** A file in the ugoira cache folder. */
internal data class UgoiraCacheFile(
    val name: String,
    val size: Long,
    val lastUsed: Long,
)

/**
 * Names to delete so the cache fits [limit] bytes: least recently used first, never one in [keep] (fetches in
 * progress and the ZIP just used).
 */
internal fun planUgoiraEviction(
    files: List<UgoiraCacheFile>,
    limit: Long,
    keep: Set<String>,
): List<String> {
    var total = files.sumOf { it.size }
    val evicted = mutableListOf<String>()
    for (file in files.sortedBy { it.lastUsed }) {
        if (total <= limit) break
        if (file.name in keep) continue
        evicted += file.name
        total -= file.size
    }
    return evicted
}
