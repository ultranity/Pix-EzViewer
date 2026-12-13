package com.perol.asdpl.pixivez.feature.download

import androidx.concurrent.futures.await
import androidx.work.WorkManager
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

internal fun DownloadModel.isStaged(): Boolean = isInDownloadStaging(Storage.stagingRoot, path, fileName)

internal fun DownloadModel.withSaveConflict(
    conflicts: Set<Int>,
    reason: String,
): DownloadModel = if (status == Status.SUCCESS && id in conflicts) copy(status = Status.FAILED, failureReason = reason) else this

/**
 * Ketch's tasks, staged under [Storage.stagingRoot] and committed by [PxEZApp]. A download reaches Ketch only when it
 * gets one of the app's [DownloadSlots]; until then it waits here as a [WaitingDownload], kept in a file across
 * restarts and shown in the queue as queued. A task keeps its slot while its WorkManager work runs. Whether Ketch runs a
 * download is decided by this process holding a job for it, not by Ketch's row: the row's status is written by Ketch's
 * worker, which never happens when the work stops before it runs.
 */
internal object KetchQueue : DownloadQueue {
    private const val TAG = "KetchQueue"

    /** Longer than a download read's timeout plus Ketch's progress interval. */
    private const val WORKER_STOP_TIMEOUT_MS = 30_000L

    /** Statuses Ketch's worker writes once it transfers; it always writes another when it stops normally. */
    private val TRANSFERRING = setOf(Status.STARTED, Status.PROGRESS)

    private val app get() = PxEZApp.instance
    private val workManager get() = WorkManager.getInstance(app)
    private val waiting = MutableStateFlow<List<WaitingDownload>>(emptyList())
    private val queueTimes = MutableStateFlow<Map<Int, Long>>(emptyMap())
    private val savedWaiting = SavedList("download_waiting.json", WaitingDownload.serializer())
    private val savedQueueTimes = SavedList("download_queue_times.json", QueueTime.serializer())

    /** Completes once [restore] has loaded the last run, so no change overwrites what it saved. */
    private val restored = CompletableDeferred<Unit>()

    /** Per download ID, the job that waits for its slot and then holds it while Ketch runs the download. */
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val changes = Mutex()

