package com.perol.asdpl.pixivez.feature.illust

import android.view.View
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
    fun toggleBookmark(work: Illust) = bookmark(work, target = !work.is_bookmarked)

    fun bookmark(
        work: Illust,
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
                downloadAlsoBookmarks = false,
                bookmarkAlsoFollows = appSettings.bookmarkAlsoFollows,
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
        anchor: View? = null,
        enqueue: suspend () -> SkippedDownload? = { Works.imageDownloadAll(work) },
    ) {
        val bookmark = appSettings.downloadAlsoBookmarks
        val follow = appSettings.bookmarkAlsoFollows
        host.context.withDownloadRoot {
            val skipped = enqueue()
            applyBookmark(
                work,
                resolveBookmark(
                    BookmarkRequest.Download,
                    work.is_bookmarked,
                    work.user.is_followed,
                    bookmark,
                    follow,
                ),
            )
            if (skipped != null) withContext(Dispatchers.Main) { host.promptDownloadedBefore(listOf(skipped), anchor) }
        }
    }

    suspend fun bookmarkDetails(work: Illust): BookmarkDetailBean =
        RetrofitRepository
            .getInstance()
            .api
            .getIllustBookmarkDetail(work.id)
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
    downloadAlsoBookmarks: Boolean,
    bookmarkAlsoFollows: Boolean,
    updateBookmark: Boolean = false,
): BookmarkOperations =
    when {
        request == BookmarkRequest.Remove -> BookmarkOperations(remove = bookmarked)
        request == BookmarkRequest.Download && !downloadAlsoBookmarks -> BookmarkOperations()
        else ->
            BookmarkOperations(
                add = !bookmarked || updateBookmark,
                follow = bookmarkAlsoFollows && !followed,
            )
    }
