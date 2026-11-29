package com.perol.asdpl.pixivez.feature.illust.list

import android.view.Gravity
import android.view.View
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.updateLayoutParams
import com.google.android.material.snackbar.Snackbar
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.BookmarkDetailBean
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.feature.download.DownloadQueues
import com.perol.asdpl.pixivez.feature.download.SkippedDownload
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.downloadedBeforeMessage
import com.perol.asdpl.pixivez.feature.download.downloadedBeforeSnackbar
import com.perol.asdpl.pixivez.feature.download.isActive
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import com.perol.asdpl.pixivez.feature.illust.ActionSource
import com.perol.asdpl.pixivez.feature.illust.LinkedActions
import com.perol.asdpl.pixivez.feature.illust.WorkActions
import com.perol.asdpl.pixivez.feature.illust.linkedActions
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException

internal class WorkActionUndo(
    private val viewport: CoordinatorLayout,
    private val canShow: () -> Boolean,
) {
    private val anchor =
        View(viewport.context).apply {
            visibility = View.INVISIBLE
            viewport.addView(this, CoordinatorLayout.LayoutParams(0, 0).apply { gravity = Gravity.BOTTOM })
        }
    private var snackbar: Snackbar? = null
    private var anchorBottom = 0

    fun positionAbove(bottom: Int) {
        anchorBottom = bottom
        if (snackbar?.isShownOrQueued == true) updateAnchor()
    }

    private fun updateAnchor() {
        val margin = viewport.height - anchorBottom
        anchor.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            if (bottomMargin == margin) return
            bottomMargin = margin
        }
    }

    fun dismiss() {
        snackbar?.dismiss()
        snackbar = null
    }

    fun bookmark(
        works: List<Illust>,
        target: Boolean?,
    ) {
        val action = Action()
        val autoFollow = appSettings.linkedActions(ActionSource.List).followOnBookmark
        PxEZApp.instance.applicationScope.launch(Dispatchers.Main.immediate) {
            mutations.withLock {
                for (work in works) {
                    if (!action.hasActiveAccount()) break
                    val current = work.bookmarked
                    action.changeBookmark(work, target ?: !current, autoFollow)
                }
            }
            show(action)
        }
    }

    fun download(works: List<Illust>) = enqueue(works.map(::downloadRequest))

    /**
     * The one-tap action: downloads like [download] with both linked actions on, and bookmarks and follows even when
     * history leaves every page out, since the user asked for all three.
     */
    fun bookmarkDownloadFollow(works: List<Illust>) = enqueue(works.map(::downloadRequest), LinkedActions.All, alwaysBookmark = true)

    private fun downloadRequest(work: Illust): Pair<Illust, suspend () -> SkippedDownload?> =
        work to suspend { Works.downloadWork(work, false) }

    /** "Download anyway" for works history left out; it runs like any list download, bookmarking and undo included. */
    private fun downloadAnyway(skipped: List<SkippedDownload>) =
        enqueue(
            skipped.map { item ->
                item.work to
                    suspend {
                        item.download(false)
                        null
                    }
            },
        )

    private fun enqueue(
        requests: List<Pair<Illust, suspend () -> SkippedDownload?>>,
        linked: LinkedActions = appSettings.linkedActions(ActionSource.List),
        alwaysBookmark: Boolean = false,
    ) {
        val action = Action()
        viewport.context.withDownloadRoot {
            mutations.withLock {
                for ((work, request) in requests) {
                    if (!action.hasActiveAccount()) break
                    // Only works that were really queued get the linked bookmark; the one-tap action always bookmarks.
                    val queued = action.enqueue(work, request)
                    if ((queued || alwaysBookmark) && linked.bookmarkOnDownload && action.hasActiveAccount()) {
                        action.changeBookmark(work, target = true, autoFollow = linked.followOnBookmark, followIfBookmarked = true)
                    }
                }
            }
            withContext(Dispatchers.Main) { show(action) }
        }
    }

    private fun show(action: Action) {
        action.reportErrors()
        val skipped = action.skipped.toList()
        val skippedMessage = if (skipped.isEmpty()) null else viewport.context.downloadedBeforeMessage(skipped)
        if (!canShow() || !action.hasActiveAccount()) {
            // Skipped works must not go unnoticed even when no Snackbar can be shown.
            skippedMessage?.let { Toasty.show(it) }
            return
        }
        if (skipped.isNotEmpty() && !action.changedAny) {
            present(viewport.downloadedBeforeSnackbar(skipped) { downloadAnyway(skipped) })
            return
        }
        // Each kind of change keeps its own reminder switch; the Snackbar only needs one of them on.
        val parts = action.summary(viewport).filter { (kind, _) -> kind.isEnabled(appSettings) }.mapTo(mutableListOf()) { it.second }
        if (parts.isEmpty()) {
            skippedMessage?.let { Toasty.show(it) }
            return
        }
        val skippedWorks = skipped.distinctBy { it.work.id }.size
        if (skippedWorks > 0) {
            parts += viewport.resources.getQuantityString(R.plurals.download_history_skipped_count, skippedWorks, skippedWorks)
        }
        val text = parts.joinToString(" · ")
        present(
            Snackbar
                .make(viewport, text, Snackbar.LENGTH_LONG)
                .setAction(R.string.undo) {
                    PxEZApp.instance.applicationScope.launch { mutations.withLock { action.undo() } }
                },
        )
    }

    private fun present(bar: Snackbar) {
        dismiss()
        updateAnchor()
        snackbar =
            bar.setAnchorView(anchor).also {
                it.setAnchorViewLayoutListenerEnabled(true)
                it.show()
            }
    }

    private class Action {
        private val account = activeAccount()
        private val bookmarks = mutableListOf<BookmarkChange>()
        private val follows = linkedMapOf<Int, User>()
        private val downloads = mutableListOf<List<DownloadModel>>()
        private val downloadedWorks = mutableListOf<Illust>()
        val skipped = mutableListOf<SkippedDownload>()
        val changedAny get() = downloads.isNotEmpty() || bookmarks.isNotEmpty() || follows.isNotEmpty()
        private var failed = false

        fun hasActiveAccount() = account != null && account == activeAccount()

        suspend fun changeBookmark(
            work: Illust,
            target: Boolean,
            autoFollow: Boolean,
            followIfBookmarked: Boolean = false,
        ) {
            reportFailure {
                if (work.bookmarked != target) {
                    val previous = if (target) null else WorkActions.bookmarkDetails(work.id)
                    if (!hasActiveAccount() || previous?.is_bookmarked == false) return@reportFailure
                    if (!WorkActions.setListBookmark(work, target)) return@reportFailure
                    bookmarks += BookmarkChange(work, previous)
                } else if (!followIfBookmarked) {
                    return@reportFailure
                }
                val followed = UserCacheRepo.get(work.user.id)?.is_followed ?: work.user.is_followed
                if (target &&
                    autoFollow &&
                    !followed &&
                    hasActiveAccount() &&
                    WorkActions.setListFollow(work.user, true, work.restricted)
                ) {
                    follows[work.user.id] = work.user
                }
            }
        }

        /** Runs [request] for [work] and returns whether it queued any page. */
        suspend fun enqueue(
            work: Illust,
            request: suspend () -> SkippedDownload?,
        ): Boolean {
            var queued = false
            reportFailure {
                val tag = work.id.toString()
                val before = DownloadQueues.byTag(tag).associateBy { it.id }
                try {
                    request()?.let(skipped::add)
                } finally {
                    val added =
                        DownloadQueues.byTag(tag).filter { task ->
                            val previous = before[task.id]
                            wasQueuedByAction(previous?.status, previous?.lastModified, task.status, task.lastModified)
                        }
                    if (added.isNotEmpty()) {
                        downloads += added
                        downloadedWorks += work
                        queued = true
                    }
                }
            }
            return queued
        }

        /**
         * One line per kind of change, in the order download, bookmark, follow, for one summary with one undo. A change
         * to a single work names it (once) and a single follow names the artist; several are counted.
         */
        fun summary(view: View): List<Pair<FeedbackKind, String>> {
            val resources = view.resources
            val works = (downloadedWorks.map { it.id } + bookmarks.map { it.work.id }).distinct()
            val single = works.size == 1
            val title = (downloadedWorks + bookmarks.map { it.work }).firstOrNull()?.title.orEmpty()
            val bookmarkPart =
                bookmarks.singleOrNull()?.takeIf { single }?.let { change ->
                    val saved = change.previous == null
                    when {
                        // The download part already names the work.
                        downloads.isNotEmpty() ->
                            resources.getString(
                                if (saved) R.string.work_action_bookmarked_short else R.string.work_action_unbookmarked_short,
                            )
                        else ->
                            resources.getString(
                                if (saved) R.string.feedback_bookmark_saved else R.string.feedback_bookmark_removed,
                                title,
                            )
                    }
                }
            val bookmarkLabel =
                when {
                    bookmarks.all { it.previous == null } -> R.plurals.work_action_bookmarked
                    bookmarks.all { it.previous != null } -> R.plurals.work_action_unbookmarked
                    else -> R.plurals.work_action_bookmarks_changed
                }
            return listOfNotNull(
                downloads.size.takeIf { it > 0 }?.let {
                    FeedbackKind.DownloadQueued to
                        if (single) {
                            resources.getString(R.string.feedback_download_started, title)
                        } else {
                            resources.getQuantityString(R.plurals.work_action_downloaded, it, it)
                        }
                },
                bookmarks.size.takeIf { it > 0 }?.let {
                    FeedbackKind.Bookmark to (bookmarkPart ?: resources.getQuantityString(bookmarkLabel, it, it))
                },
                follows.size.takeIf { it > 0 }?.let {
                    FeedbackKind.Follow to
                        if (it == 1) {
                            resources.getString(R.string.detail_followed, follows.values.single().name)
                        } else {
                            resources.getQuantityString(R.plurals.work_action_followed, it, it)
                        }
                },
            )
        }

        suspend fun undo() {
            if (!hasActiveAccount()) return
            for (task in downloads.flatten()) {
                reportFailure {
                    val current = DownloadQueues.byId(task.id)
                    if (current?.timeQueued == task.timeQueued && current.status.canCancelForUndo()) {
                        DownloadQueues.remove(current)
                    }
                }
            }
            for ((work, previous) in bookmarks) {
                if (!hasActiveAccount()) break
                val target = previous != null
                if (work.bookmarked != target) reportFailure { WorkActions.setListBookmark(work, target, previous) }
            }
            for (user in follows.values) {
                if (!hasActiveAccount()) break
                reportFailure { WorkActions.setListFollow(user, false) }
            }
            reportErrors()
        }

        fun reportErrors() {
            if (failed) Toasty.show(R.string.work_action_failed)
            failed = false
        }

        private suspend inline fun reportFailure(block: () -> Unit): Boolean =
            try {
                block()
                true
            } catch (error: Exception) {
                if (error !is IOException && error !is HttpException) throw error
                failed = true
                false
            }
    }

    private data class BookmarkChange(
        val work: Illust,
        val previous: BookmarkDetailBean?,
    )

    private companion object {
        val mutations = Mutex()

        fun activeAccount() = (AppDataRepo.accountState.value as? AccountState.Ready)?.user?.userid

        val Illust.bookmarked get() = IllustCacheRepo.get(id)?.is_bookmarked ?: is_bookmarked
    }
}

internal fun Status.canCancelForUndo(): Boolean = isActive || this == Status.PAUSED || this == Status.FAILED

internal fun wasQueuedByAction(
    previous: Status?,
    previousModified: Long?,
    current: Status,
    currentModified: Long,
): Boolean =
    previous == null ||
        (
            previous != Status.QUEUED &&
                previous != Status.STARTED &&
                previous != Status.PROGRESS &&
                current != Status.CANCELLED &&
                previousModified != currentModified
        )
