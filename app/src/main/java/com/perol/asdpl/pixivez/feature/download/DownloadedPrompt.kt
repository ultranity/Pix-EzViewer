package com.perol.asdpl.pixivez.feature.download

import android.view.View
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R

/** Pages of one work that history marks as downloaded and that a download request left out. */
internal class SkippedDownload(
    val workId: Int,
    /** Queues the left-out pages without checking history. */
    val download: suspend () -> Unit,
)

/**
 * A Snackbar that tells the user the works in [skipped] were downloaded before and offers to download them anyway.
 * It is a decision rather than a reminder, so it ignores the reminder settings.
 */
internal fun View.downloadedBeforeSnackbar(skipped: List<SkippedDownload>): Snackbar {
    val works = skipped.distinctBy { it.workId }.size
    val message =
        if (works == 1) {
            context.getString(R.string.download_history_skipped)
        } else {
            resources.getQuantityString(R.plurals.download_history_skipped_works, works, works)
        }
    return Snackbar
        .make(this, message, Snackbar.LENGTH_LONG)
        .setAction(R.string.download_anyway) { context.withDownloadRoot { skipped.forEach { it.download() } } }
}

/** Shows [downloadedBeforeSnackbar] above [anchor], if any; call on the main thread. */
internal fun View.promptDownloadedBefore(
    skipped: List<SkippedDownload>,
    anchor: View? = null,
) {
    if (skipped.isEmpty() || !isAttachedToWindow) return
    downloadedBeforeSnackbar(skipped)
        .apply { if (anchor?.isShown == true) setAnchorView(anchor) }
        .show()
}
