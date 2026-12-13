/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.feature.download

import android.net.Uri
import com.bumptech.glide.Glide
import com.ketch.DownloadModel
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.data.storage.Entry
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** Values of the "split download folder" setting; stored as the ListPreference entry value. */
object DownloadFolderSplit {
    const val NONE = 0
    const val ARTIST = 1
    const val ID_RANGE = 2
}

/** One folder per million work IDs, named by the leading digits: 130123456 → "130xxxxxx". */
internal fun idRangeFolder(id: Int): String = "${id / 1_000_000}xxxxxx"

fun String.toLegal(): String =
    this
        .replace(Regex("[\\x00-\\x1f]"), "")
        .replace("\t", "    ")
        .replace("/", "／")
        .replace("\\", "＼")
        .replace(":", "꞉")
        .replace("*", "∗")
        .replace("?", "？")
        .replace("|", "ǀ")
        .replace("\"", "\'\'")
        .replace("<", "＜")
        .replace(">", "＞")

@Serializable
class IllustD(
    val id: Int = 0,
    val part: Int = -1,
//    val userId: Int = 0,
//    val userName: String? = null,
    val restricted: Boolean = false,
    val title: String? = null,
    val thumbnailUrl: String? = null,
    /** Page count of the work when queued; 0 for tasks queued before it was recorded. */
    val pages: Int = 0,
) {
    fun pString(prefix: String = "p") = if (part == -1) "" else "$prefix$part"

    /** The page as download history counts it: single-page works and ugoira frames are page 0. */
    val historyPart: Int get() = if (part < 0 || pages == 1) 0 else part

    /** The page as the file index stores it; ugoira frames (a page of a one-page work) are not pages and have none. */
    internal val picture: PictureName? get() = if (part >= 0 && pages == 1) null else PictureName(id, part.takeIf { it >= 0 })
}

fun Illust.toIllustD(
    part: Int? = null,
    pages: Int = meta.size,
) = IllustD(
    id = id,
    part = part ?: -1,
//            userName = name,
//            userId = user.id,
    restricted = restricted || isR18,
    title = title,
    thumbnailUrl = meta[part ?: 0].square_medium,
    pages = pages,
)

fun byteLimit(
    tags: List<String>,
    title: String,
    TagSeparator: String,
    blimit: Int,
): String {
    var result =
        tags
            .mapNotNull {
                if (!title.contains(it)
                    and
                    !tags.minusElement(it).any { ot -> ot.contains(it) }
                ) {
                    it
                } else {
                    null
                }
            }.joinToString(TagSeparator)
            .toLegal()
    var size = result.toByteArray().size
    while (size > blimit) {
        result = result.dropLast((size - blimit + 2) / 3)
        size = result.toByteArray().size
    }

    return result
}

object Works {
    fun parseSaveFormat(
        illust: Illust,
        part: Int? = null,
        saveformat: String = appSettings.saveFormat,
        TagSeparator: String = appSettings.tagSeparator,
    ): String {
        val url: String
        var filename =
            saveformat
                .replace("{illustid}", illust.id.toString())
                .replace("{userid}", illust.user.id.toString())
                .replace(
                    "{name}",
                    illust.user.name
                        .let { if (it.length > 8) it.substringBeforeLast("@") else it }
                        .toLegal(),
                ).replace("{account}", illust.user.account.toLegal())
                .replace("{R18}", if (illust.isR18) "R18" else "")
                .replace("{title}", illust.title.toLegal())
        // !illust.title.contains(it.name)
        // assert(part < illust.meta.size) "part $part while illust.meta.size ${illust.meta.size}"
        if (part != null && illust.meta.size > 1) {
            url = getQualityUrl(illust, part)
            filename =
                filename.replace(
                    "{part}",
                    if (illust.meta.size > 10) {
                        part.toString().padStart(2, '0')
                    } else {
                        part.toString()
                    },
                )
        } else {
            url = getQualityUrl(illust)
            filename =
                filename
                    .replace("_p{part}", "")
                    .replace("_{part}", "")
                    .replace("{part}", "")
        }
        val type =
            when {
                url.contains("png") -> ".png"
                url.contains("jpeg") -> ".jpeg"
                else -> ".jpg"
            }
        filename = filename.replace("{type}", type)
        if (saveformat.contains("{tagsm")) {
            filename =
                filename.replace(
                    "{tagsm}",
                    byteLimit(
                        illust.tags
                            .map { it.translated_name + "_" + it.name }
                            .distinct()
                            .sortedBy { it.length },
                        illust.title,
                        TagSeparator,
                        253 - filename.toByteArray().size,
                    ),
                )
        } else if (saveformat.contains("{tagso")) {
            filename =
                filename.replace(
                    "{tagso}",
                    byteLimit(
                        illust.tags
                            .map { it.name }
                            .distinct()
                            .sortedBy { it.length },
                        illust.title,
                        TagSeparator,
                        253 - filename.toByteArray().size,
                    ),
                )
        } else if (saveformat.contains("{tags")) {
            val tags =
                illust.tags
                    .map {
                        it.translated_name?.let { ot ->
                            if (ot.length < it.name.length * 2.5) ot else it.name
                        } ?: it.name
                    }.distinct()
                    .sortedBy { it.length }
            filename =
                filename.replace(
                    "{tags}",
                    byteLimit(tags, illust.title, TagSeparator, 253 - filename.toByteArray().size),
                )
        }
        return filename
    }

