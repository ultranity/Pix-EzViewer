package com.perol.asdpl.pixivez.feature.illust

import android.content.Context
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot

internal object WorkActions {
    fun toggleBookmark(work: Illust) = bookmark(work, target = !work.is_bookmarked)

    fun bookmark(
        work: Illust,
        target: Boolean = true,
        tags: List<String>? = null,
        forcePrivate: Boolean = false,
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
                updateBookmark = forcePrivate || tags != null,
            ),
            tags,
            forcePrivate,
        )
    }

    fun download(
        context: Context,
        work: Illust,
        enqueue: suspend () -> Unit = { Works.imageDownloadAll(work) },
    ) = withDownload(context, listOf(work)) { enqueue() }

    fun download(
        context: Context,
        works: List<Illust>,
    ) = withDownload(context, works, Works::imageDownloadAll)

    private fun withDownload(
        context: Context,
        works: List<Illust>,
        enqueue: suspend (Illust) -> Unit,
    ) {
        val bookmark = appSettings.downloadAlsoBookmarks
        val follow = appSettings.bookmarkAlsoFollows
        context.withDownloadRoot {
            for (work in works) {
                enqueue(work)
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
            }
        }
    }

    private fun applyBookmark(
        work: Illust,
        operations: BookmarkOperations,
        tags: List<String>? = null,
        forcePrivate: Boolean = false,
    ) {
        when {
            operations.add ->
                InteractionUtil.like(work, tags, forcePrivate) {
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
