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
import com.perol.asdpl.pixivez.feature.download.SkippedDownload
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.downloadedBeforeMessage
import com.perol.asdpl.pixivez.feature.download.downloadedBeforeSnackbar
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import com.perol.asdpl.pixivez.feature.illust.WorkActions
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
        val autoFollow = appSettings.bookmarkAlsoFollows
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

    fun download(works: List<Illust>) = enqueue(works.map { work -> work to suspend { Works.imageDownloadAll(work, false) } })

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

    private fun enqueue(requests: List<Pair<Illust, suspend () -> SkippedDownload?>>) {
        val action = Action()
        val autoBookmark = appSettings.downloadAlsoBookmarks
        val autoFollow = appSettings.bookmarkAlsoFollows
        viewport.context.withDownloadRoot {
            mutations.withLock {
                for ((work, request) in requests) {
                    if (!action.hasActiveAccount()) break
                    // Only works that were really queued get the automatic bookmark.
                    if (action.enqueue(work, request) && autoBookmark && action.hasActiveAccount()) {
                        action.changeBookmark(work, target = true, autoFollow = autoFollow, followIfBookmarked = true)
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
        if (skipped.isNotEmpty() && !action.queuedAny) {
            present(viewport.downloadedBeforeSnackbar(skipped) { downloadAnyway(skipped) })
            return
        }
        val (kind, message) = action.message(viewport) ?: return
        val text =
            if (skipped.isEmpty()) {
                message
            } else {
                val count = skipped.distinctBy { it.work.id }.size
                "$message · ${viewport.resources.getQuantityString(R.plurals.download_history_skipped_count, count, count)}"
            }
        if (!kind.isEnabled(appSettings)) {
            skippedMessage?.let { Toasty.show(it) }
            return
        }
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
        val skipped = mutableListOf<SkippedDownload>()
        val queuedAny get() = downloads.isNotEmpty()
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
                    val previous = if (target) null else WorkActions.bookmarkDetails(work)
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
                val ketch = PxEZApp.instance.ketch
                val tag = work.id.toString()
                val before = ketch.getDownloadModelByTag(tag).associateBy { it.id }
                try {
                    request()?.let(skipped::add)
                } finally {
                    val added =
                        ketch.getDownloadModelByTag(tag).filter { task ->
                            val previous = before[task.id]
                            wasQueuedByAction(previous?.status, previous?.lastModified, task.status, task.lastModified)
                        }
                    if (added.isNotEmpty()) {
                        downloads += added
                        queued = true
                    }
                }
            }
            return queued
        }

        fun message(view: View): Pair<FeedbackKind, String>? {
            val kind: FeedbackKind
            val count: Int
            val label: Int
            when {
                downloads.isNotEmpty() -> {
                    kind = FeedbackKind.DownloadQueued
                    count = downloads.size
                    label = R.plurals.work_action_downloaded
                }
                bookmarks.isEmpty() -> {
                    if (follows.isEmpty()) return null
                    kind = FeedbackKind.Follow
                    count = follows.size
                    label = R.plurals.work_action_followed
                }
                else -> {
                    kind = FeedbackKind.Bookmark
                    count = bookmarks.size
                    label =
                        when {
                            bookmarks.all { it.previous == null } -> R.plurals.work_action_bookmarked
                            bookmarks.all { it.previous != null } -> R.plurals.work_action_unbookmarked
                            else -> R.plurals.work_action_bookmarks_changed
                        }
                }
            }
            return kind to view.resources.getQuantityString(label, count, count)
        }

        suspend fun undo() {
            if (!hasActiveAccount()) return
            val ketch = PxEZApp.instance.ketch
            for (task in downloads.flatten()) {
                reportFailure {
                    val current = ketch.getDownloadModelById(task.id)
                    if (current?.timeQueued == task.timeQueued && current.status.canCancelForUndo()) {
                        PxEZApp.instance.clearDownload(current)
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

internal fun Status.canCancelForUndo(): Boolean =
    this == Status.QUEUED || this == Status.STARTED || this == Status.PROGRESS || this == Status.PAUSED || this == Status.FAILED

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
