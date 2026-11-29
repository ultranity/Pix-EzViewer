package com.perol.asdpl.pixivez.feature.download

import androidx.core.content.ContextCompat
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** One save of an ugoira to [target] in the download folder: a ZIP, or a GIF with [gif], of [resolution]. */
@Serializable
internal data class UgoiraSaveRequest(
    val id: Int,
    val resolution: UgoiraResolution,
    val gif: Boolean,
    val target: List<String>,
    val title: String,
    val thumbnailUrl: String,
    val restricted: Boolean,
    /** The work's first original frame, where [UgoiraResolution.Original] frames come from. */
    val firstFrameUrl: String,
    val timeQueued: Long,
) {
    val key: UgoiraKey get() = UgoiraKey(id, resolution)

    /** One queue row per work, source and format. */
    val saveKey: String get() = "ugoira/$id/${resolution.token}/${if (gif) "gif" else "zip"}"
}

/**
 * The download queue's ugoira saves. A Ketch task fetches one URL into its own file, while an ugoira save reads the
 * [UgoiraStore] ZIP that playback shares (and, for originals, many frame URLs), so these saves run here and appear in
 * the queue next to Ketch's tasks. Unfinished saves are kept in a file and come back after a restart.
 */
internal object UgoiraDownloads : DownloadQueue {
    private const val TAG = "UgoiraDownloads"

    /** Saves that fetch at once; the rest wait as queued. */
    private const val MAX_RUNNING = 2

    @Serializable
    private data class Row(
        /** Queue row ID: negative, and never one of Ketch's IDs when it was given out. */
        val rowId: Int,
        val request: UgoiraSaveRequest,
        val status: Status,
        val progress: Int = 0,
        val total: Long = 0,
        val failure: String = "",
        val lastModified: Long = System.currentTimeMillis(),
    ) {
        fun toModel() =
            DownloadModel(
                url = ugoiraSourceUrl(request.id, request.firstFrameUrl, request.resolution),
                path = request.target.dropLast(1).joinToString("/"),
                fileName = request.target.last(),
                tag = request.id.toString(),
                id = rowId,
                headers = hashMapOf(),
                timeQueued = request.timeQueued,
                status = status,
                total = total,
                progress = progress,
                speedInBytePerMs = 0f,
                lastModified = lastModified,
                eTag = "",
                metaData =
                    gson.encodeToString(
                        IllustD.serializer(),
                        IllustD(
                            id = request.id,
                            restricted = request.restricted,
                            title = request.title,
                            thumbnailUrl = request.thumbnailUrl,
                            pages = 1,
                        ),
                    ),
                failureReason = failure,
            )
    }

    private val app get() = PxEZApp.instance
    private val file: File get() = File(app.filesDir, "ugoira_downloads.json")
    private val rows = MutableStateFlow<List<Row>>(emptyList())
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val permits = Semaphore(MAX_RUNNING)
    private val writes = Mutex()

    override val tasks: Flow<List<DownloadModel>> = rows.map { list -> list.map(Row::toModel) }

    override suspend fun all(): List<DownloadModel> = rows.value.map(Row::toModel)

    override fun owns(task: DownloadModel) = row(task.id) != null

    override suspend fun pause(task: DownloadModel) {
        val current = row(task.id)?.takeIf { it.status.isActive } ?: return
        jobs.remove(current.rowId)?.cancel()
        change(current.rowId) { it.copy(status = Status.PAUSED) }
    }

    override suspend fun resume(task: DownloadModel) {
        val current = row(task.id)?.takeIf { !it.status.isActive } ?: return
        change(current.rowId) { it.copy(status = Status.QUEUED, progress = 0, failure = "") }
        start(current.rowId)
    }

    override suspend fun retry(task: DownloadModel) = resume(task)

    override suspend fun downloadAgain(task: DownloadModel) = resume(task)

    override suspend fun remove(task: DownloadModel) {
        jobs.remove(task.id)?.cancel()
        rows.update { list -> list.filterNot { it.rowId == task.id } }
        persist()
    }

    override suspend fun finished() = all().filter { it.status == Status.SUCCESS }

    override fun folder(task: DownloadModel) = listOfNotNull(Storage.displayPath, task.path.takeIf(String::isNotEmpty)).joinToString("/")

    /** Original frames come from many URLs; the work page is no download host. */
    override fun host(task: DownloadModel) =
        row(task.id)?.takeIf { it.request.resolution != UgoiraResolution.Original }?.let { super.host(task) }

    private fun row(id: Int) = rows.value.firstOrNull { it.rowId == id }

    /** Queues [request] unless the same save is already waiting or running; returns whether it was queued. */
    suspend fun enqueue(request: UgoiraSaveRequest): Boolean {
        val existing = rows.value.firstOrNull { it.request.saveKey == request.saveKey }
        if (existing?.status?.isActive == true) return false
        val rowId = existing?.rowId ?: newRowId(request.saveKey)
        var added = false
        rows.update { list ->
            added = list.none { it.request.saveKey == request.saveKey && it.status.isActive }
            if (added) list.filterNot { it.rowId == rowId } + Row(rowId, request, Status.QUEUED) else list
        }
        if (added) start(rowId)
        return added
    }

    /** A negative ID that no Ketch task or other row has; Ketch's IDs are signed hashes, so its own range is not free. */
    private suspend fun newRowId(saveKey: String): Int {
        var id = -(saveKey.hashCode() and Int.MAX_VALUE) - 1
        while (row(id) != null || app.ketch.getDownloadModelById(id) != null) id = if (id == -1) Int.MIN_VALUE else id + 1
        return id
    }

