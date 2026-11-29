package com.perol.asdpl.pixivez.feature.download

import com.ketch.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadProgressDisplayTest {
    @Test
    fun showsLoadingBeforeTheTransferStarts() {
        assertEquals(DownloadProgressDisplay.Waiting, Status.QUEUED.progressDisplay())
        assertEquals(DownloadProgressDisplay.Waiting, Status.STARTED.progressDisplay())
    }

    @Test
    fun wavesOnlyDuringTheTransfer() {
        assertEquals(DownloadProgressDisplay.Active, Status.PROGRESS.progressDisplay())
        listOf(Status.PAUSED, Status.SUCCESS, Status.CANCELLED, Status.FAILED, Status.DEFAULT).forEach {
            assertEquals(DownloadProgressDisplay.Resting, it.progressDisplay())
        }
    }
}
