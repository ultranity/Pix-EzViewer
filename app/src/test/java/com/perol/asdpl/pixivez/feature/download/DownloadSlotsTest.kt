package com.perol.asdpl.pixivez.feature.download

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DownloadSlotsTest {
    /** Downloads that hold a slot until they are finished. */
    private class Downloads(
        private val scope: CoroutineScope,
        private val slots: DownloadSlots,
    ) {
        val started = mutableListOf<String>()
        private val finish = mutableMapOf<String, CompletableDeferred<Unit>>()

        fun queue(
            name: String,
            queuedAt: Long,
            running: Boolean = false,
        ): Job {
            val done = CompletableDeferred<Unit>().also { finish[name] = it }
            return scope.launch {
                slots.withSlot(queuedAt, running) {
                    started += name
                    done.await()
                }
            }
        }

        fun finish(name: String) = finish.getValue(name).complete(Unit)
    }

    private fun TestScope.downloads(limit: Int) = Downloads(backgroundScope, DownloadSlots(limit))

    @Test
    fun runsAtMostTheLimitAndStartsTheNextWhenOneFinishes() =
        runTest {
            val downloads = downloads(2)
            downloads.queue("a", 1)
            downloads.queue("b", 2)
            downloads.queue("c", 3)
            runCurrent()
            assertEquals(listOf("a", "b"), downloads.started)

            downloads.finish("a")
            runCurrent()
            assertEquals(listOf("a", "b", "c"), downloads.started)
        }

    @Test
    fun waitingDownloadsStartInTheOrderTheyWereQueued() =
        runTest {
            val downloads = downloads(1)
            downloads.queue("first", 0)
            downloads.queue("late", 30)
            downloads.queue("early", 10)
            downloads.queue("middle", 20)
            downloads.queue("alsoMiddle", 20)
            runCurrent()

            for (name in listOf("first", "early", "middle", "alsoMiddle")) {
                downloads.finish(name)
                runCurrent()
            }
            assertEquals(listOf("first", "early", "middle", "alsoMiddle", "late"), downloads.started)
        }

    @Test
    fun raisingTheLimitStartsWaitingDownloadsAtOnce() =
        runTest {
            val slots = DownloadSlots(1)
            val downloads = Downloads(backgroundScope, slots)
            listOf("a", "b", "c", "d").forEachIndexed { at, name -> downloads.queue(name, at.toLong()) }
            runCurrent()
            assertEquals(listOf("a"), downloads.started)

            slots.setLimit(3)
            runCurrent()
            assertEquals(listOf("a", "b", "c"), downloads.started)
        }

    @Test
    fun loweringTheLimitLetsRunningDownloadsFinishAndHoldsNewStarts() =
        runTest {
            val slots = DownloadSlots(3)
            val downloads = Downloads(backgroundScope, slots)
            listOf("a", "b", "c", "d").forEachIndexed { at, name -> downloads.queue(name, at.toLong()) }
            runCurrent()
            assertEquals(listOf("a", "b", "c"), downloads.started)

            slots.setLimit(1)
            downloads.finish("a")
            runCurrent()
            downloads.finish("b")
            runCurrent()
            assertEquals(listOf("a", "b", "c"), downloads.started)

            downloads.finish("c")
            runCurrent()
            assertEquals(listOf("a", "b", "c", "d"), downloads.started)
        }

    @Test
    fun cancelledDownloadsGiveUpTheirPlaceOrSlot() =
        runTest {
            val downloads = downloads(1)
            val running = downloads.queue("running", 1)
            val waiting = downloads.queue("paused while waiting", 2)
            downloads.queue("next", 3)
            runCurrent()

            waiting.cancel()
            running.cancel()
            runCurrent()
            assertEquals(listOf("running", "next"), downloads.started)
        }

    @Test
    fun runningDownloadsTakeASlotEvenPastTheLimit() =
        runTest {
            val downloads = downloads(1)
            downloads.queue("restored 1", 5, running = true)
            downloads.queue("restored 2", 6, running = true)
            downloads.queue("waiting", 1)
            runCurrent()
            assertEquals(listOf("restored 1", "restored 2"), downloads.started)

            downloads.finish("restored 1")
            runCurrent()
            assertEquals(listOf("restored 1", "restored 2"), downloads.started)

            downloads.finish("restored 2")
            runCurrent()
            assertEquals(listOf("restored 1", "restored 2", "waiting"), downloads.started)
        }
}