    /** Saves an already fetched image, such as a Glide cache file. */
    suspend fun imageDownloadWithFile(
        illust: Illust,
        file: File,
        part: Int?,
    ) {
        save(illust, downloadTarget(illust, parseSaveFormat(illust, part)), file, part)
        FeedbackKind.DownloadSaved.toast(R.string.savesuccess)
    }

    suspend fun saveProfileImage(
        url: String,
        name: String,
    ) {
        val requestManager = Glide.with(PxEZApp.instance)
        val request = requestManager.downloadOnly().load(url).submit()
        try {
            Storage.copyIn(request.get(), listOf(name))
            FeedbackKind.DownloadSaved.toast(R.string.saved)
        } finally {
            requestManager.clear(request)
        }
    }

    /** Saves a picture of [illust] and records it in history; [part] null saves the whole work, such as an ugoira GIF. */
    suspend fun save(
        illust: Illust,
        target: List<String>,
        src: File,
        part: Int? = null,
    ): Uri {
        val page = part?.takeIf { illust.meta.size > 1 }
        val saved = save(target, src, illust.restricted || illust.isR18, PictureName(illust.id, page))
        DownloadHistory.record(illust.id, page ?: 0, if (page == null) 1 else illust.meta.size)
        return saved
    }

    /** Saves a picture of [illust] only if [target] does not already exist; returns null without overwriting. */
    private suspend fun saveIfAbsent(
        illust: Illust,
        target: List<String>,
        src: File,
        part: Int? = null,
    ): Uri? {
        val page = part?.takeIf { illust.meta.size > 1 }
        val saved = saveIfAbsent(target, src, illust.restricted || illust.isR18, PictureName(illust.id, page)) ?: return null
        DownloadHistory.record(illust.id, page ?: 0, if (page == null) 1 else illust.meta.size)
        return saved
    }

    private suspend fun save(
        target: List<String>,
        src: File,
        restricted: Boolean,
        picture: PictureName?,
    ): Uri {
        val restrictedDir = restrictedDir(restricted)
        return withContext(Dispatchers.IO) { Storage.copyIn(src, target, picture = picture, restrictedDir = restrictedDir) }
    }

    private suspend fun saveIfAbsent(
        target: List<String>,
        src: File,
        restricted: Boolean,
        picture: PictureName?,
    ): Uri? {
        val restrictedDir = restrictedDir(restricted)
        return withContext(Dispatchers.IO) { Storage.copyInIfAbsent(src, target, picture = picture, restrictedDir = restrictedDir) }
    }

    private fun restrictedDir(restricted: Boolean): List<String>? =
        if (restricted && appSettings.restrictFolder) {
            Storage.relPath(appSettings.restrictFolderPath)
        } else {
            null
        }

    /** Commits a staged download, refusing to silently overwrite an existing file at the target path. */
    suspend fun commitDownload(model: DownloadModel): Uri? {
        val staged = File(model.path, model.fileName).canonicalFile
        val relative = staged.relativeTo(Storage.stagingRoot.canonicalFile)
        if (relative.path == ".." || relative.path.startsWith("../") || !staged.isFile) return null
        val illust = gson.decodeFromString<IllustD>(model.metaData)
        val saved = saveIfAbsent(Storage.relPath(relative.invariantSeparatorsPath), staged, illust.restricted, illust.picture)
        if (saved == null) {
            if (!staged.delete()) throw IOException("Cannot remove staged download: ${staged.name}")
            return null
        }
        // The staged file is the only copy that survives a crash until the page is in the database.
        DownloadHistory.recordAndFlush(illust.id, illust.historyPart, illust.pages)
        if (!staged.delete()) throw IOException("Cannot remove staged download: ${staged.name}")
        return saved
    }

