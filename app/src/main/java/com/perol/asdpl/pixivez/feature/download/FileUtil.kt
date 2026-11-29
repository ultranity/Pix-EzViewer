/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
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
 */
package com.perol.asdpl.pixivez.feature.download

import android.net.Uri
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.storage.Entry
import com.perol.asdpl.pixivez.data.storage.SavedFile
import com.perol.asdpl.pixivez.data.storage.Storage
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class PictureName(
    val pid: Int,
    val part: Int?,
)

private val illustrationId = Regex("""(?<![0-9])[0-9]{7,9}(?![0-9])""")
private val pageNumber = Regex("""_p?([0-9]+)$""")

internal fun parsePictureName(name: String): PictureName? {
    val pid = illustrationId.find(name)?.value?.toIntOrNull() ?: return null
    val fileStem = name.substringBeforeLast('.')
    val part =
        pageNumber
            .find(fileStem)
            ?.groupValues
            ?.get(1)
            ?.toIntOrNull()
    return PictureName(pid, part)
}

class FileInfo(
    entry: Entry,
) {
    var uri: Uri = entry.uri
    var name: String = entry.name
    val isDirectory: Boolean = entry.isDirectory
    val size: String = if (entry.isDirectory) "" else FileUtil.getSize(entry.size.toFloat())
    val time: String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(entry.lastModified))
    var target: String? = null

    fun isPic() = listOf("jpg", "jpeg", "png", "gif").contains(ext.lowercase(Locale.ROOT))

    val ext get() = name.substringAfterLast('.', "")
    val pid: Int? get() = parsePictureName(name)?.pid
    val part: String get() = parsePictureName(name)?.part?.toString() ?: ""
}

object FileUtil {
    private val index by lazy {
        DownloadIndex(File(PxEZApp.instance.noBackupFilesDir, "download-index.bin"))
    }
    internal val downloadedIllustIds get() = index.downloadedIds
    val downloadCount: Int get() = index.pidCount

    fun listDir(dir: Uri): List<FileInfo> {
        val (dirs, files) =
            Storage
                .list(dir)
                .filterNot { it.name.startsWith(".") }
                .map(::FileInfo)
                .filter { it.isDirectory || it.isPic() }
                .partition { it.isDirectory }
        return dirs + files
    }

    fun getSize(length: Float): String {
        val kb: Long = 1024
        val mb = 1024 * kb
        val gb = 1024 * mb
        return if (length < kb) {
            String.format("%dB", length.toInt())
        } else if (length < mb) {
            String.format("%.2fKB", length / kb)
        } else if (length < gb) {
            String.format("%.2fMB", length / mb)
        } else {
            String.format("%.2fGB", length / gb)
        }
    }

    fun recordSavedFile(
        path: List<String>,
        uri: Uri,
        pid: Int?,
    ) = index.record(path.joinToString("/"), uri.toString(), pid)

    fun renameSavedUri(
        oldUri: Uri,
        name: String,
        newUri: Uri,
    ) = index.rename(oldUri.toString(), name, newUri.toString())

    fun renameSavedFile(
        from: List<String>,
        to: List<String>,
        uri: Uri,
    ) = index.renameByPath(from.joinToString("/"), to.joinToString("/"), uri.toString())

    fun downloadedUri(target: List<String>): Uri? = index.uri(target.joinToString("/"))?.let(Uri::parse)

    fun loadIndex(root: Uri?) = index.load(root?.toString())

    fun clearMemory() = index.clearMemory()

    internal fun rebuildIndex(
        scanned: List<SavedFile>,
        root: Uri,
    ) = index.rebuild(
        scanned.map { IndexRecord(it.path.joinToString("/"), it.uri.toString(), it.pid) },
        root.toString(),
    )

    fun hasIndexedRoot(root: Uri) = index.hasRoot(root.toString())

    fun isDownloaded(illust: Illust): Boolean = index.contains(illust.id)
}