    /** Restores the unfinished saves of the last run; paused and failed ones start again with [resumeStopped]. */
    suspend fun restore(resumeStopped: Boolean) {
        val saved =
            withContext(Dispatchers.IO) {
                try {
                    if (file.isFile) gson.decodeFromString<List<Row>>(file.readText()) else emptyList()
                } catch (e: IOException) {
                    Timber.tag(TAG).w(e, "Cannot read unfinished ugoira saves")
                    emptyList()
                } catch (e: SerializationException) {
                    Timber.tag(TAG).w(e, "Cannot read unfinished ugoira saves")
                    emptyList()
                }
            }
        val restored = mutableListOf<Row>()
        rows.update { current ->
            restored.clear()
            restored += saved.filter { item -> current.none { it.rowId == item.rowId || it.request.saveKey == item.request.saveKey } }
            restored + current
        }
        for (item in restored) {
            if (item.status.isActive || resumeStopped) {
                change(item.rowId) { it.copy(status = Status.QUEUED) }
                start(item.rowId)
            }
        }
    }

    /** Applies [update] to row [id] for a user action, and keeps the result. */
    private fun change(
        id: Int,
        update: (Row) -> Row,
    ) {
        rows.update { list -> list.map { if (it.rowId == id) update(it) else it } }
        persist()
    }

    /** Applies [update] from [job]'s run, unless the row was paused, removed or restarted meanwhile. */
    private fun report(
        id: Int,
        job: Job,
        update: (Row) -> Row,
    ) = rows.update { list -> list.map { if (it.rowId == id && jobs[id] === job && it.status.isActive) update(it) else it } }

    private fun start(id: Int) {
        val row = row(id) ?: return
        persist()
        val job = app.applicationScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) { process(row.rowId, row.request) }
        jobs.put(id, job)?.cancel()
        job.invokeOnCompletion { jobs.remove(id, job) }
        job.start()
    }

    private suspend fun process(
        id: Int,
        request: UgoiraSaveRequest,
    ) {
        val job = currentCoroutineContext()[Job]!!
        UgoiraStore.hold(request.key, foreground = false)
        try {
            val size = permits.withPermit { save(id, job, request) }
            report(id, job) { it.copy(status = Status.SUCCESS, progress = 100, total = size, lastModified = System.currentTimeMillis()) }
            persist()
            FeedbackKind.DownloadSaved.show {
                Toasty.show("${request.title}${ContextCompat.getString(app, R.string.savesuccess)}")
            }
        } catch (e: CancellationException) {
            // The store's fetch stopped for another reason than this save: the row stops too.
            if (!currentCoroutineContext().isActive) throw e
            report(id, job) { it.copy(status = Status.PAUSED) }
            persist()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Cannot save ugoira %d", request.id)
            report(id, job) { it.copy(status = Status.FAILED, failure = e.message ?: e.javaClass.simpleName) }
            persist()
        } finally {
            // A paused or removed save stops the fetch unless a page or another save still waits for it.
            UgoiraStore.release(request.key, foreground = false, cancel = !job.isActive)
        }
    }

    /** Fetches, encodes when [UgoiraSaveRequest.gif] asks for it, and saves; returns the saved size. */
    private suspend fun save(
        id: Int,
        job: Job,
        request: UgoiraSaveRequest,
    ): Long =
        UgoiraStore.lease(request.key).use {
            report(id, job) { it.copy(status = Status.STARTED) }
            val ready = obtain(id, job, request)
            if (!request.gif) {
                Works.saveUgoira(request, ready.zip)
                return@use ready.zip.length()
            }
            val gif = File(app.cacheDir, "${request.key.zipName}.gif")
            try {
                withContext(Dispatchers.Default) {
                    encodeUgoiraGif(ready.zip, gif, ready.frames) { done ->
                        ensureActive()
                        report(id, job) { it.copy(status = Status.PROGRESS, progress = 100 * done / ready.frames.size) }
                    }
                }
                Works.saveUgoira(request, gif)
                gif.length()
            } finally {
                gif.delete()
            }
        }

    /** The store's ZIP for [request], mirroring its fetch progress into the row. */
    private suspend fun obtain(
        id: Int,
        job: Job,
        request: UgoiraSaveRequest,
    ): UgoiraFetch.Ready =
        coroutineScope {
            val fetch = UgoiraStore.load(request.key, request.firstFrameUrl)
            val progress =
                launch {
                    UgoiraStore.state(request.key).collect { state ->
                        if (state is UgoiraFetch.Loading) {
                            report(id, job) { it.copy(status = Status.PROGRESS, progress = state.progress ?: it.progress) }
                        }
                    }
                }
            try {
                fetch.await()
            } finally {
                progress.cancel()
            }
        }

    private fun persist() {
        app.applicationScope.launch {
            writes.withLock {
                val snapshot =
                    rows.value
                        .filter { it.status != Status.SUCCESS }
                        .map { if (it.status.isActive) it.copy(status = Status.QUEUED, progress = 0) else it }
                try {
                    val temp = File(file.path + ".tmp")
                    temp.writeText(gson.encodeToString(snapshot))
                    if (!temp.renameTo(file)) throw IOException("Cannot replace ${file.name}")
                } catch (e: IOException) {
                    Timber.tag(TAG).w(e, "Cannot keep unfinished ugoira saves")
                }
            }
        }
    }
}
