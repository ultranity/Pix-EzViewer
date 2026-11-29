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
import com.perol.asdpl.pixivez.data.storage.Entry
import com.perol.asdpl.pixivez.data.storage.SavedFile
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.data.storage.isSavedPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class FileInfo(
    entry: Entry,
) {
    var uri: Uri = entry.uri
    var name: String = entry.name
    val isDirectory: Boolean = entry.isDirectory
    val size: String = if (entry.isDirectory) "" else FileUtil.getSize(entry.size.toFloat())
    val time: String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(entry.lastModified))

    fun isPic() = listOf("jpg", "jpeg", "png", "gif").contains(ext.lowercase(Locale.ROOT))

    val ext get() = name.substringAfterLast('.', "")
    val pid: Int? get() = PictureNames.parse(name)?.pid
    val part: String get() = PictureNames.parse(name)?.part?.toString() ?: ""
}

object FileUtil {
    private val index by lazy {
        DownloadIndex(File(PxEZApp.instance.noBackupFilesDir, "download-index.bin"))
    }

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

    internal fun recordSavedFile(
        path: List<String>,
        uri: Uri,
        picture: PictureName?,
    ) = index.record(path.joinToString("/"), uri.toString(), picture)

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

    /** A saved still image of page [part] of [pid]; [part] null finds single-page names without a page number. */
    fun downloadedUri(
        pid: Int,
        part: Int?,
    ): Uri? = index.uri(pid, part)?.let(Uri::parse)

    fun loadIndex(root: Uri?) = index.load(root?.toString())

    fun clearMemory() = index.clearMemory()

    /**
     * Rebuilds the file index. Every picture found in the download folder also counts as downloaded in history, as
     * does every work in an old [LEGACY_DOWNLOAD_LOG] at its root.
     */
    internal fun rebuildIndex(
        scanned: List<SavedFile>,
        root: Uri,
        legacyLog: Uri?,
    ) {
        index.rebuild(
            scanned.map { IndexRecord(it.path.joinToString("/"), it.uri.toString(), it.picture) },
            root.toString(),
        )
        // Only names parsed in this scan count; names kept from earlier saves were recorded when saved.
        DownloadHistory.merge(scanned.mapNotNull { it.picture?.toHistoryRecord() } + legacyRecords(legacyLog))
    }

    fun hasIndexedRoot(root: Uri) = index.hasRoot(root.toString())

    /** Adds every picture below the picked folder [treeUri] to history and returns how many works are new. */
    suspend fun importHistory(treeUri: Uri): Int =
        withContext(Dispatchers.IO) {
            val records = ArrayList<HistoryRecord>()
            var legacyLog: Uri? = null
            Storage.walkTree(treeUri) { path, entry ->
                if (path == listOf(LEGACY_DOWNLOAD_LOG)) legacyLog = entry.uri
                if (isSavedPicture(entry.name)) PictureNames.parse(entry.name)?.toHistoryRecord()?.let(records::add)
            }
            records += legacyRecords(legacyLog)
            DownloadHistory.awaitLoaded()
            DownloadHistory.merge(records)
        }

    private fun legacyRecords(log: Uri?): List<HistoryRecord> =
        log?.let {
            try {
                Storage.openInput(it).use(::readLegacyDownloadLog)
            } catch (e: Exception) {
                Timber.tag("DownloadHistory").w(e, "Cannot open %s", LEGACY_DOWNLOAD_LOG)
                emptyList()
            }
        } ?: emptyList()
}

/**
 * A picture found by file name, as download history evidence. Names recognised only by the heuristic are not evidence,
 * and a name without a page is a single-page work.
 */
internal fun PictureName.toHistoryRecord(): HistoryRecord? =
    when {
        guessed -> null
        part == null -> HistoryRecord(pid, 1, null)
        else -> HistoryRecord.page(pid, part, 0)
    }
