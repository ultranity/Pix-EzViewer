package com.perol.asdpl.pixivez.feature.download

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.lifecycleScope
import com.ketch.DownloadModel
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.IOException

internal enum class DownloadLogFormat(
    @param:StringRes val label: Int,
) {
    URL(R.string.download_log_url),
    FILE(R.string.download_log_filename),
    INFO(R.string.download_log_full_info),
}

@Serializable
internal data class DownloadLogRecord(
    val url: String,
    val path: String,
    val fileName: String,
    val tag: String,
    val headers: HashMap<String, String>,
    val metaData: String,
)

internal fun DownloadModel.toLogJson() =
    buildJsonObject {
        put("url", url)
        put("path", path)
        put("fileName", fileName)
        put("tag", tag)
        put("id", id)
        put("headers", buildJsonObject { headers.forEach { (name, value) -> put(name, value) } })
        put("timeQueued", timeQueued)
        put("status", status.name)
        put("total", total)
        put("progress", progress)
        put("speedInBytePerMs", speedInBytePerMs)
        put("lastModified", lastModified)
        put("eTag", eTag)
        put("metaData", metaData)
        put("failureReason", failureReason)
    }

internal fun DownloadManagerActivity.writeDownloadLog(
    uri: Uri,
    format: DownloadLogFormat,
) {
    lifecycleScope.launch {
        try {
            withContext(Dispatchers.IO) {
                val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output stream")
                stream.bufferedWriter().use { writer ->
                    DownloadQueues.all().forEach { record ->
                        when (format) {
                            DownloadLogFormat.URL -> {
                                writer.appendLine(record.fileName)
                                writer.appendLine(record.url)
                                writer.appendLine(record.metaData)
                            }
                            DownloadLogFormat.FILE -> writer.appendLine(record.url.substringAfterLast('/'))
                            DownloadLogFormat.INFO -> writer.appendLine(record.toLogJson().toString())
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            showDownloadLogError(R.string.download_export_failed, e)
        } catch (e: SecurityException) {
            showDownloadLogError(R.string.download_export_failed, e)
        }
    }
}

internal fun DownloadManagerActivity.readDownloadLog(
    uri: Uri,
    format: DownloadLogFormat,
) {
    lifecycleScope.launch {
        val import =
            try {
                withContext(Dispatchers.IO) {
                    val stream = contentResolver.openInputStream(uri) ?: throw IOException("No input stream")
                    val lines = stream.bufferedReader().use { it.readLines() }
                    prepareDownloadImport(lines, format)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                showDownloadLogError(R.string.download_import_failed, e)
                return@launch
            } catch (e: SecurityException) {
                showDownloadLogError(R.string.download_import_failed, e)
                return@launch
            } catch (e: IllegalArgumentException) {
                showDownloadLogError(R.string.download_import_failed, e)
                return@launch
            }
        withDownloadRoot(import)
    }
}

private fun prepareDownloadImport(
    lines: List<String>,
    format: DownloadLogFormat,
): suspend () -> Unit {
    val app = PxEZApp.instance
    return when (format) {
        DownloadLogFormat.URL -> {
            val records = parseUrlDownloadLog(lines)
            val (ugoira, files) = records.partition { isUgoiraSaveUrl(it.url) }
            suspend {
                importWorks(ugoira.map { it.workId to null })
                files.forEach { app.enqueueRecorded(it.url, it.fileName, it.workId.toString(), it.metadata) }
            }
        }
        // One request per work, however many pages or old ugoira frames the log lists.
        DownloadLogFormat.FILE -> {
            val files = lines.mapNotNull(PictureNames::parse)
            suspend { importWorks(files.map { it.pid to it.part }) }
        }
        DownloadLogFormat.INFO -> {
            val records = lines.map { gson.decodeFromString<DownloadLogRecord>(it) }
            val (ugoira, files) = records.partition { isUgoiraSaveUrl(it.url) }
            suspend {
                importWorks(ugoira.mapNotNull { record -> record.tag.toIntOrNull()?.let { it to null } })
                files.forEach { app.enqueueRecorded(it.url, it.fileName, it.tag, it.metaData, it.headers, it.path) }
            }
        }
    }
}

/** Queues logged pages, fetching each work once. */
private suspend fun importWorks(pages: List<Pair<Int, Int?>>) {
    for ((pid, parts) in groupLoggedPages(pages)) Works.imgD(pid, parts)
}

/** Logged (work, page) pairs by work; a missing page is the first page, or an ugoira's ZIP, as old frame names give. */
internal fun groupLoggedPages(pages: List<Pair<Int, Int?>>): Map<Int, List<Int>> =
    pages.groupBy({ it.first }, { it.second ?: 0 }).mapValues { it.value.distinct() }

internal data class UrlDownloadRecord(
    val fileName: String,
    val url: String,
    val metadata: String,
    val workId: Int,
)

internal fun parseUrlDownloadLog(lines: List<String>): List<UrlDownloadRecord> {
    require(lines.size % 3 == 0) { "Expected filename, URL, and metadata for each download" }
    return lines.chunked(3).map { (fileName, url, metadata) ->
        UrlDownloadRecord(fileName, url, metadata, gson.decodeFromString<IllustD>(metadata).id)
    }
}

private fun DownloadManagerActivity.showDownloadLogError(
    @StringRes title: Int,
    error: Exception,
) {
    MaterialDialogs(this).show {
        setTitle(title)
        setMessage(error.localizedMessage)
        confirmButton()
    }
}
