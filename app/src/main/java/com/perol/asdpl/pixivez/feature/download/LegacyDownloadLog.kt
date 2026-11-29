package com.perol.asdpl.pixivez.feature.download

import org.roaringbitmap.RoaringBitmap
import timber.log.Timber
import java.io.DataInputStream
import java.io.InputStream

/**
 * Name of the download record older versions kept in the download folder root: a serialized RoaringBitmap of the IDs
 * of every downloaded work.
 */
internal const val LEGACY_DOWNLOAD_LOG = "roaringbit.data"

/** Every work in an old download record, as downloaded in full with an unknown page count; empty if unreadable. */
internal fun readLegacyDownloadLog(input: InputStream): List<HistoryRecord> =
    try {
        val ids = RoaringBitmap().apply { deserialize(DataInputStream(input.buffered())) }
        ArrayList<HistoryRecord>(ids.cardinality).apply {
            ids.forEach { id: Int -> if (id > 0) add(HistoryRecord.wholeWork(id)) }
        }
    } catch (e: Exception) {
        Timber.tag("DownloadHistory").w(e, "Skipping unreadable %s", LEGACY_DOWNLOAD_LOG)
        emptyList()
    }
