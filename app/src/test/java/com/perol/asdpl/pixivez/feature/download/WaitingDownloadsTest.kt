package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class WaitingDownloadsTest {
    @Test
    fun aConflictingSaveShowsAsFailedWithoutLosingTheFinishedTransfer() {
        val finished = model(1, Status.SUCCESS)
        val active = model(2, Status.PROGRESS)
        val conflicts = setOf(1, 2)
        val shown = finished.withSaveConflict(conflicts, "move the existing file")

        assertEquals(Status.FAILED, shown.status)
        assertEquals("move the existing file", shown.failureReason)
        assertEquals(active, active.withSaveConflict(conflicts, "conflict"))
        assertEquals(Status.SUCCESS, finished.status)
        assertEquals(finished, finished.withSaveConflict(emptySet(), "conflict"))
    }

    @Test
    fun downloadIdMatchesKetchs() {
        val fileUtil = Class.forName("com.ketch.internal.utils.FileUtil")
        val instance = fileUtil.getField("INSTANCE").get(null)
        val ketchId = fileUtil.getMethod("getUniqueId", String::class.java, String::class.java, String::class.java)
        val downloads =
            listOf(
                Triple("https://i.pximg.net/img-original/img/2024/01/01/00/00/00/123_p0.png", "/data/staging", "123_p0.png"),
                Triple(
                    "https://i.pximg.net/img-original/img/2020/05/05/12/34/56/98765432_p12.jpg",
                    "/data/staging/xRestrict",
                    "名前 [タグ]_p12.jpg",
                ),
                Triple("https://example.com/a", "/p", "b"),
            )
        for ((url, path, fileName) in downloads) {
            assertEquals(ketchId.invoke(instance, url, path, fileName), ketchDownloadId(url, path, fileName))
        }
    }

    @Test
    fun heldBackDownloadsShowTheirStatusOverKetchsRowsOrAsNewRows() {
        val paused = model(1, Status.PAUSED, progress = 40)
        val running = model(2, Status.PROGRESS, progress = 70)
        val resumed = WaitingDownload.of(paused).copy(status = Status.QUEUED, lastModified = 99)
        val fresh = WaitingDownload.of(model(3, Status.DEFAULT)).copy(timeQueued = 50, status = Status.PAUSED)

        val rows = withWaiting(listOf(paused, running), listOf(resumed, fresh))

        assertEquals(listOf(1, 2, 3), rows.map { it.id })
        assertEquals(paused.copy(status = Status.QUEUED, lastModified = 99), rows[0])
        assertEquals(running, rows[1])
        assertEquals(Status.PAUSED, rows[2].status)
        assertEquals(50L, rows[2].timeQueued)
        assertEquals(0, rows[2].progress)
    }

    @Test
    fun rowsKetchTookOverKeepTheTimeTheyWereQueued() {
        val taken = model(1, Status.PROGRESS).copy(timeQueued = 500)

        assertEquals(listOf(taken.copy(timeQueued = 7)), withWaiting(listOf(taken), emptyList(), mapOf(1 to 7L)))
    }

    @Test
    fun aRowThatFinishedAsItWasPausedShowsFinished() {
        val done = model(1, Status.SUCCESS)
        val paused = WaitingDownload.of(done).copy(status = Status.PAUSED)
        val again = WaitingDownload.of(done).copy(status = Status.QUEUED)

        assertEquals(Status.SUCCESS, withWaiting(listOf(done), listOf(paused)).single().status)
        assertEquals(Status.QUEUED, withWaiting(listOf(done), listOf(again)).single().status)
    }

    @Test
    fun withoutHeldBackDownloadsKetchsRowsStayAsTheyAre() {
        val rows = listOf(model(1, Status.QUEUED))
        assertEquals(rows, withWaiting(rows, emptyList()))
    }

    @Test
    fun restoreKeepsEveryWaitingDownloadAndQueuesItAgain() {
        val waiting = (1..30).map { WaitingDownload.of(model(it, Status.DEFAULT)) }
        val stopped = model(100, Status.PAUSED)

        val plan = planRestore(listOf(stopped), waiting, running = emptySet(), queueTimes = emptyMap(), resumeStopped = true)

        assertEquals(waiting, plan.waiting)
        assertEquals((1..30).toList() + 100, plan.queue.map { it.id })
    }

    @Test
    fun restoreHoldsRunningWorkAndQueuesRowsWhoseWorkIsGone() {
        val running = model(1, Status.PROGRESS)
        val stuck = model(2, Status.QUEUED)
        val takenBeforeStop = WaitingDownload.of(running)

        val plan =
            planRestore(listOf(running, stuck), listOf(takenBeforeStop), running = setOf(1), queueTimes = emptyMap(), resumeStopped = false)

        assertEquals(listOf(running), plan.hold)
        assertEquals(emptyList<WaitingDownload>(), plan.waiting)
        assertEquals(listOf(2), plan.queue.map { it.id })
    }

    @Test
    fun restoreLeavesPausedDownloadsPausedUnlessAskedToResume() {
        val stuckButPaused = model(1, Status.QUEUED)
        val paused = WaitingDownload.of(stuckButPaused).copy(status = Status.PAUSED)
        val ketchPaused = model(2, Status.PAUSED)
        val ketchFailed = model(3, Status.FAILED)
        val rows = listOf(stuckButPaused, ketchPaused, ketchFailed)

        val kept = planRestore(rows, listOf(paused), running = emptySet(), queueTimes = emptyMap(), resumeStopped = false)
        assertEquals(listOf(paused), kept.waiting)
        assertEquals(emptyList<WaitingDownload>(), kept.queue)

        val resumed = planRestore(rows, listOf(paused), running = emptySet(), queueTimes = emptyMap(), resumeStopped = true)
        assertEquals(listOf(1, 2, 3), resumed.queue.map { it.id })
    }

    @Test
    fun restoreDropsPausesOfFinishedRowsAndQueuesFinishedRowsQueuedAgainAsTheyAre() {
        val pausedAsItFinished = model(1, Status.SUCCESS)
        val queuedAgain = model(2, Status.SUCCESS)
        val saved =
            listOf(
                WaitingDownload.of(pausedAsItFinished).copy(status = Status.PAUSED),
                WaitingDownload.of(queuedAgain),
            )

        val plan =
            planRestore(listOf(pausedAsItFinished, queuedAgain), saved, running = emptySet(), queueTimes = emptyMap(), resumeStopped = true)

        assertEquals(listOf(2), plan.waiting.map { it.id })
        assertEquals(listOf(2), plan.queue.map { it.id })
    }

    @Test
    fun rowsQueuedAgainAtRestoreKeepTheTimeTheyWereFirstQueued() {
        val stuck = model(1, Status.PROGRESS).copy(timeQueued = 500)
        val failed = model(2, Status.FAILED).copy(timeQueued = 600)

        val plan = planRestore(listOf(stuck, failed), emptyList(), running = emptySet(), queueTimes = mapOf(1 to 7L), resumeStopped = true)

        assertEquals(listOf(7L, 600L), plan.queue.map { it.timeQueued })
    }

    private fun model(
        id: Int,
        status: Status,
        progress: Int = 0,
    ) = DownloadModel(
        url = "https://i.pximg.net/$id.png",
        path = "/staging",
        fileName = "$id.png",
        tag = "42",
        id = id,
        headers = hashMapOf(),
        timeQueued = id.toLong(),
        status = status,
        total = 1000,
        progress = progress,
        speedInBytePerMs = 0f,
        lastModified = id.toLong(),
        eTag = "",
        metaData = "{}",
        failureReason = "",
    )
}
