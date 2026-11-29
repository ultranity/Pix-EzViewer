package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import kotlin.math.roundToInt

internal data class DetailDownloadFeedback(
    val iconRes: Int,
    val indeterminate: Boolean,
    val progressPercent: Int?,
    val stateDescriptionRes: Int?,
)

internal fun WorkDownloadState?.detailDownloadFeedback(): DetailDownloadFeedback =
    when (this) {
        null -> DetailDownloadFeedback(R.drawable.ic_action_download, false, null, null)
        WorkDownloadState.Queued -> DetailDownloadFeedback(R.drawable.ic_action_download, true, null, R.string.card_download_queued)
        is WorkDownloadState.Running ->
            DetailDownloadFeedback(
                R.drawable.ic_action_download,
                false,
                (progress * 100).roundToInt(),
                R.string.card_download_running,
            )
        WorkDownloadState.Done -> DetailDownloadFeedback(R.drawable.ic_done_black, false, null, R.string.downloaded)
        WorkDownloadState.Failed -> DetailDownloadFeedback(R.drawable.ic_action_download, false, null, R.string.card_download_failed)
    }
