package com.perol.asdpl.pixivez.feature.download

import android.content.Context
import android.view.View
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.ui.common.Toasty

/** Pages of one work that history marks as downloaded and that a download request left out. */
internal class SkippedDownload(
    val work: Illust,
    /** Queues the left-out pages without checking history. */
    val download: suspend (showQueueReminder: Boolean) -> Unit,
)

/** "Already downloaded", or "N works already downloaded" for several works. */
internal fun Context.downloadedBeforeMessage(skipped: List<SkippedDownload>): String {
    val works = skipped.distinctBy { it.work.id }.size
    return if (works == 1) {
        getString(R.string.download_history_skipped)
    } else {
        resources.getQuantityString(R.plurals.download_history_skipped_works, works, works)
    }
}

/**
 * A Snackbar that tells the user the works in [skipped] were downloaded before and offers to download them anyway.
 * It is a decision rather than a reminder, so it ignores the reminder settings.
 */
internal fun View.downloadedBeforeSnackbar(
    skipped: List<SkippedDownload>,
    downloadAnyway: () -> Unit = { context.withDownloadRoot { skipped.forEach { it.download(true) } } },
): Snackbar =
    Snackbar
        .make(this, context.downloadedBeforeMessage(skipped), Snackbar.LENGTH_LONG)
        .setAction(R.string.download_anyway) { downloadAnyway() }

/** Shows [downloadedBeforeSnackbar] above [anchor], if any, or a Toast once the view is gone; call on the main thread. */
internal fun View.promptDownloadedBefore(
    skipped: List<SkippedDownload>,
    anchor: View? = null,
) {
    if (skipped.isEmpty()) return
    if (!isAttachedToWindow) {
        Toasty.show(context.downloadedBeforeMessage(skipped))
        return
    }
    downloadedBeforeSnackbar(skipped)
        .apply { if (anchor?.isShown == true) setAnchorView(anchor) }
        .show()
}
