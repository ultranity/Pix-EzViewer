package com.perol.asdpl.pixivez.feature.illust

import android.view.View
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.BookmarkDetailBean
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.data.resolveBookmarkPrivacy
import com.perol.asdpl.pixivez.feature.download.SkippedDownload
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.promptDownloadedBefore
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object WorkActions {
    fun toggleBookmark(
        work: Illust,
        source: ActionSource,
    ) = bookmark(work, source, target = !work.is_bookmarked)

    fun bookmark(
        work: Illust,
        source: ActionSource,
        target: Boolean = true,
        tags: List<String>? = null,
        `private`: Boolean? = null,
    ) {
        val action = if (target) BookmarkRequest.Add else BookmarkRequest.Remove
        applyBookmark(
            work,
            resolveBookmark(
                action,
                work.is_bookmarked,
                work.user.is_followed,
                appSettings.linkedActions(source),
                updateBookmark = `private` != null || tags != null,
            ),
            tags,
            `private`,
        )
    }

    /**
     * Downloads [work] and applies the download side effects. Pages left out because history marks them downloaded
     * are offered in a Snackbar on [host], above [anchor] when it is shown.
     */
    fun download(
        host: View,
        work: Illust,
        source: ActionSource,
        anchor: View? = null,
        enqueue: suspend () -> SkippedDownload? = { Works.downloadWork(work) },
    ) {
        val linked = appSettings.linkedActions(source)
        host.context.withDownloadRoot {
            val skipped = enqueue()
            applyBookmark(
                work,
                resolveBookmark(BookmarkRequest.Download, work.is_bookmarked, work.user.is_followed, linked),
            )
            if (skipped != null) withContext(Dispatchers.Main) { host.promptDownloadedBefore(listOf(skipped), anchor) }
        }
    }

    /** The current bookmark of [workId]: its restrict, and the work's and the user's tags with which ones it has. */
    suspend fun bookmarkDetails(workId: Int): BookmarkDetailBean =
        RetrofitRepository
            .getInstance()
            .api
            .getIllustBookmarkDetail(workId)
            .bookmark_detail

    // List undo needs the server result before recording a change and never adds a follow on restore.
    suspend fun setListBookmark(
        work: Illust,
        target: Boolean,
        previous: BookmarkDetailBean? = null,
    ): Boolean {
        val mutation = IllustCacheRepo.beginBookmarkMutation()
        val api = RetrofitRepository.getInstance().api
        if (target) {
            api
                .postLikeIllust(
                    work.id,
                    previous?.restrict
                        ?: InteractionUtil.visRestrictTag(
                            resolveBookmarkPrivacy(work.isR18, appSettings.privateAdultBookmarks, null),
                        ),
                    previous?.tags?.filter { it.is_registered }?.map { it.name },
                ).close()
        } else {
            api.postUnlikeIllust(work.id).close()
        }
        return IllustCacheRepo.confirmBookmark(work, target, mutation)
    }

    suspend fun setListFollow(
        user: User,
        target: Boolean,
        private: Boolean = false,
    ): Boolean {
        val mutation = UserCacheRepo.beginFollowMutation()
        val api = RetrofitRepository.getInstance().api
        if (target) {
            api.postFollowUser(user.id, InteractionUtil.visRestrictTag(private)).close()
        } else {
            api.postUnfollowUser(user.id).close()
        }
        return UserCacheRepo.confirmFollow(user, target, mutation)
    }

    private fun applyBookmark(
        work: Illust,
        operations: BookmarkOperations,
        tags: List<String>? = null,
        `private`: Boolean? = null,
    ) {
        when {
            operations.add ->
                InteractionUtil.like(work, tags, `private`) {
                    if (operations.follow && !work.user.is_followed) InteractionUtil.follow(work)
                }
            operations.remove -> InteractionUtil.unlike(work)
            operations.follow -> InteractionUtil.follow(work)
        }
    }
}

/** Where a bookmark or download starts: a work card or list, or the detail page of one work. */
internal enum class ActionSource { List, Detail }

/** The follow-up actions a download or bookmark runs: "bookmark on download" and "follow the artist on bookmark". */
internal data class LinkedActions(
    val bookmarkOnDownload: Boolean,
    val followOnBookmark: Boolean,
) {
    companion object {
        /** The one-tap "bookmark, download and follow" action. */
        val All = LinkedActions(bookmarkOnDownload = true, followOnBookmark = true)
    }
}

internal fun linkedActions(
    source: ActionSource,
    downloadAlsoBookmarks: Boolean,
    bookmarkAlsoFollows: Boolean,
    detailIgnoresLinkedActions: Boolean,
): LinkedActions =
    if (source == ActionSource.Detail && detailIgnoresLinkedActions) {
        LinkedActions(bookmarkOnDownload = false, followOnBookmark = false)
    } else {
        LinkedActions(downloadAlsoBookmarks, bookmarkAlsoFollows)
    }

internal fun AppSettings.linkedActions(source: ActionSource): LinkedActions =
    linkedActions(source, downloadAlsoBookmarks, bookmarkAlsoFollows, detailIgnoresLinkedActions)

internal enum class BookmarkRequest { Add, Remove, Download }

internal data class BookmarkOperations(
    val add: Boolean = false,
    val remove: Boolean = false,
    val follow: Boolean = false,
)

internal fun resolveBookmark(
    request: BookmarkRequest,
    bookmarked: Boolean,
    followed: Boolean,
    linked: LinkedActions,
    updateBookmark: Boolean = false,
): BookmarkOperations =
    when {
        request == BookmarkRequest.Remove -> BookmarkOperations(remove = bookmarked)
        request == BookmarkRequest.Download && !linked.bookmarkOnDownload -> BookmarkOperations()
        else ->
            BookmarkOperations(
                add = !bookmarked || updateBookmark,
                follow = linked.followOnBookmark && !followed,
            )
    }
