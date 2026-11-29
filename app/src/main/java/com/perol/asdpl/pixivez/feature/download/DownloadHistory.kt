package com.perol.asdpl.pixivez.feature.download

import androidx.room.withTransaction
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.entity.DownloadHistoryEntity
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

    @Volatile
    var table: DownloadHistoryTable = DownloadHistoryTable.EMPTY
        private set
    private val publishLock = Any()
    private val _version = MutableStateFlow(0L)

    /** Changes on every published table, so screens can re-render download states. */
    val version: StateFlow<Long> = _version.asStateFlow()
    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val pending = Channel<IntArray>(Channel.UNLIMITED)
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
            // Rows written without the stored ones would drop pages, so an unreadable table stays memory-only.
            if (loadedRows) writeBatches()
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
        if (publish { it.record(pid, part, pages) }) pending.trySend(intArrayOf(pid))
    }

    /** Unions [records] into history and returns how many works were not recorded before. */
    fun merge(records: Collection<HistoryRecord>): Int {
        var result: HistoryMerge? = null
        publish { current -> current.merge(records).also { result = it }.table }
        val merge = result ?: return 0
        if (merge.changed.isNotEmpty()) pending.trySend(merge.changed)
        return merge.added
    }

    fun rows(): List<HistoryRecord> = table.rows()

    suspend fun clear() {
        database.withLock {
            publish { DownloadHistoryTable.EMPTY }
            dao.clear()
        }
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

    // Collects pages for a short window, or until a single recorded work has all its pages, then writes once.
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun writeBatches() {
        for (first in pending) {
            val pids = HashSet<Int>()
            pids.addAll(first.asList())
            val deadline = System.currentTimeMillis() + BATCH_WINDOW_MILLIS
            var latest = first
            while (latest.size == 1 && !table.isComplete(latest[0])) {
                val wait = deadline - System.currentTimeMillis()
                if (wait <= 0) break
                // select keeps an element that arrives at the timeout in the channel, unlike a cancelled receive.
                latest =
                    select<IntArray?> {
                        pending.onReceive { it }
                        onTimeout(wait) { null }
                    } ?: break
                pids.addAll(latest.asList())
            }
            try {
                write(pids)
            } catch (e: Exception) {
                Timber.tag("DownloadHistory").e(e, "Cannot save download history")
            }
        }
    }

    private suspend fun write(pids: Set<Int>) {
        val db = HistoryDatabase.getInstance(PxEZApp.instance)
        database.withLock {
            val current = table
            val rows = ArrayList<DownloadHistoryEntity>(pids.size)
            val removed = ArrayList<Int>()
            for (pid in pids) {
                val row = current.row(pid)
                if (row == null) removed += pid else rows += DownloadHistoryEntity(row.pid, row.pages, row.partial?.let(::pageBitsToBytes))
            }
            db.withTransaction {
                val dao = db.downloadHistoryDao()
                if (rows.isNotEmpty()) dao.upsert(rows)
                for (pid in removed) dao.delete(pid)
            }
        }
    }
}
