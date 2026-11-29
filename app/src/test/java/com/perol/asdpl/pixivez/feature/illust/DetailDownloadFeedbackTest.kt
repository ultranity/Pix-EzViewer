package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailDownloadFeedbackTest {
    @Test
    fun mapsDownloadStatesToDetailFeedback() {
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_action_download, false, null, null),
            null.detailDownloadFeedback(),
        )
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_action_download, true, null, R.string.card_download_queued),
            WorkDownloadState.Queued.detailDownloadFeedback(),
        )
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_action_download, false, 46, R.string.card_download_running, listOf(46)),
            WorkDownloadState.Running(0.456f).detailDownloadFeedback(),
        )
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_done_black, false, null, R.string.downloaded, highlighted = true),
            WorkDownloadState.Done.detailDownloadFeedback(),
        )
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_action_download, false, null, R.string.download_partial, listOf(2, 5), highlighted = true),
            WorkDownloadState.Partial(2, 5).detailDownloadFeedback(),
        )
        assertEquals(
            DetailDownloadFeedback(R.drawable.ic_action_download, false, null, R.string.card_download_failed),
            WorkDownloadState.Failed.detailDownloadFeedback(),
        )
    }
}
