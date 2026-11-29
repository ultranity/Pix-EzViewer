package com.perol.asdpl.pixivez.feature.download

import androidx.core.net.toUri
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.storage.Storage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File

/** Statuses of a task that waits or runs. */
internal val ACTIVE_STATUSES = setOf(Status.QUEUED, Status.STARTED, Status.PROGRESS)

internal val Status.isActive: Boolean get() = this in ACTIVE_STATUSES

/** One source of download queue rows: Ketch's tasks or the ugoira saves. */
internal interface DownloadQueue {
    val tasks: Flow<List<DownloadModel>>

    suspend fun all(): List<DownloadModel>

    fun owns(task: DownloadModel): Boolean

    suspend fun pause(task: DownloadModel)

    suspend fun resume(task: DownloadModel)

    suspend fun retry(task: DownloadModel)

    suspend fun remove(task: DownloadModel)

    suspend fun downloadAgain(task: DownloadModel)

    /** Finished rows whose file is saved, which "remove finished" clears. */
    suspend fun finished(): List<DownloadModel>

    /** Where [task] is saved, for its details: the download folder's display path and the folder below it. */
    fun folder(task: DownloadModel): String

    /** The host [task] downloads from, when it says something about the task. */
    fun host(task: DownloadModel): String? = task.url.toUri().host
}

/** Ketch's tasks, staged under [Storage.stagingRoot] and committed by [PxEZApp]. */
private object KetchQueue : DownloadQueue {
    private val app get() = PxEZApp.instance

    override val tasks get() = app.ketch.observeDownloads()

    override suspend fun all() = app.ketch.getAllDownloads()

    override fun owns(task: DownloadModel) = true

    override suspend fun pause(task: DownloadModel) = app.ketch.pauseX(task.id)

    override suspend fun resume(task: DownloadModel) = app.resumeDownload(task)

    override suspend fun retry(task: DownloadModel) = app.retryDownload(task)

    override suspend fun remove(task: DownloadModel) = app.clearDownload(task)

    override suspend fun downloadAgain(task: DownloadModel) = app.downloadAgain(task)

    override suspend fun finished() = app.committedDownloadRecords()

    override fun folder(task: DownloadModel): String {
        if (!isInDownloadStaging(Storage.stagingRoot, task.path, task.fileName)) return task.path
        val below = File(task.path).relativeTo(Storage.stagingRoot).invariantSeparatorsPath
        return listOfNotNull(Storage.displayPath, below.takeIf(String::isNotEmpty)).joinToString("/")
    }
}

/**
 * The download queue as the download manager, notification, work download states, list undo and log export see it:
 * the ugoira saves next to Ketch's tasks, in the order they were queued. Each row goes to the queue that owns it.
 */
internal object DownloadQueues : DownloadQueue {
    private val queues: List<DownloadQueue> = listOf(UgoiraDownloads, KetchQueue)

    override val tasks: Flow<List<DownloadModel>>
        get() =
            combine(queues.map { it.tasks }) { lists ->
                lists.reduce { all, rows -> all + rows }.sortedBy { it.timeQueued }
            }

    override suspend fun all() = queues.flatMap { it.all() }.sortedBy { it.timeQueued }

    suspend fun byTag(tag: String) = all().filter { it.tag == tag }

    suspend fun byId(id: Int) = all().firstOrNull { it.id == id }

    private fun owner(task: DownloadModel) = queues.first { it.owns(task) }

    override fun owns(task: DownloadModel) = true

    override suspend fun pause(task: DownloadModel) = owner(task).pause(task)

    override suspend fun resume(task: DownloadModel) = owner(task).resume(task)

    override suspend fun retry(task: DownloadModel) = owner(task).retry(task)

    override suspend fun remove(task: DownloadModel) = owner(task).remove(task)

    override suspend fun downloadAgain(task: DownloadModel) = owner(task).downloadAgain(task)

    override suspend fun finished() = queues.flatMap { it.finished() }

    override fun folder(task: DownloadModel) = owner(task).folder(task)

    override fun host(task: DownloadModel) = owner(task).host(task)

    suspend fun removeAll() {
        for (task in all()) remove(task)
    }
}
