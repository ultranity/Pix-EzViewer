package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Status
import kotlinx.serialization.Serializable
import java.io.File
import java.security.MessageDigest

/**
 * A Ketch download the app holds back: waiting for a download slot ([Status.QUEUED]), or paused or failed. Ketch may
 * have no row for it yet, or have one that this status shows over. [id] is the ID Ketch gives the same download, so the
 * row keeps its ID when Ketch takes it over.
 */
@Serializable
internal data class WaitingDownload(
    val id: Int,
    val url: String,
    val path: String,
    val fileName: String,
    val tag: String,
    val metaData: String,
    val headers: Map<String, String> = emptyMap(),
    /** When it was first queued, which is also its place in the queue. */
    val timeQueued: Long,
    val status: Status = Status.QUEUED,
    val failure: String = "",
    val lastModified: Long = System.currentTimeMillis(),
) {
    fun toModel() =
        DownloadModel(
            url = url,
            path = path,
            fileName = fileName,
            tag = tag,
            id = id,
            headers = HashMap(headers),
            timeQueued = timeQueued,
            status = status,
            total = 0,
            progress = 0,
            speedInBytePerMs = 0f,
            lastModified = lastModified,
            eTag = "",
            metaData = metaData,
            failureReason = failure,
        )

    companion object {
        /** A download Ketch does not have yet. */
        fun of(
            url: String,
            path: String,
            fileName: String,
            tag: String,
            metaData: String,
            headers: Map<String, String> = emptyMap(),
        ): WaitingDownload {
            val now = System.currentTimeMillis()
            return WaitingDownload(
                ketchDownloadId(url, path, fileName),
                url,
                path,
                fileName,
                tag,
                metaData,
                headers,
                now,
                lastModified = now,
            )
        }

        /** [task] as the queue shows it, keeping its ID and place in the queue. */
        fun of(task: DownloadModel) =
            WaitingDownload(task.id, task.url, task.path, task.fileName, task.tag, task.metaData, task.headers, task.timeQueued)
    }
}

/** When download [id] was first queued, for a download Ketch took over after it waited: Ketch keeps the time it took it. */
@Serializable
internal data class QueueTime(
    val id: Int,
    val time: Long,
)

/**
 * The ID Ketch gives a download of [url] to [fileName] in [path], worked out the same way (Ketch keeps it internal) so
 * a download has its ID before Ketch has it. Ketch compares the signed byte, so negative bytes get a leading zero too.
 */
internal fun ketchDownloadId(
    url: String,
    path: String,
    fileName: String,
): Int {
    val hash = MessageDigest.getInstance("MD5").digest("$url${File.separator}$path${File.separator}$fileName".toByteArray())
    val hex = StringBuilder(hash.size * 2)
    for (byte in hash) {
        if (byte < 0x10) hex.append('0')
        hex.append(Integer.toHexString(byte.toInt()))
    }
    return hex.toString().hashCode()
}

/**
 * Ketch's [rows] as the queue shows them: each with the time it was first queued, from [queueTimes] when Ketch took it
 * over later. A held-back download shows its status and queue time over Ketch's row, except a paused one over a row
 * that finished just as it was paused; held-back downloads Ketch has no row for are added.
 */
internal fun withWaiting(
    rows: List<DownloadModel>,
    waiting: List<WaitingDownload>,
    queueTimes: Map<Int, Long> = emptyMap(),
): List<DownloadModel> {
    if (waiting.isEmpty() && queueTimes.isEmpty()) return rows
    val byId = waiting.associateBy { it.id }
    val shown = HashSet<Int>()
    val merged =
        rows.map { row ->
            val timed = queueTimes[row.id]?.let { row.copy(timeQueued = it) } ?: row
            val held = byId[row.id] ?: return@map timed
            shown += row.id
            if (row.status == Status.SUCCESS && held.status != Status.QUEUED) {
                timed
            } else {
                timed.copy(
                    timeQueued = held.timeQueued,
                    status = held.status,
                    lastModified = held.lastModified,
                    failureReason = held.failure,
                )
            }
        }
    return merged + waiting.filter { it.id !in shown }.map(WaitingDownload::toModel)
}

/** Statuses of a task that stopped before it finished. */
internal val STOPPED_STATUSES = setOf(Status.PAUSED, Status.FAILED)

/** What to do with the last run's downloads at startup. */
internal data class RestorePlan(
    /** Tasks whose work WorkManager still runs: they take their slots at once, and Ketch keeps running them. */
    val hold: List<DownloadModel>,
    /** The held-back downloads to keep. */
    val waiting: List<WaitingDownload>,
    /** Downloads to queue for a slot, once the staging folder is clean. */
    val queue: List<WaitingDownload>,
)

/**
 * Plans the startup from Ketch's staged [rows], the held-back downloads [saved] last run, the IDs whose work
 * WorkManager still runs, and the [queueTimes] of rows Ketch took over. A held-back download keeps its status: queued
 * ones queue again, paused and failed ones only with [resumeStopped], like Ketch's paused and failed rows. A row that says
 * it is active while its work is gone stopped with the last run without recording it, so it queues again. A finished row
 * queued again is queued as it is: Ketch starts it over when it gets it.
 */
internal fun planRestore(
    rows: List<DownloadModel>,
    saved: List<WaitingDownload>,
    running: Set<Int>,
    queueTimes: Map<Int, Long>,
    resumeStopped: Boolean,
): RestorePlan {
    val rowsById = rows.associateBy { it.id }
    val hold = rows.filter { it.id in running }
    val waiting = mutableListOf<WaitingDownload>()
    val queue = mutableListOf<WaitingDownload>()
    for (download in saved) {
        val row = rowsById[download.id]
        // Ketch took it just before the app stopped, or it finished as it was paused.
        if (download.id in running || (row?.status == Status.SUCCESS && download.status != Status.QUEUED)) continue
        waiting += download
        if (download.status == Status.QUEUED || resumeStopped) queue += download
    }
    val held = saved.mapTo(HashSet()) { it.id }
    for (row in rows) {
        if (row.id in held || row.id in running) continue
        if (row.status.isActive || (resumeStopped && row.status in STOPPED_STATUSES)) {
            queue += WaitingDownload.of(row).copy(timeQueued = queueTimes[row.id] ?: row.timeQueued)
        }
    }
    return RestorePlan(hold, waiting, queue.sortedBy { it.timeQueued })
}