    /** Downloads the whole work: every page, or for an ugoira its ZIP at the download quality. */
    internal suspend fun downloadWork(
        illust: Illust,
        showQueueReminder: Boolean = true,
    ): SkippedDownload? =
        if (illust.isUgoira) {
            ugoiraDownload(illust, showQueueReminder = showQueueReminder)
        } else {
            imageDownloadParts(illust, illust.meta.indices, showQueueReminder)
        }

    /**
     * Checks whether [file] is a structurally complete image matching the expected format of [expectedFilename],
     * preventing a JPEG preview, mismatched cache entry, or truncated header from being copied as a saved original.
     */
    internal fun isCompatibleImageFile(
        file: File,
        expectedFilename: String,
    ): Boolean {
        if (!file.isFile) return false
        val length = file.length()
        val expected = expectedFilename.substringAfterLast('.', "").lowercase()
        if (expected !in setOf("png", "jpg", "jpeg", "gif", "webp")) return false
        val header = ByteArray(16)
        val tailSize = minOf(length, 64L).toInt()
        if (tailSize < 14) return false
        val tail = ByteArray(tailSize)
        val headerRead =
            try {
                RandomAccessFile(file, "r").use { raf ->
                    val read = raf.read(header)
                    raf.seek(length - tailSize)
                    raf.readFully(tail)
                    read
                }
            } catch (_: IOException) {
                return false
            }
        if (headerRead < 12) return false
        return when (expected) {
            "png" -> isCompletePng(header, headerRead, tail, length)
            "jpg", "jpeg" -> isCompleteJpeg(header, tail, length)
            "gif" -> isCompleteGif(header, tail, length)
            "webp" -> isCompleteWebp(header, length)
            else -> false
        }
    }

    private fun isCompletePng(
        header: ByteArray,
        headerRead: Int,
        tail: ByteArray,
        length: Long,
    ): Boolean {
        if (length < 45L || headerRead < 16) return false
        val hasSignature =
            header[0] == 0x89.toByte() &&
                header[1] == 0x50.toByte() &&
                header[2] == 0x4E.toByte() &&
                header[3] == 0x47.toByte() &&
                header[4] == 0x0D.toByte() &&
                header[5] == 0x0A.toByte() &&
                header[6] == 0x1A.toByte() &&
                header[7] == 0x0A.toByte()
        val hasIhdr =
            header[12] == 0x49.toByte() &&
                header[13] == 0x48.toByte() &&
                header[14] == 0x44.toByte() &&
                header[15] == 0x52.toByte()
        if (!hasSignature || !hasIhdr) return false
        return containsBytes(
            tail,
            byteArrayOf(
                0x49.toByte(),
                0x45.toByte(),
                0x4E.toByte(),
                0x44.toByte(),
                0xAE.toByte(),
                0x42.toByte(),
                0x60.toByte(),
                0x82.toByte(),
            ),
        )
    }

    private fun isCompleteJpeg(
        header: ByteArray,
        tail: ByteArray,
        length: Long,
    ): Boolean {
        if (length < 16L) return false
        if (header[0] != 0xFF.toByte() || header[1] != 0xD8.toByte() || header[2] != 0xFF.toByte()) return false
        return containsBytes(tail, byteArrayOf(0xFF.toByte(), 0xD9.toByte()))
    }

    private fun isCompleteGif(
        header: ByteArray,
        tail: ByteArray,
        length: Long,
    ): Boolean {
        if (length < 14L) return false
        val validHeader =
            header[0] == 0x47.toByte() &&
                header[1] == 0x49.toByte() &&
                header[2] == 0x46.toByte() &&
                header[3] == 0x38.toByte() &&
                (header[4] == 0x37.toByte() || header[4] == 0x39.toByte()) &&
                header[5] == 0x61.toByte()
        if (!validHeader) return false
        var lastNonZero = tail.lastIndex
        while (lastNonZero >= 0 && tail[lastNonZero] == 0.toByte()) lastNonZero--
        return lastNonZero >= 0 && tail[lastNonZero] == 0x3B.toByte()
    }

