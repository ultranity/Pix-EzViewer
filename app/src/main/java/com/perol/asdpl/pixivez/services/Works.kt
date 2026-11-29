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

package com.perol.asdpl.pixivez.services

import android.net.Uri
import com.bumptech.glide.Glide
import com.ketch.DownloadModel
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.ImageUrlsX
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.objects.ToastQ
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.IOException

fun String.toLegal(): String {
    return this.replace(Regex("[\\x00-\\x1f]"), "").replace("\t", "    ")
        .replace("/", "／").replace("\\", "＼").replace(":", "꞉")
        .replace("*", "∗").replace("?", "？").replace("|", "ǀ")
        .replace("\"", "\'\'").replace("<", "＜").replace(">", "＞")
}

@Serializable
class IllustD(
    val id: Int = 0,
    val part: Int = -1,
//    val userId: Int = 0,
//    val userName: String? = null,
    val restricted: Boolean = false,
    val title: String? = null
) {
    fun pString(prefix: String = "p") = if (part == -1) "" else "$prefix$part"
}

fun Illust.toIllustD(part: Int? = null) = IllustD(
    id = id,
    part = part ?: -1,
//            userName = name,
//            userId = user.id,
    restricted = restricted || isR18,
    title = title,
)
fun byteLimit(tags: List<String>, title: String, TagSeparator: String, blimit: Int): String {
    var result = tags.mapNotNull {
        if (!title.contains(it)
            and
            !tags.minusElement(it).any { ot -> ot.contains(it) }
        ) {
            it
        } else null
    }
        .joinToString(TagSeparator)
        .toLegal()
    var size = result.toByteArray().size
    while (size > blimit) {
        result = result.dropLast((size - blimit + 2) / 3)
        size = result.toByteArray().size
    }

    return result
}

object Works {

    private val pre by lazy { PxEZApp.instance.pre }
    private val ketch by lazy { PxEZApp.instance.ketch }

    fun parseSaveFormat(
        illust: Illust,
        part: Int? = null,
        saveformat: String = PxEZApp.saveformat,
        TagSeparator: String = PxEZApp.TagSeparator
    ): String {
        val url: String
        var filename = saveformat.replace("{illustid}", illust.id.toString())
            .replace("{userid}", illust.user.id.toString())
            .replace(
                "{name}",
                illust.user.name.let { if (it.length > 8) it.substringBeforeLast("@") else it }
                    .toLegal()
            )
            .replace("{account}", illust.user.account.toLegal())
            .replace("{R18}", if (illust.isR18) "R18" else "")
            .replace("{title}", illust.title.toLegal())
        // !illust.title.contains(it.name)
        //assert(part < illust.meta.size) "part $part while illust.meta.size ${illust.meta.size}"
        if (part != null && illust.meta.size > 1) {
            url = getQualityUrl(illust, part)
            filename = filename.replace(
                "{part}",
                if (illust.meta.size > 10) part.toString().padStart(2, '0')
                else part.toString()
            )
        } else {
            url = getQualityUrl(illust)
            filename = filename.replace("_p{part}", "")
                .replace("_{part}", "")
                .replace("{part}", "")
        }
        val type = when {
            url.contains("png") -> ".png"
            url.contains("jpeg") -> ".jpeg"
            else -> ".jpg"
        }
        filename = filename.replace("{type}", type)
        if (saveformat.contains("{tagsm")) {
            filename = filename.replace(
                "{tagsm}",
                byteLimit(
                    illust.tags.map { it.translated_name + "_" + it.name }
                    .distinct().sortedBy { it.length },
                    illust.title,
                    TagSeparator,
                    253 - filename.toByteArray().size
                )
            )
        } else if (saveformat.contains("{tagso")) {
            filename = filename.replace(
                "{tagso}",
                byteLimit(
                    illust.tags.map { it.name }.distinct().sortedBy { it.length },
                    illust.title,
                    TagSeparator,
                    253 - filename.toByteArray().size
                )
            )
        } else if (saveformat.contains("{tags")) {
            val tags = illust.tags.map {
                it.translated_name?.let { ot ->
                    if (ot.length < it.name.length * 2.5) ot else it.name
                } ?: it.name
            }.distinct().sortedBy { it.length }
            filename = filename.replace(
                "{tags}",
                byteLimit(tags, illust.title, TagSeparator, 253 - filename.toByteArray().size)
            )
        }
        return filename
    }

    /** Saves an already fetched image, such as a Glide cache file. */
    suspend fun imageDownloadWithFile(illust: Illust, file: File, part: Int?) {
        save(illust, downloadTarget(illust, parseSaveFormat(illust, part)), file)
        if (PxEZApp.ShowDownloadToast) ToastQ.post(R.string.savesuccess)
    }

    suspend fun saveProfileImage(url: String, name: String) {
        val requestManager = Glide.with(PxEZApp.instance)
        val request = requestManager.downloadOnly().load(url).submit()
        try {
            Storage.scan(Storage.copyIn(request.get(), listOf(name)))
            ToastQ.post(R.string.saved)
        } finally {
            requestManager.clear(request)
        }
    }

    suspend fun save(illust: Illust, target: List<String>, src: File): Uri =
        save(target, src, illust.restricted || illust.isR18, illust.id)

