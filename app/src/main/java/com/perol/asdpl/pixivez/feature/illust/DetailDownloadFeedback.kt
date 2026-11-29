package com.perol.asdpl.pixivez.feature.illust

import android.content.Context
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import kotlin.math.roundToInt

internal data class DetailDownloadFeedback(
    val iconRes: Int,
    val indeterminate: Boolean,
    val progressPercent: Int?,
    val stateDescriptionRes: Int?,
    /** Format arguments of [stateDescriptionRes]. */
    val stateDescriptionArgs: List<Int> = emptyList(),
    /** Drawn in the downloaded highlight colour. */
    val highlighted: Boolean = false,
) {
    fun stateDescription(context: Context): String? =
        stateDescriptionRes?.let { context.getString(it, *stateDescriptionArgs.toTypedArray()) }
}

internal fun WorkDownloadState?.detailDownloadFeedback(): DetailDownloadFeedback =
    when (this) {
        null -> DetailDownloadFeedback(R.drawable.ic_action_download, false, null, null)
        WorkDownloadState.Queued -> DetailDownloadFeedback(R.drawable.ic_action_download, true, null, R.string.card_download_queued)
        is WorkDownloadState.Running -> {
            val percent = (progress * 100).roundToInt()
            DetailDownloadFeedback(R.drawable.ic_action_download, false, percent, R.string.card_download_running, listOf(percent))
        }
        WorkDownloadState.Done -> DetailDownloadFeedback(R.drawable.ic_done_black, false, null, R.string.downloaded, highlighted = true)
        // Highlighted like Done, but keeps the download icon because the remaining pages can still be downloaded.
        is WorkDownloadState.Partial ->
            DetailDownloadFeedback(
                R.drawable.ic_action_download,
                false,
                null,
                R.string.download_partial,
                listOf(downloaded, pages),
                highlighted = true,
            )
        WorkDownloadState.Failed -> DetailDownloadFeedback(R.drawable.ic_action_download, false, null, R.string.card_download_failed)
    }
