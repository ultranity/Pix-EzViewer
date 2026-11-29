package com.perol.asdpl.pixivez.feature.download

import androidx.core.content.ContextCompat
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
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
    val rowId: Int get() = "ugoira/$id/${resolution.token}/${if (gif) "gif" else "zip"}".hashCode()
}

/**
 * The download queue's ugoira saves. A Ketch task fetches one URL into its own file, while an ugoira save reads the
 * [UgoiraStore] ZIP that playback shares (and, for originals, many frame URLs), so these saves run here and appear in
 * the queue as [DownloadModel] rows next to Ketch's. Unfinished saves are kept in a file and come back after a restart.
 */
internal object UgoiraDownloads {
    private const val TAG = "UgoiraDownloads"

    /** Saves that fetch at once; the rest wait as queued. */
    private const val MAX_RUNNING = 2

    private data class Row(
        val request: UgoiraSaveRequest,
        val status: Status,
        val progress: Int = 0,
        val total: Long = 0,
        val failure: String = "",
        val lastModified: Long = System.currentTimeMillis(),
    ) {
        fun toModel() =
            DownloadModel(
                url = if (request.resolution == UgoiraResolution.Original) request.firstFrameUrl else "",
                path = PxEZApp.instance.cacheDir.path,
                fileName = request.target.last(),
                tag = request.id.toString(),
                id = request.rowId,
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

    @Serializable
    private class Saved(
        val request: UgoiraSaveRequest,
        val status: Status,
    )

    private val app get() = PxEZApp.instance
    private val file: File get() = File(app.filesDir, "ugoira_downloads.json")
    private val rows = MutableStateFlow<List<Row>>(emptyList())
    private val jobs = ConcurrentHashMap<Int, Job>()
    private val permits = Semaphore(MAX_RUNNING)
    private val writes = Mutex()

    val downloads: Flow<List<DownloadModel>> = rows.map { list -> list.map(Row::toModel) }

    fun owns(id: Int) = rows.value.any { it.request.rowId == id }

    fun all(): List<DownloadModel> = rows.value.map(Row::toModel)

    private fun row(id: Int) = rows.value.firstOrNull { it.request.rowId == id }

    private fun Status.isActive() = this == Status.QUEUED || this == Status.STARTED || this == Status.PROGRESS

    /** Queues [request] unless the same save is already waiting or running; returns whether it was queued. */
    fun enqueue(request: UgoiraSaveRequest): Boolean {
        var added = false
        rows.update { list ->
            added = list.none { it.request.rowId == request.rowId && it.status.isActive() }
            if (added) list.filterNot { it.request.rowId == request.rowId } + Row(request, Status.QUEUED) else list
        }
        if (added) start(request.rowId)
        return added
    }

    /** Starts or restarts row [id]. */
    fun resume(id: Int) {
        val current = row(id) ?: return
        if (current.status.isActive()) return
        set(id) { it.copy(status = Status.QUEUED, progress = 0, failure = "") }
        start(id)
    }

    fun pause(id: Int) {
        val current = row(id) ?: return
        if (!current.status.isActive()) return
        stop(current)
        set(id) { it.copy(status = Status.PAUSED) }
        persist()
    }

    fun remove(id: Int) {
        val current = row(id) ?: return
        stop(current)
        rows.update { list -> list.filterNot { it.request.rowId == id } }
        persist()
    }

    /** Restores the unfinished saves of the last run; paused and failed ones start again with [resumeStopped]. */
    suspend fun restore(resumeStopped: Boolean) {
        val saved =
            withContext(Dispatchers.IO) {
                try {
                    if (file.isFile) gson.decodeFromString<List<Saved>>(file.readText()) else emptyList()
                } catch (e: IOException) {
                    Timber.tag(TAG).w(e, "Cannot read unfinished ugoira saves")
                    emptyList()
                } catch (e: SerializationException) {
                    Timber.tag(TAG).w(e, "Cannot read unfinished ugoira saves")
                    emptyList()
                }
            }
        rows.update { current ->
            saved.filter { item -> current.none { it.request.rowId == item.request.rowId } }.map { Row(it.request, it.status) } + current
        }
        for (item in saved) {
            when {
                item.status.isActive() -> start(item.request.rowId)
                resumeStopped -> resume(item.request.rowId)
            }
        }
    }

    /** Stops [row]'s save and the store fetch it waits for, unless another active save needs the same ZIP. */
    private fun stop(row: Row) {
        jobs.remove(row.request.rowId)?.cancel()
        if (!row.status.isActive()) return
        val shared = rows.value.any { it !== row && it.request.key == row.request.key && it.status.isActive() }
        if (!shared) UgoiraStore.cancel(row.request.key)
    }

    private fun set(
        id: Int,
        change: (Row) -> Row,
    ) = rows.update { list -> list.map { if (it.request.rowId == id) change(it) else it } }

    private fun start(id: Int) {
        val request = row(id)?.request ?: return
        persist()
        val job = app.applicationScope.launch { process(request) }
        jobs.put(id, job)?.cancel()
        job.invokeOnCompletion { jobs.remove(id, job) }
    }

    private suspend fun process(request: UgoiraSaveRequest) {
        val id = request.rowId
        try {
            val size = permits.withPermit { save(request) }
            set(id) { it.copy(status = Status.SUCCESS, progress = 100, total = size, lastModified = System.currentTimeMillis()) }
            persist()
            FeedbackKind.DownloadSaved.show {
                Toasty.show("${request.title}${ContextCompat.getString(app, R.string.savesuccess)}")
            }
        } catch (e: CancellationException) {
            // Another save stopped the shared fetch: this one stops too.
            if (!currentCoroutineContext().isActive) throw e
            set(id) { it.copy(status = Status.PAUSED) }
            persist()
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Cannot save ugoira %d", request.id)
            set(id) { it.copy(status = Status.FAILED, failure = e.message ?: e.javaClass.simpleName) }
            persist()
        }
    }

    /** Fetches, encodes when [UgoiraSaveRequest.gif] asks for it, and saves; returns the saved size. */
    private suspend fun save(request: UgoiraSaveRequest): Long {
        val id = request.rowId
        set(id) { it.copy(status = Status.STARTED) }
        val ready = obtain(request)
        if (!request.gif) {
            Works.saveUgoira(request, ready.zip)
            return ready.zip.length()
        }
        val gif = File(app.cacheDir, "${request.key.zipName}.gif")
        try {
            withContext(Dispatchers.Default) {
                encodeUgoiraGif(ready.zip, gif, ready.frames) { done ->
                    set(id) { it.copy(status = Status.PROGRESS, progress = 100 * done / ready.frames.size) }
                }
            }
            Works.saveUgoira(request, gif)
            return gif.length()
        } finally {
            gif.delete()
        }
    }

    /** The store's ZIP for [request], mirroring its fetch progress into the row. */
    private suspend fun obtain(request: UgoiraSaveRequest): UgoiraFetch.Ready =
        coroutineScope {
            val fetch = UgoiraStore.load(request.key, request.firstFrameUrl)
            val progress =
                launch {
                    UgoiraStore.state(request.key).collect { state ->
                        if (state is UgoiraFetch.Loading) {
                            set(request.rowId) { it.copy(status = Status.PROGRESS, progress = state.progress ?: it.progress) }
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
                        .map { Saved(it.request, if (it.status.isActive()) Status.QUEUED else it.status) }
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
