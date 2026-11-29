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
import android.provider.DocumentsContract
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Entry
import com.perol.asdpl.pixivez.data.storage.SavedFile
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.data.storage.isSavedPicture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val viewableExtensions = setOf("jpg", "jpeg", "png", "gif")

/** Pictures the file manager shows. */
internal fun isViewablePicture(name: String) = name.substringAfterLast('.', "").lowercase(Locale.ROOT) in viewableExtensions

class FileInfo(
    entry: Entry,
) {
    var uri: Uri = entry.uri
    var name: String = entry.name
    val isDirectory: Boolean = entry.isDirectory

    // Negative size and time mean unknown: rows shown from the file index before the folder listing arrives.
    val size: String = if (entry.isDirectory || entry.size < 0) "" else FileUtil.getSize(entry.size.toFloat())
    val time: String =
        if (entry.lastModified <
            0
        ) {
            ""
        } else {
            SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date(entry.lastModified))
        }
    val document: String get() = DocumentsContract.getDocumentId(uri)

    fun isPic() = isViewablePicture(name)

    val ext get() = name.substringAfterLast('.', "")
    val pid: Int? get() = PictureNames.parse(name)?.pid
    val part: String get() = PictureNames.parse(name)?.part?.toString() ?: ""
}

object FileUtil {
    private val index = DownloadIndex()

    internal val fileOrder = folderOrder<FileInfo>({ it.name }, { it.isDirectory })

    fun listDir(dir: Uri): List<FileInfo> =
        Storage
            .list(dir)
            .filterNot { it.name.startsWith(".") }
            .map(::FileInfo)
            .filter { it.isDirectory || it.isPic() }
            .sortedWith(fileOrder)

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
    ) = index.record(path.joinToString("/"), DocumentsContract.getDocumentId(uri), picture)

    fun renameSavedUri(
        oldUri: Uri,
        name: String,
        newUri: Uri,
    ) = index.rename(DocumentsContract.getDocumentId(oldUri), name, DocumentsContract.getDocumentId(newUri))

    fun renameSavedFile(
        from: List<String>,
        to: List<String>,
        uri: Uri,
    ) = index.move(from.joinToString("/"), to.joinToString("/"), DocumentsContract.getDocumentId(uri))

    /** Whether the background scan of the download folder has finished; before that, lookups find nothing. */
    val isIndexReady: Boolean get() = index.ready

    fun downloadedUri(target: List<String>): Uri? = index.document(target.joinToString("/"))?.let(::documentUri)

    /** A saved still image of page [part] of [pid]; [part] null finds single-page names without a page number. */
    fun downloadedUri(
        pid: Int,
        part: Int?,
    ): Uri? = index.document(pid, part)?.let(::documentUri)

    /** A saved ugoira ZIP or GIF of [pid], by [extension]; found by work ID, whatever the file is named now. */
    fun downloadedArchive(
        pid: Int,
        extension: String,
    ): Uri? = index.archive(pid, extension)?.let(::documentUri)

    /** Folders below the download folder with old one-by-one frame files of ugoira [pid]. */
    fun ugoiraFrameFolders(pid: Int): Set<String> = index.ugoiraFrameFolders(pid)

    /** Files directly in [folder] (a path below the download folder) by name, or null before the scan ends. */
    fun filesInFolder(folder: String): Map<String, Uri>? {
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        return index
            .filesIn(folder)
            ?.filter { it.path.removePrefix(prefix).let { name -> '/' !in name } }
            ?.mapNotNull { record ->
                documentUri(record.document)?.let { record.path.substringAfterLast('/') to it }
            }?.toMap()
    }

    /** Where below the download folder [downloadedArchive] is. */
    fun downloadedArchivePath(
        pid: Int,
        extension: String,
    ): List<String>? = index.archivePath(pid, extension)?.split('/')

    private fun documentUri(document: String): Uri? = Storage.root.value?.let { Storage.documentUri(it, document) }

    /** Files directly in the download folder, as the last scan and later saves found them. */
    internal fun rootFiles(): List<IndexRecord> = index.rootFiles()

    /** Changes with every change to the file index. */
    internal val indexVersion get() = index.version

    /** What the file index knows about [folder] (a path below the download root), or null before the scan ends. */
    internal fun indexedFolder(folder: List<String>): List<FolderItem>? {
        val path = folder.joinToString("/")
        return index.filesIn(path)?.let { folderItems(it, path) }
    }

    /** Empties the index for [root] and returns the generation its scan publishes with. */
    internal fun resetIndex(root: Uri?): Int = index.reset(root?.toString())

    fun hasIndexedRoot(root: Uri) = index.hasRoot(root.toString())

    /**
     * Publishes a finished scan. Every picture found also counts as downloaded in history, as does every work in an
     * old [LEGACY_DOWNLOAD_LOG] at the root, which is read again only when its size or modification time changed.
     */
    internal suspend fun publishScan(
        generation: Int,
        scanned: List<SavedFile>,
        legacyLog: Entry?,
    ) {
        if (!index.publish(generation, scanned.map { IndexRecord(it.path.joinToString("/"), it.document, it.picture) })) return
        val stamp = legacyLog?.let { "${it.size}:${it.lastModified}" }
        val readLegacy = stamp != null && stamp != appSettings.legacyDownloadLogStamp
        val legacy = if (readLegacy) legacyRecords(legacyLog!!.uri) else emptyList()
        DownloadHistory.awaitLoaded()
        // Waits for the rows so the record is not skipped next time when the process dies before they are written.
        DownloadHistory.mergeAndFlush(scanned.mapNotNull { it.picture?.toHistoryRecord() } + legacy)
        if (readLegacy) appSettings.legacyDownloadLogStamp = stamp
    }

    /** Adds every picture below the picked folder [treeUri] to history and returns how many works are new. */
    suspend fun importHistory(treeUri: Uri): Int =
        withContext(Dispatchers.IO) {
            val parser = PictureNames.current()
            val records = ArrayList<HistoryRecord>()
            var legacyLog: String? = null
            Storage.walkTree(treeUri) { path, document, name ->
                if (path.size == 1 && name == LEGACY_DOWNLOAD_LOG) legacyLog = document
                if (isSavedPicture(name)) parser.parse(name)?.toHistoryRecord()?.let(records::add)
            }
            legacyLog?.let { records += legacyRecords(Storage.documentUri(treeUri, it)) }
            DownloadHistory.awaitLoaded()
            DownloadHistory.mergeAndFlush(records)
        }

    private fun legacyRecords(log: Uri): List<HistoryRecord> =
        try {
            Storage.openInput(log).use(::readLegacyDownloadLog)
        } catch (e: Exception) {
            Timber.tag("DownloadHistory").w(e, "Cannot open %s", LEGACY_DOWNLOAD_LOG)
            emptyList()
        }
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
