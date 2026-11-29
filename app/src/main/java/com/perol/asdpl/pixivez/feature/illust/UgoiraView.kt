package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.feature.download.UgoiraFetch

/** What the ugoira page shows. */
internal sealed interface UgoiraView {
    data object Idle : UgoiraView

    /** Nothing to play yet; [progress] in percent, null while unknown. */
    data class Loading(
        val progress: Int?,
    ) : UgoiraView

    /** Plays [ready]; [upgrade] is the progress of a better version loading meanwhile. */
    data class Playing(
        val ready: UgoiraFetch.Ready,
        val upgrade: UgoiraFetch.Loading? = null,
    ) : UgoiraView

    data object Failed : UgoiraView
}

/**
 * Combines the cached ZIP played at once ([shown]) with the one being fetched ([fetched]): the fetched one replaces the
 * shown one when ready, and a failed upgrade leaves the shown one playing.
 */
internal fun ugoiraView(
    shown: UgoiraFetch?,
    fetched: UgoiraFetch?,
): UgoiraView =
    when {
        fetched is UgoiraFetch.Ready -> UgoiraView.Playing(fetched)
        shown is UgoiraFetch.Ready -> UgoiraView.Playing(shown, fetched as? UgoiraFetch.Loading)
        fetched is UgoiraFetch.Loading -> UgoiraView.Loading(fetched.progress)
        shown is UgoiraFetch.Loading -> UgoiraView.Loading(shown.progress)
        fetched is UgoiraFetch.Failed || shown is UgoiraFetch.Failed -> UgoiraView.Failed
        else -> UgoiraView.Idle
    }
