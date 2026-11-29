package com.perol.asdpl.pixivez.feature.download

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/**
 * Download slots shared by Ketch's tasks and the ugoira saves: at most [limit] downloads hold a slot at a time, and the
 * rest wait in the order they were queued. The limit can change at any time: raising it lets waiting downloads in at
 * once, lowering it lets the running ones finish and holds new starts until fewer than the limit run.
 */
internal class DownloadSlots(
    private var limit: Int,
) {
    private class Waiter(
        val queuedAt: Long,
    ) {
        val granted = CompletableDeferred<Unit>()
    }

    private val lock = Any()
    private var holding = 0

    /** Ordered by queue time; downloads queued at the same time keep their arrival order. */
    private val waiting = ArrayList<Waiter>()

    fun setLimit(limit: Int) =
        synchronized(lock) {
            this.limit = limit
            grant()
        }

    /**
     * Runs [block] holding a slot, after waiting for one. A download that was queued at [queuedAt] goes before those
     * queued later. A download that is [running] already takes a slot at once, even past the limit.
     */
    suspend fun <T> withSlot(
        queuedAt: Long,
        running: Boolean = false,
        block: suspend () -> T,
    ): T {
        acquire(queuedAt, running)
        try {
            return block()
        } finally {
            release()
        }
    }

    private suspend fun acquire(
        queuedAt: Long,
        running: Boolean,
    ) {
        val waiter =
            synchronized(lock) {
                if (running || (holding < limit && waiting.isEmpty())) {
                    holding++
                    return
                }
                Waiter(queuedAt).also { waiter ->
                    val later = waiting.indexOfFirst { it.queuedAt > queuedAt }
                    waiting.add(if (later < 0) waiting.size else later, waiter)
                }
            }
        try {
            waiter.granted.await()
        } catch (e: CancellationException) {
            synchronized(lock) {
                // Given a slot just as it was cancelled: pass the slot on.
                if (!waiting.remove(waiter)) {
                    holding--
                    grant()
                }
            }
            throw e
        }
    }

    private fun release() =
        synchronized(lock) {
            holding--
            grant()
        }

    private fun grant() {
        while (holding < limit && waiting.isNotEmpty()) {
            holding++
            waiting.removeAt(0).granted.complete(Unit)
        }
    }
}
