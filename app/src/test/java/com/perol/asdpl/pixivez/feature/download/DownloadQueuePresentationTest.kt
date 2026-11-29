package com.perol.asdpl.pixivez.feature.download

import com.ketch.Status
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

class DownloadQueuePresentationTest {
    @Test
    fun filterCountsGroupQueuedActivePausedFailedAndCompletedTasks() {
        val counts =
            queueStatusCounts(
                listOf(
                    Status.QUEUED,
                    Status.STARTED,
                    Status.PROGRESS,
                    Status.PAUSED,
                    Status.FAILED,
                    Status.SUCCESS,
                    Status.CANCELLED,
                    Status.DEFAULT,
                ),
            )

        assertEquals(8, counts.getValue(DownloadQueueFilter.ALL))
        assertEquals(4, counts.getValue(DownloadQueueFilter.DOWNLOADING))
        assertEquals(1, counts.getValue(DownloadQueueFilter.FAILED))
        assertEquals(1, counts.getValue(DownloadQueueFilter.COMPLETED))
    }

    @Test
    fun queuedAndPausedStatusLinesIncludeTheirSizeAndProgress() {
        assertEquals(
            "Queued · ${number(2)} KB",
            formatStatus(Status.QUEUED, progress = 0, total = 2048, speed = 0f),
        )
        assertEquals(
            "Paused · 43% · ${number(2)} KB",
            formatStatus(Status.PAUSED, progress = 43, total = 2048, speed = 0f),
        )
    }

    @Test
    fun activeStatusLineIncludesProgressSizeSpeedAndEta() {
        assertEquals(
            "47% · ${number(1)} KB · ${number(1)} KB/s · 1 sec",
            formatStatus(Status.PROGRESS, progress = 47, total = 1024, speed = 1.024f),
        )
    }

    @Test
    fun failedStatusBeforeAnyDataOmitsProgressAndSize() {
        assertEquals("Failed: HTTP 403", formatStatus(Status.FAILED, progress = 0, total = 0, speed = 0f))
    }

    @Test
    fun queuedStatusOmitsUnknownSize() {
        assertEquals("Queued", formatStatus(Status.QUEUED, progress = 0, total = 0, speed = 0f))
    }

    @Test
    fun failedAndCompletedStatusLinesUseTheirOwnLabels() {
        assertEquals(
            "Failed: HTTP 403 · 21% · ${number(1)} KB",
            formatDownloadStatusLine(
                status = Status.FAILED,
                progress = 21,
                total = 1024,
                speedInBytePerMs = 0f,
                queued = "Queued",
                paused = "Paused 21%",
                failed = "Failed: HTTP 403",
                completed = "Complete",
                eta = { "$it sec" },
            ),
        )
        assertEquals(
            "${number(1)} KB · Complete",
            formatStatus(Status.SUCCESS, progress = 100, total = 1024, speed = 0f),
        )
    }

    private fun formatStatus(
        status: Status,
        progress: Int,
        total: Long,
        speed: Float,
    ) = formatDownloadStatusLine(
        status = status,
        progress = progress,
        total = total,
        speedInBytePerMs = speed,
        queued = "Queued",
        paused = "Paused · $progress%",
        failed = "Failed: HTTP 403",
        completed = "Complete",
        eta = { "$it sec" },
    )

    private fun number(value: Int) =
        NumberFormat
            .getNumberInstance(Locale.getDefault())
            .apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }.format(value)
}
