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
        assertEquals(WorkDownloadState.Running(0.5f), aggregateWorkDownloadStates(tasks, setOf(42))[42])
    }

    @Test
    fun pausedAndFailedPagesTakePrecedenceOverIndexedDone() {
        val paused = downloadModel(Status.PAUSED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!
        val failed = downloadModel(Status.FAILED).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!

        assertEquals(WorkDownloadState.Queued, aggregateWorkDownloadStates(listOf(paused), setOf(42))[42])
        assertEquals(WorkDownloadState.Failed, aggregateWorkDownloadStates(listOf(failed), setOf(42))[42])
    }

    @Test
    fun stagedPageKeepsWorkRunningEvenWhenAnotherPageIsIndexed() {
        val model = downloadModel(Status.SUCCESS)
        val saved = model.toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!
        val staged = model.toWorkDownloadTask(hasStagedFile = true, saveFailed = false)!!
        val failed = model.toWorkDownloadTask(hasStagedFile = true, saveFailed = true)!!

        assertEquals(WorkDownloadState.Running(1f), aggregateWorkDownloadStates(listOf(saved, staged), setOf(42))[42])
        assertEquals(WorkDownloadState.Failed, aggregateWorkDownloadStates(listOf(saved, failed), setOf(42))[42])
        assertEquals(WorkDownloadState.Done, aggregateWorkDownloadStates(listOf(saved, saved), setOf(42))[42])
    }

    @Test
    fun onlyTheIndexRestoresDone() {
        val previouslySaved = downloadModel(Status.SUCCESS).toWorkDownloadTask(hasStagedFile = false, saveFailed = false)!!

        assertNull(aggregateWorkDownloadStates(listOf(previouslySaved), emptySet())[42])
        assertEquals(WorkDownloadState.Done, aggregateWorkDownloadStates(emptyList(), setOf(42))[42])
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
