package com.perol.asdpl.pixivez.feature.download

import androidx.room.withTransaction
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.entity.DownloadHistoryEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * What has been downloaded, independent of whether the files still exist.
 *
 * Reads go to an immutable [DownloadHistoryTable] and never block. Writes publish a new table at once and reach Room
 * through one writer coroutine that batches rows.
 */
internal object DownloadHistory {
    private const val BATCH_WINDOW_MILLIS = 500L
    private const val WRITE_CHUNK = 5000

    @Volatile
    var table: DownloadHistoryTable = DownloadHistoryTable.EMPTY
        private set
    private val publishLock = Any()
    private val _version = MutableStateFlow(0L)

    /** Changes on every published table, so screens can re-render download states. */
    val version: StateFlow<Long> = _version.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** Works whose rows need writing; [written] completes once they are in the database (or cannot be). */
    private class Pending(
        val pids: IntArray,
        val written: CompletableDeferred<Unit>? = null,
    )

    private val pending = Channel<Pending>(Channel.UNLIMITED)
    private val database = Mutex()
    private val dao get() = HistoryDatabase.getInstance(PxEZApp.instance).downloadHistoryDao()

    val workCount: Int get() = table.size

    fun state(
        pid: Int,
        pages: Int?,
    ): HistoryState = table.state(pid, pages)

    fun has(
        pid: Int,
        part: Int,
    ): Boolean = table.has(pid, part)

    /** Loads Room rows into memory, then starts persisting recorded pages. */
    fun start(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val loadedRows =
                try {
                    val rows = dao.getAll().map { HistoryRecord(it.pid, it.pages, it.partial?.let(::pageBitsFromBytes)) }
                    publish { it.merge(rows).table }
                    true
                } catch (e: Exception) {
                    Timber.tag("DownloadHistory").e(e, "Cannot load download history")
                    false
                }
            _loaded.value = true
            if (loadedRows) {
                writeBatches()
            } else {
                // Rows written without the stored ones would drop pages, so an unreadable table stays memory-only
                // for this session: stop queueing writes and release anyone waiting for one.
                pending.close()
                while (true) {
                    val request = pending.tryReceive().getOrNull() ?: break
                    request.written?.complete(Unit)
                }
            }
        }
    }

    suspend fun awaitLoaded() {
        loaded.first { it }
    }

    /** Records page [part] of [pid]; [pages] is the work's page count, or 0 when unknown. */
    fun record(
        pid: Int,
        part: Int,
        pages: Int,
    ) {
        if (pid <= 0) return
        if (publish { it.record(pid, part, pages) }) enqueue(Pending(intArrayOf(pid)))
    }

    /** Like [record], then waits until the work's row is written, for callers about to delete their only other copy. */
    suspend fun recordAndFlush(
        pid: Int,
        part: Int,
        pages: Int,
    ) {
        if (pid <= 0) return
        publish { it.record(pid, part, pages) }
        // Also flushes when the page was already recorded, since its row may still be waiting in a batch.
        val written = CompletableDeferred<Unit>()
        enqueue(Pending(intArrayOf(pid), written))
        written.await()
    }

    /** Unions [records] into history and returns how many works were not recorded before. */
    fun merge(records: Collection<HistoryRecord>): Int = publishMerge(records, null)

    /** Like [merge], then waits until the changed rows are written. */
    suspend fun mergeAndFlush(records: Collection<HistoryRecord>): Int {
        val written = CompletableDeferred<Unit>()
        val added = publishMerge(records, written)
        written.await()
        return added
    }

    private fun publishMerge(
        records: Collection<HistoryRecord>,
        written: CompletableDeferred<Unit>?,
    ): Int {
        var result: HistoryMerge? = null
        publish { current -> current.merge(records).also { result = it }.table }
        val merge = result
        // Only changed rows are written, so merging the same records again costs no database work.
        if (merge == null || merge.changed.isEmpty()) {
            written?.complete(Unit)
            return 0
        }
        enqueue(Pending(merge.changed, written))
        return merge.added
    }

    fun rows(): List<HistoryRecord> = table.rows()

    suspend fun clear() {
        // A load finishing after the clear would bring the rows back into memory.
        awaitLoaded()
        database.withLock {
            publish { DownloadHistoryTable.EMPTY }
            dao.clear()
        }
    }

    private fun enqueue(request: Pending) {
        if (pending.trySend(request).isFailure) request.written?.complete(Unit)
    }

    private inline fun publish(update: (DownloadHistoryTable) -> DownloadHistoryTable): Boolean =
        synchronized(publishLock) {
            val current = table
            val next = update(current)
            if (next === current) return false
            table = next
            _version.value += 1
            true
        }

    /**
     * Collects pages for a short window, or until a single recorded work has all its pages, or until a caller waits
     * for its row, then writes once. Rows that fail to write are retried with the next batch.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun writeBatches() {
        val retry = HashSet<Int>()
        for (first in pending) {
            val pids = HashSet(retry)
            retry.clear()
            val waiting = ArrayList<CompletableDeferred<Unit>>()

            fun take(request: Pending) {
                pids.addAll(request.pids.asList())
                request.written?.let(waiting::add)
            }
            take(first)
            val deadline = System.currentTimeMillis() + BATCH_WINDOW_MILLIS
            var latest = first
            while (latest.written == null && latest.pids.size == 1 && !table.isComplete(latest.pids[0])) {
                val wait = deadline - System.currentTimeMillis()
                if (wait <= 0) break
                // select keeps an element that arrives at the timeout in the channel, unlike a cancelled receive.
                latest =
                    select<Pending?> {
                        pending.onReceive { it }
                        onTimeout(wait) { null }
                    } ?: break
                take(latest)
            }
            try {
                write(pids)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag("DownloadHistory").e(e, "Cannot save download history")
                retry.addAll(pids)
            }
            waiting.forEach { it.complete(Unit) }
        }
    }

    // Large merges (an old download record lists ~250k works) are written in chunks to bound memory per transaction.
    private suspend fun write(pids: Set<Int>) {
        val db = HistoryDatabase.getInstance(PxEZApp.instance)
        database.withLock {
            val current = table
            for (chunk in pids.chunked(WRITE_CHUNK)) {
                val rows = ArrayList<DownloadHistoryEntity>(chunk.size)
                val removed = ArrayList<Int>()
                for (pid in chunk) {
                    val row = current.row(pid)
                    if (row ==
                        null
                    ) {
                        removed += pid
                    } else {
                        rows += DownloadHistoryEntity(row.pid, row.pages, row.partial?.let(::pageBitsToBytes))
                    }
                }
                db.withTransaction {
                    val dao = db.downloadHistoryDao()
                    if (rows.isNotEmpty()) dao.upsert(rows)
                    for (pid in removed) dao.delete(pid)
                }
            }
        }
    }
}
