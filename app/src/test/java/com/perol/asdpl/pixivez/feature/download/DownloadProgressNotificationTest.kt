package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DownloadProgressNotificationTest {
    @Test
    fun noActiveDownloadsHaveNoProgressNotification() {
        assertNull(aggregateDownloadProgress(emptyList()))
    }

    @Test
    fun averagesClampedPercentagesOfActiveDownloads() {
        assertEquals(50, aggregateDownloadProgress(listOf(0, 25, 75, 100)))
        assertEquals(50, aggregateDownloadProgress(listOf(-1, 101)))
    }
}