    private suspend fun save(target: List<String>, src: File, restricted: Boolean, pid: Int): Uri {
        val restrictedDir = if (restricted && PxEZApp.RestrictFolder) {
            Storage.relPath(PxEZApp.RestrictFolderPath)
        } else null
        return Storage.copyIn(src, target, pid = pid, restrictedDir = restrictedDir).also {
            if (!restricted) Storage.scan(it)
        }
    }

    /** Commits a staged download, which stays available for retry until the save succeeds. */
    suspend fun commitDownload(model: DownloadModel): Uri? {
        val staged = File(model.path, model.fileName).canonicalFile
        val relative = staged.relativeTo(Storage.stagingRoot.canonicalFile)
        if (relative.path == ".." || relative.path.startsWith("../") || !staged.isFile) return null
        val illust = gson.decodeFromString<IllustD>(model.metaData)
        val saved = save(Storage.relPath(relative.invariantSeparatorsPath), staged, illust.restricted, illust.id)
        if (!staged.delete()) throw IOException("Cannot remove staged download: ${staged.name}")
        return saved
    }

    suspend fun downloadAll(data: List<Illust>) {
        for (item in data) imageDownloadAll(item)
    }

    suspend fun imageDownloadAll(illust: Illust) = imageDownloadParts(illust, illust.meta.indices)

    suspend fun imageDownloadParts(illust: Illust, parts: Iterable<Int>) {
        if (PxEZApp.ShowDownloadToast) ToastQ.post(R.string.join_download_queue)
        for (part in parts) imgD(illust, part)
    }

    suspend fun ugoiraDownloadAll(ugoira: Illust) {
        val path = stagingDir(
            downloadTarget(ugoira, parseSaveFormat(ugoira).substringBeforeLast("."))
        ).path
        ugoira.meta.forEachIndexed { index, urls ->
            val url = mirrorLink(qualityUrl(urls, qualityDownload))
            ketch.downloadSync(
                url,
                path,
                url.substringAfterLast('/'),
                tag = ugoira.id.toString(),
                metaData = gson.encodeToString(ugoira.toIllustD(index))
            )
        }
    }

    /** Path segments, relative to the storage root, of [filename] (which may contain `/`). */
    fun downloadTarget(illust: Illust, filename: String): List<String> = Storage.relPath(
        if (PxEZApp.RestrictFolder && (illust.restricted || illust.isR18)) PxEZApp.RestrictFolderPath else "",
        if (pre.getBoolean("needcreatefold", false))
            "${illust.user.name.toLegal()}_${illust.user.id}" else "",
        filename
    )

    fun downloadedUri(illust: Illust, part: Int): Uri? =
        Storage.downloadedUri(downloadTarget(illust, parseSaveFormat(illust, part)))

    private fun stagingDir(rel: List<String>) = rel.fold(Storage.stagingRoot, ::File)

    var apiMirror = pre.getBoolean("enableMirror", false)
    private const val I_PXIMG_NET = "i.pximg.net"
    var mirrorURL = pre.getString("mirrorURL", I_PXIMG_NET)!!
    var mirrorFormat = pre.getString("mirrorFormat", "{host}/{params}")!!
    fun mirrorLink(url: String): String {
        if (!url.startsWith("https://$I_PXIMG_NET/")) return url
        if (mirrorFormat == "{host}/{params}") {
            return url.replace(I_PXIMG_NET, mirrorURL)
        }

        var params = url.substringAfterLast(I_PXIMG_NET)
        val pname = params.substringAfterLast('/')
        params = params.trimStart('/').substringBeforeLast('/')
        val illustid = pname.substringBeforeLast("_p").toIntOrNull()
        val part = pname.substringAfterLast("_p").substringBeforeLast(".").toIntOrNull()
        val type = "." + pname.substringAfterLast(".")
        return "https://" + mirrorFormat.replace("{host}", mirrorURL)
            .replace("{params}", params)
            .replace("{illustid}", illustid.toString())
            .replace("{part}", part.toString())
            .replace("{type}", type)
    }

    suspend fun imgD(pid: Int, part: Int) {
        val illust = RetrofitRepository.getInstance().api.getIllust(pid).illust
        imgD(illust, part.coerceAtLeast(0))
    }

    suspend fun imgD(illust: Illust, part: Int) = withContext(Dispatchers.IO) {
        val page = if (illust.meta.size == 1) null else part
        val url = mirrorLink(getQualityUrl(illust, page ?: 0))
        val target = downloadTarget(illust, parseSaveFormat(illust, page))
        if (Storage.find(target) != null) {
            ToastQ.post(R.string.alreadysaved)
            return@withContext
        }
        ketch.downloadSync(
            url,
            stagingDir(target.dropLast(1)).path,
            target.last(),
            tag = illust.id.toString(),
            metaData = gson.encodeToString(illust.toIllustD(page))
        )
        Unit
    }

    var qualityDownload: Int = pre.getString("qualityDownload", "2")!!.toInt()
    private fun getQualityUrl(illust: Illust, part: Int = 0): String {
        //TODO if need: val part = part.coerceAtMost(illust.meta_pages.size - 1)
        val urls = illust.meta[part]
        return qualityUrl(urls, qualityDownload)
    }

    fun qualityUrl(urls: ImageUrlsX, quality: Int): String = when (quality) {
        0 -> urls.medium
        1 -> urls.large
        else -> urls.original // 2
    }

    fun needSmall(item: Illust, quality: Int) = (1.0 * item.height / item.width > 3) ||
            (1.0 * item.width / item.height > 4) || (quality == 0 && item.height > 1800)

}