    private fun isCompleteWebp(
        header: ByteArray,
        length: Long,
    ): Boolean {
        if (length < 20L) return false
        val validHeader =
            header[0] == 0x52.toByte() &&
                header[1] == 0x49.toByte() &&
                header[2] == 0x46.toByte() &&
                header[3] == 0x46.toByte() &&
                header[8] == 0x57.toByte() &&
                header[9] == 0x45.toByte() &&
                header[10] == 0x42.toByte() &&
                header[11] == 0x50.toByte()
        if (!validHeader) return false
        val chunkSize =
            (header[4].toLong() and 0xFFL) or
                ((header[5].toLong() and 0xFFL) shl 8) or
                ((header[6].toLong() and 0xFFL) shl 16) or
                ((header[7].toLong() and 0xFFL) shl 24)
        return chunkSize >= 12L && chunkSize + 8L <= length
    }

    private fun containsBytes(
        haystack: ByteArray,
        needle: ByteArray,
    ): Boolean {
        if (needle.size > haystack.size) return false
        outer@ for (i in 0..(haystack.size - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return true
        }
        return false
    }

    /**
     * Saves one page of [illust], reusing [cachedOriginal] only when the user selected original download quality
     * (`downloadQuality == 2`) and the file's actual image bytes match the target format, while applying the same
     * saved-file and download-history checks as [imageDownloadParts]. Otherwise delegates to [imageDownloadParts].
     */
    internal suspend fun imageDownloadPart(
        illust: Illust,
        part: Int,
        cachedOriginal: File? = null,
        showQueueReminder: Boolean = true,
        checkHistory: Boolean = true,
    ): SkippedDownload? {
        val page = if (illust.meta.size == 1) null else part
        val pageIndex = page ?: 0
        val filename = parseSaveFormat(illust, page)
        val canReuse =
            appSettings.downloadQuality == 2 &&
                cachedOriginal != null &&
                isCompatibleImageFile(cachedOriginal, filename)
        if (!canReuse) {
            return imageDownloadParts(illust, listOf(part), showQueueReminder, checkHistory)
        }
        if (checkHistory) DownloadHistory.awaitLoaded()
        return withContext(Dispatchers.IO) {
            val target = downloadTarget(illust, filename)
            if (isSaved(illust, pageIndex, target)) {
                FeedbackKind.DownloadSaved.toast(R.string.alreadysaved)
                return@withContext null
            }
            if (checkHistory && DownloadHistory.has(illust.id, pageIndex)) {
                return@withContext SkippedDownload(illust) { reminder ->
                    imageDownloadPart(illust, part, cachedOriginal, showQueueReminder = reminder, checkHistory = false)
                }
            }
            val saved = saveIfAbsent(illust, target, cachedOriginal, page)
            if (saved == null) {
                FeedbackKind.DownloadSaved.toast(R.string.alreadysaved)
                return@withContext null
            }
            FeedbackKind.DownloadSaved.toast(R.string.savesuccess)
            null
        }
    }

    /**
     * Queues pages that are neither saved under the download folder nor, with [checkHistory], in download history.
     * Returns the pages left out because of history, for the user to download anyway.
     */
    internal suspend fun imageDownloadParts(
        illust: Illust,
        parts: Iterable<Int>,
        showQueueReminder: Boolean = true,
        checkHistory: Boolean = true,
    ): SkippedDownload? {
        if (checkHistory) DownloadHistory.awaitLoaded()
        var queued = false
        val skipped = mutableListOf<Int>()
        for (part in parts) {
            when (enqueueImage(illust, part, checkHistory)) {
                PageRequest.QUEUED -> queued = true
                PageRequest.DOWNLOADED_BEFORE -> skipped += part
                PageRequest.SAVED -> {}
            }
        }
        if (queued && showQueueReminder) showDownloadStarted(illust)
        if (skipped.isEmpty()) return null
        return SkippedDownload(illust) { reminder -> imageDownloadParts(illust, skipped, reminder, checkHistory = false) }
    }

    /**
     * Queues one save of [illust], an ugoira, as a ZIP (or a GIF with [gif]) of [resolution]; the store's cached or
     * partial ZIP is reused. A saved file of the work is kept, unless it is a ZIP of a smaller source than a ZIP
     * [resolution], which the new one replaces in place. A ZIP download in history is left out with [checkHistory] and
     * returned for the user to download anyway; a GIF is a conversion the user asked for, so history does not hold it.
     */
    internal suspend fun ugoiraDownload(
        illust: Illust,
        resolution: UgoiraResolution = ugoiraDownloadResolution(appSettings.downloadQuality, illust.width, illust.height),
        gif: Boolean = false,
        showQueueReminder: Boolean = true,
        checkHistory: Boolean = !gif,
    ): SkippedDownload? =
        withContext(Dispatchers.IO) {
            if (checkHistory) DownloadHistory.awaitLoaded()
            val extension = if (gif) "gif" else "zip"
            var target = ugoiraTarget(illust, extension)
            val saved = savedUgoira(illust.id, extension, target)
            if (saved != null) {
                val savedSource = if (gif) null else UgoiraStore.savedSource(saved.first.uri)
                if (savedSource == null || savedSource >= resolution) {
                    FeedbackKind.DownloadSaved.show {
                        Toasty.show("${PxEZApp.instance.getString(R.string.alreadysaved)}:${saved.first.name}")
                    }
                    return@withContext null
                }
                target = saved.second
            } else if (checkHistory && DownloadHistory.has(illust.id, 0)) {
                return@withContext SkippedDownload(illust) { reminder ->
                    ugoiraDownload(illust, resolution, gif, reminder, checkHistory = false)
                }
            }
            val request =
                UgoiraSaveRequest(
                    id = illust.id,
                    resolution = resolution,
                    gif = gif,
                    target = target,
                    title = illust.title,
                    thumbnailUrl = illust.meta[0].square_medium,
                    restricted = illust.restricted || illust.isR18,
                    source = ugoiraSource(illust),
                    timeQueued = System.currentTimeMillis(),
                )
            if (!UgoiraDownloads.enqueue(request)) {
                Toasty.show(R.string.already_encoding)
            } else if (showQueueReminder) {
                showDownloadStarted(illust)
            }
            null
        }

    private fun showDownloadStarted(illust: Illust) =
        FeedbackKind.DownloadQueued.snackbar(PxEZApp.instance.getString(R.string.feedback_download_started, illust.title))

    /** Where [illust]'s ugoira ZIP or GIF is saved: the save format without its picture extension. */
    private fun ugoiraTarget(
        illust: Illust,
        extension: String,
    ) = ugoiraSource(illust).stem.let { it.dropLast(1) + "${it.last()}.$extension" }

    /** Where [illust]'s ugoira comes from and was saved before; see [UgoiraSource]. */
    internal fun ugoiraSource(illust: Illust) =
        UgoiraSource(
            firstFrameUrl = illust.meta[0].original,
            stem = downloadTarget(illust, parseSaveFormat(illust).substringBeforeLast(".")),
            width = illust.width,
            height = illust.height,
        )

    /**
     * A saved ugoira file and its path below the download folder: found by work ID once the folder scan has finished,
     * else at the exact [target].
     */
    private fun savedUgoira(
        id: Int,
        extension: String,
        target: List<String>,
    ): Pair<Entry, List<String>>? {
        if (!FileUtil.isIndexReady) return Storage.find(target)?.let { it to target }
        FileUtil.downloadedArchive(id, extension)?.let { uri ->
            val path = FileUtil.downloadedArchivePath(id, extension) ?: target
            return Storage.stat(uri)?.let { it to path }
        }
        return FileUtil.downloadedUri(target)?.let(Storage::stat)?.let { it to target }
    }

    /** Saves a finished ugoira [request] from [src] and records the work in history once, as its only page. */
    internal suspend fun saveUgoira(
        request: UgoiraSaveRequest,
        src: File,
    ): Uri {
        val saved = save(request.target, src, request.restricted, PictureName(request.id, null))
        DownloadHistory.recordAndFlush(request.id, 0, 1)
        return saved
    }

    /** Path segments, relative to the storage root, of [filename] (which may contain `/`). */
    fun downloadTarget(
        illust: Illust,
        filename: String,
    ): List<String> =
        Storage.relPath(
            if (appSettings.restrictFolder && (illust.restricted || illust.isR18)) appSettings.restrictFolderPath else "",
            when (appSettings.downloadFolderSplit) {
                DownloadFolderSplit.ARTIST -> "${illust.user.name.toLegal()}_${illust.user.id}"
                DownloadFolderSplit.ID_RANGE -> idRangeFolder(illust.id)
                else -> ""
            },
            filename,
        )

    /**
     * A saved still image of [part], found by work ID and page first, then by the current save format's path. Runs on
     * the main thread while binding pages, so it only reads the in-memory index and finds nothing until the scan ends.
     */
    fun downloadedUri(
        illust: Illust,
        part: Int,
    ): Uri? {
        val byName =
            if (illust.meta.size == 1) {
                FileUtil.downloadedUri(illust.id, null) ?: FileUtil.downloadedUri(illust.id, 0)
            } else {
                FileUtil.downloadedUri(illust.id, part)
            }
        val saved = byName ?: FileUtil.downloadedUri(downloadTarget(illust, parseSaveFormat(illust, part)))
        // The caller is about to read the file, so the background folder scan holds off.
        if (saved != null) Storage.noteForeground()
        return saved
    }

    private fun stagingDir(rel: List<String>) = rel.fold(Storage.stagingRoot, ::File)

    fun mirrorLink(url: String): String {
        val imageHost = AppSettings.DEFAULT_IMAGE_HOST
        if (!url.startsWith("https://$imageHost/")) return url
        val mirrorFormat = appSettings.imageMirrorFormat
        val mirrorHost = appSettings.imageMirrorHost
        if (mirrorFormat == AppSettings.DEFAULT_MIRROR_FORMAT) {
            return url.replace(imageHost, mirrorHost)
        }

        var params = url.substringAfterLast(imageHost)
        val pname = params.substringAfterLast('/')
        params = params.trimStart('/').substringBeforeLast('/')
        val illustid = pname.substringBeforeLast("_p").toIntOrNull()
        val part = pname.substringAfterLast("_p").substringBeforeLast(".").toIntOrNull()
        val type = "." + pname.substringAfterLast(".")
        return "https://" +
            mirrorFormat
                .replace("{host}", mirrorHost)
                .replace("{params}", params)
                .replace("{illustid}", illustid.toString())
                .replace("{part}", part.toString())
                .replace("{type}", type)
    }

    /**
     * Re-queues pages, or an ugoira's ZIP, of work [pid] from an imported download log; the log is an explicit request,
     * so history is not checked.
     */
    suspend fun imgD(
        pid: Int,
        parts: Collection<Int>,
    ) {
        val illust =
            RetrofitRepository
                .getInstance()
                .api
                .getIllust(pid)
                .illust
        if (illust.isUgoira) {
            ugoiraDownload(illust, checkHistory = false)
        } else {
            for (part in parts) enqueueImage(illust, part.coerceIn(0, illust.meta.lastIndex), checkHistory = false)
        }
    }

    internal suspend fun imgD(
        illust: Illust,
        part: Int,
    ) = imageDownloadParts(illust, listOf(part))

    private enum class PageRequest { QUEUED, SAVED, DOWNLOADED_BEFORE }

    private suspend fun enqueueImage(
        illust: Illust,
        part: Int,
        checkHistory: Boolean,
    ): PageRequest =
        withContext(Dispatchers.IO) {
            val page = if (illust.meta.size == 1) null else part
            val url = mirrorLink(getQualityUrl(illust, page ?: 0))
            val target = downloadTarget(illust, parseSaveFormat(illust, page))
            if (isSaved(illust, page ?: 0, target)) {
                FeedbackKind.DownloadSaved.toast(R.string.alreadysaved)
                return@withContext PageRequest.SAVED
            }
            if (checkHistory && DownloadHistory.has(illust.id, page ?: 0)) return@withContext PageRequest.DOWNLOADED_BEFORE
            KetchQueue.enqueue(
                url,
                stagingDir(target.dropLast(1)).path,
                target.last(),
                tag = illust.id.toString(),
                metaData = gson.encodeToString(illust.toIllustD(page)),
            )
            PageRequest.QUEUED
        }

    /**
     * Whether the download folder has [part]: an indexed file that still exists, or a file currently present at the
     * exact [target] (catching files added externally after the folder scan completed).
     */
    private fun isSaved(
        illust: Illust,
        part: Int,
        target: List<String>,
    ): Boolean {
        if (!FileUtil.isIndexReady) return Storage.find(target) != null
        val indexed = downloadedUri(illust, part)
        if (indexed != null && Storage.stat(indexed) != null) return true
        return Storage.find(target) != null
    }

    private fun getQualityUrl(
        illust: Illust,
        part: Int = 0,
    ): String {
        // TODO if need: val part = part.coerceAtMost(illust.meta_pages.size - 1)
        val urls = illust.meta[part]
        return qualityUrl(urls, appSettings.downloadQuality)
    }

    fun qualityUrl(
        urls: ImageUrlsX,
        quality: Int,
    ): String =
        when (quality) {
            0 -> urls.medium
            1 -> urls.large
            else -> urls.original // 2
        }

    fun needSmall(
        item: Illust,
        quality: Int,
    ) = (1.0 * item.height / item.width > 3) ||
        (1.0 * item.width / item.height > 4) ||
        (quality == 0 && item.height > 1800)
}
