package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkDownloadStatesTest {
    @Test
    fun averagesProgressAcrossSavedActiveAndQueuedPages() {
        val tasks =
            listOf(
                downloadModel(Status.SUCCESS).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!,
                downloadModel(Status.PROGRESS, progress = 50).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!,
                downloadModel(Status.QUEUED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!,
            )
        assertEquals(WorkDownloadState.Running(0.5f), aggregateWorkDownloadStates(tasks)[42])
    }

    @Test
    fun pausedAndFailedPagesAreActiveStates() {
        val paused = downloadModel(Status.PAUSED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!
        val failed = downloadModel(Status.FAILED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!

        assertEquals(WorkDownloadState.Queued, aggregateWorkDownloadStates(listOf(paused))[42])
        assertEquals(WorkDownloadState.Failed, aggregateWorkDownloadStates(listOf(failed))[42])
    }

    @Test
    fun stagedPageKeepsWorkRunningAndSavedPagesAreLeftToHistory() {
        val model = downloadModel(Status.SUCCESS)
        val saved = model.toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!
        val staged = model.toWorkDownloadTask(hasStagedFile = true, saveFailed = false)!!
        val failed = model.toWorkDownloadTask(hasStagedFile = true, saveFailed = true)!!

        assertEquals(WorkDownloadState.Running(1f), aggregateWorkDownloadStates(listOf(saved, staged))[42])
        assertEquals(WorkDownloadState.Failed, aggregateWorkDownloadStates(listOf(saved, failed))[42])
        assertNull(aggregateWorkDownloadStates(listOf(saved, saved))[42])
    }

    @Test
    fun activeTasksWinOverHistoryWhichGivesCompleteAndPartial() {
        val history =
            DownloadHistoryTable.EMPTY
                .record(42, 0, 3)
                .record(42, 1, 3)
                .record(7, 0, 1)
        val downloads = WorkDownloads(mapOf(42 to WorkDownloadState.Queued), history)

        assertEquals(WorkDownloadState.Queued, downloads.state(42, 3))
        assertEquals(WorkDownloadState.Partial(2, 3), WorkDownloads(emptyMap(), history).state(42, 3))
        assertEquals(WorkDownloadState.Done, downloads.state(7, 1))
        assertEquals(WorkDownloadState.Partial(1, 2), downloads.state(7, 2))
        assertNull(downloads.state(8, 1))
    }

    @Test
    fun ignoresNonWorkTagsAndCancelledTasks() {
        assertNull(downloadModel(Status.PROGRESS, tag = "other").toWorkDownloadTask(hasStagedFile = false, saveFailed = false))
        assertNull(downloadModel(Status.CANCELLED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false))
    }

    private fun downloadModel(
        status: Status,
        progress: Int = 0,
        tag: String = "42",
    ) = DownloadModel(
        url = "https://example.test/image.jpg",
        path = "/tmp",
        fileName = "image.jpg",
        tag = tag,
        id = 1,
        headers = hashMapOf(),
        timeQueued = 0,
        status = status,
        total = 200,
        progress = progress,
        speedInBytePerMs = 0f,
        lastModified = 0,
        eTag = "",
        metaData = "",
        failureReason = "",
    )
}