    /** Downloads paused while Ketch's worker transferred them, until that worker has stopped. */
    private val stopping = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())

    // A transfer may have finished without being saved. Keep Ketch's SUCCESS row and retry its local commit.
    private val conflicts = MutableStateFlow<Set<Int>>(emptySet())

    fun markConflict(id: Int): Boolean = id !in conflicts.getAndUpdate { it + id }

    fun clearConflict(id: Int) {
        conflicts.update { if (id in it) it - id else it }
    }

    private fun queueRows(
        rows: List<DownloadModel>,
        held: List<WaitingDownload>,
        times: Map<Int, Long>,
        blocked: Set<Int>,
    ): List<DownloadModel> {
        val merged = withWaiting(rows, held, times)
        if (blocked.isEmpty()) return merged
        val reason = app.getString(R.string.download_destination_exists)
        return merged.map { it.withSaveConflict(blocked, reason) }
    }

    override val tasks: Flow<List<DownloadModel>>
        get() = combine(app.ketch.observeDownloads(), waiting, queueTimes, conflicts, ::queueRows)

    override suspend fun all() = queueRows(app.ketch.getAllDownloads(), waiting.value, queueTimes.value, conflicts.value)

    override fun owns(task: DownloadModel) = true

    override suspend fun pause(task: DownloadModel) {
        restored.await()
        changes.withLock {
            jobs.remove(task.id)?.cancelAndJoin()
            val row = app.ketch.getDownloadModelById(task.id)
            if (row?.status?.isActive == true) app.ketch.pauseX(task.id)
            if (row != null && row.status in TRANSFERRING) stopping += task.id
            // Shows as paused at once, also when Ketch's worker never gets to record it.
            put((waiting.value.firstOrNull { it.id == task.id } ?: WaitingDownload.of(task)).copy(status = Status.PAUSED, failure = ""))
        }
    }

    override suspend fun resume(task: DownloadModel) {
        if (task.status == Status.SUCCESS || task.id in conflicts.value) {
            app.awaitDownloadInitialization()
            app.commitFinishedDownloads(onlyId = task.id)
            return
        }
        restored.await()
        queue(if (task.isStaged()) WaitingDownload.of(task) else migrateLegacy(task, resume = true))
    }

    override suspend fun retry(task: DownloadModel) = resume(task)

    override suspend fun remove(task: DownloadModel) {
        restored.await()
        changes.withLock {
            jobs.remove(task.id)?.cancelAndJoin()
            change(task.id) { null }
            if (task.id in queueTimes.value) {
                queueTimes.update { it - task.id }
                persistQueueTimes()
            }
            app.ketch.clearDbX(task.id, task.isStaged())
            clearConflict(task.id)
        }
    }

    /** Downloads a finished task again: commits a staged file, or fetches it once more. */
    override suspend fun downloadAgain(task: DownloadModel) {
        if (task.isStaged() && File(task.path, task.fileName).isFile) {
            resume(task)
        } else {
            restored.await()
            queue(recorded(task.url, task.fileName, task.tag, task.metaData, task.headers, task.path))
        }
    }

    /** Finished rows whose file was committed to the download folder. */
    override suspend fun finished(): List<DownloadModel> {
        app.awaitDownloadInitialization()
        return app.ketch
            .getDownloadModelByStatus(Status.SUCCESS)
            .filter { it.isStaged() && !File(it.path, it.fileName).isFile }
    }

    override fun folder(task: DownloadModel): String {
        if (!task.isStaged()) return task.path
        val below = File(task.path).relativeTo(Storage.stagingRoot).invariantSeparatorsPath
        return listOfNotNull(Storage.displayPath, below.takeIf(String::isNotEmpty)).joinToString("/")
    }

    /** Whether this process waits for or runs download [id], or holds it back. */
    fun handles(id: Int) = jobs[id]?.isActive == true || waiting.value.any { it.id == id }

    /** Whether a task or held-back download has [id]. */
    suspend fun has(id: Int): Boolean {
        restored.await()
        return waiting.value.any { it.id == id } || app.ketch.getDownloadModelById(id) != null
    }

    /** Queues a download of [url] to [fileName] in the staging folder [path]. */
    suspend fun enqueue(
        url: String,
        path: String,
        fileName: String,
        tag: String,
        metaData: String,
    ) {
        restored.await()
        queue(WaitingDownload.of(url, path, fileName, tag, metaData))
    }

    /** Queues a download recorded in a log or an older version, staged like a new one; [sourcePath] is its old folder. */
    suspend fun enqueueRecorded(
        url: String,
        fileName: String,
        tag: String,
        metaData: String,
        headers: Map<String, String> = emptyMap(),
        sourcePath: String? = null,
    ) {
        restored.await()
        queue(recorded(url, fileName, tag, metaData, headers, sourcePath))
    }

    /**
     * Restores the last run at startup (see [planRestore]): drops cancelled rows and finished rows outside the staging
     * folder, moves tasks of older versions into it, lets tasks whose work still runs take their slots, cleans the
     * staging folder and then queues what waits. Nothing is handed to Ketch before the staging folder is clean, and no
     * change is saved before the last run is loaded.
     */
    internal suspend fun restore(resumeStopped: Boolean) {
        try {
            // Loaded first, so that whatever happens next, no later save can drop them.
            waiting.value = savedWaiting.read()
            queueTimes.value = savedQueueTimes.read().associate { it.id to it.time }
            for (row in app.ketch.getAllDownloads()) {
                try {
                    when {
                        row.status == Status.CANCELLED -> app.ketch.clearDbX(row.id, false)
                        row.status == Status.SUCCESS -> if (!row.isStaged()) app.ketch.clearDbX(row.id, false)
                        !row.isStaged() -> {
                            val moved = migrateLegacy(row, resume = resumeStopped || row.status !in STOPPED_STATUSES)
                            waiting.update { list -> list.filterNot { it.id == moved.id } + moved }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag(TAG).e(e, "Cannot restore download %s", row.id)
                }
            }
            val rows = app.ketch.getAllDownloads().filter { it.isStaged() }
            val running = rows.filter { it.status.isActive && workRuns(it.id) }.mapTo(HashSet()) { it.id }
            val plan = planRestore(rows, waiting.value, running, queueTimes.value, resumeStopped)
            val kept = rows.mapTo(HashSet()) { it.id }
            waiting.value = plan.waiting
            queueTimes.update { times -> times.filterKeys { it in kept } }
            persist()
            persistQueueTimes()
            for (row in plan.hold) hold(row)
            cleanupStaging(app.ketch.getAllDownloads())
            for (download in plan.queue) queue(download)
        } finally {
            restored.complete(Unit)
        }
    }

    /** Moves a task of an older version, saved outside the staging folder, into it as a download that waits here. */
    private suspend fun migrateLegacy(
        download: DownloadModel,
        resume: Boolean,
    ): WaitingDownload {
        if (download.status.isActive) app.ketch.pauseX(download.id)
        val moved = recorded(download.url, download.fileName, download.tag, download.metaData, download.headers, download.path)
        app.ketch.clearDbX(download.id, false)
        return if (resume) moved else moved.copy(status = Status.PAUSED)
    }

    private fun recorded(
        url: String,
        fileName: String,
        tag: String,
        metaData: String,
        headers: Map<String, String>,
        sourcePath: String?,
    ): WaitingDownload {
        require(fileName.isNotBlank() && !fileName.startsWith('/') && !fileName.startsWith('\\')) {
            "Invalid download filename"
        }
        val settings = app.settings
        val restricted = gson.decodeFromString<IllustD>(metaData).restricted
        val relativeDirectory = if (restricted && settings.restrictFolder) settings.restrictFolderPath else ""
        val staging =
            downloadStagingSegments(
                Storage.stagingRoot,
                sourcePath,
                fileName,
                relativeDirectory,
            ).fold(Storage.stagingRoot, ::File)
        return WaitingDownload.of(url, staging.parentFile!!.absolutePath, staging.name, tag, metaData, headers)
    }

    /** Deletes files in the staging folder that no task of Ketch's owns, and empty folders. */
    private fun cleanupStaging(downloads: List<DownloadModel>) {
        val root = Storage.stagingRoot.canonicalFile
        val retained =
            downloads
                .filter { it.isStaged() && it.status != Status.CANCELLED }
                .flatMap {
                    val relative = File(it.path, it.fileName).canonicalFile.relativeTo(root).invariantSeparatorsPath
                    listOf(relative, "$relative.temp")
                }.toSet()

        fun removeOrphans(directory: File) {
            directory.listFiles()?.forEach { file ->
                if (!file.canonicalPath.startsWith(root.path + File.separator)) return@forEach
                if (file.isDirectory) {
                    removeOrphans(file)
                    if (file.listFiles()?.isEmpty() == true) file.delete()
                } else if (file.canonicalFile.relativeTo(root).invariantSeparatorsPath !in retained) {
                    file.delete()
                }
            }
        }
        removeOrphans(Storage.stagingRoot)
    }

    /** Lets [download] wait for a slot, unless this process already waits for or runs it. */
    private suspend fun queue(download: WaitingDownload) =
        changes.withLock {
            if (jobs[download.id]?.isActive == true) return@withLock
            // A download held back before keeps its place in the queue.
            val queued = (waiting.value.firstOrNull { it.id == download.id } ?: download).copy(status = Status.QUEUED, failure = "")
            put(queued)
            start(queued)
        }

    /** Keeps [download] as the held-back download with its ID, changed now. */
    private fun put(download: WaitingDownload) {
        val changed = download.copy(lastModified = System.currentTimeMillis())
        waiting.update { list -> list.filterNot { it.id == changed.id } + changed }
        persist()
    }

    /** Replaces the held-back download [id] with what [update] returns, or drops it on null. */
    private fun change(
        id: Int,
        update: (WaitingDownload) -> WaitingDownload?,
    ) {
        if (waiting.value.none { it.id == id }) return
        waiting.update { list -> list.mapNotNull { if (it.id == id) update(it) else it } }
        persist()
    }

    /** Waits for a slot, hands [download] to Ketch and holds the slot until its work stops. */
    private fun start(download: WaitingDownload) =
        launchFor(download.id) {
            try {
                app.downloadSlots.withSlot(download.timeQueued) {
                    if (download.id in stopping) {
                        awaitWorkerStopped(download.id)
                        stopping -= download.id
                    }
                    val id =
                        app.ketch.downloadSync(
                            url = download.url,
                            path = download.path,
                            fileName = download.fileName,
                            tag = download.tag,
                            metaData = download.metaData,
                            headers = HashMap(download.headers),
                        )
                    // Ketch records when it took the download; the queue keeps showing when it was queued.
                    if (app.ketch.getDownloadModelById(id)?.timeQueued != download.timeQueued) {
                        queueTimes.update { it + (id to download.timeQueued) }
                        persistQueueTimes()
                    }
                    change(download.id) { null }
                    awaitWorkStopped(id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).e(e, "Cannot start download %s", download.fileName)
                change(download.id) { it.copy(status = Status.FAILED, failure = e.message ?: e.javaClass.simpleName) }
            }
        }

    /** Gives a task whose work still runs from the last run its slot at once, until its work stops. */
    private fun hold(task: DownloadModel) =
        launchFor(task.id) {
            app.downloadSlots.withSlot(task.timeQueued, running = true) { awaitWorkStopped(task.id) }
        }

    private fun launchFor(
        id: Int,
        block: suspend () -> Unit,
    ) {
        val job = app.applicationScope.launch(start = CoroutineStart.LAZY) { block() }
        jobs.put(id, job)?.cancel()
        job.invokeOnCompletion { jobs.remove(id, job) }
        job.start()
    }

    /**
     * Waits for Ketch's worker of a download paused mid-transfer to stop. WorkManager counts the work as stopped at once,
     * but the worker only notices at its next progress update, or when its read times out, and then records a status.
     * Handing the download to Ketch before that would start a second worker on the same file, and the first one, seeing
     * the new start, would delete it. A worker that dies without recording anything is given up on after a while.
     */
    private suspend fun awaitWorkerStopped(id: Int) {
        withTimeoutOrNull(WORKER_STOP_TIMEOUT_MS) {
            app.ketch.observeDownloadById(id).first { it == null || it.status !in TRANSFERRING }
        }
    }

    /** Whether WorkManager still has unfinished work for download [id]; Ketch names each download's work after its ID. */
    private suspend fun workRuns(id: Int) = workManager.getWorkInfosForUniqueWork(id.toString()).await().any { !it.state.isFinished }

    /**
     * Waits until the work for download [id] stops: done, failed, paused, cancelled or removed, also when Ketch's worker
     * dies without recording it. The first query runs after Ketch's enqueue in WorkManager's own order, so watching starts
     * from the new work.
     */
    private suspend fun awaitWorkStopped(id: Int) {
        val name = id.toString()
        workManager.getWorkInfosForUniqueWork(name).await()
        workManager.getWorkInfosForUniqueWorkFlow(name).first { works -> works.none { !it.state.isFinished } }
    }

    private fun persist() = savedWaiting.write { waiting.value }

    private fun persistQueueTimes() = savedQueueTimes.write { queueTimes.value.map { (id, time) -> QueueTime(id, time) } }
}
