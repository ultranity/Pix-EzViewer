package com.perol.asdpl.pixivez.core

import com.perol.asdpl.pixivez.core.paging.Page
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.IIllustNext
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.objects.DataHolder
import com.perol.asdpl.pixivez.objects.IllustCacheRepo
import java.io.Serializable

sealed interface ListSource : Serializable {
    val tag: String
    suspend fun firstPage(retrofit: RetrofitRepository): Page<Illust>

    data object WalkThrough : ListSource {
        override val tag get() = "WalkThrough"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            retrofit.api.walkthroughIllusts().toPage()
    }

    data class Recommend(val showNew: Boolean = false) : ListSource {
        override val tag get() = "Recommend"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            if (showNew) retrofit.api.getIllustNew().toPage()
            else retrofit.api.getIllustRecommend().let { Page(it.illusts, it.next_url) }
    }

    data class Rank(val mode: String, val date: String? = null) : ListSource {
        override val tag get() = "Rank"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            retrofit.api.getIllustRanking(mode, date).toPage()
    }

    data class MyFollow(val restrict: Restrict = Restrict.All) : ListSource {
        override val tag get() = "MyFollow"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            retrofit.api.getFollowIllusts(restrict.apiValue).toPage()
    }

    data class UserWorks(val userId: Int, val manga: Boolean = false) : ListSource {
        override val tag get() = if (manga) "UserManga" else "UserIllust"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            retrofit.api.getUserIllusts(userId, if (manga) "manga" else "illust").toPage()
    }

    data class UserBookmark(
        val userId: Int,
        val restrict: String = "public",
        val bookmarkTag: String? = null,
    ) : ListSource {
        override val tag get() = "UserBookmark"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            retrofit.api.getLikeIllust(userId, restrict, bookmarkTag).toPage()
    }

    data object Collect : ListSource {
        override val tag get() = "Collect"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            Page(DataHolder.dataListRef.orEmpty(), DataHolder.nextUrlRef)
    }

    data object Cache : ListSource {
        override val tag get() = "Cache"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            Page(IllustCacheRepo.getAll(), null)
    }

    data class Search(
        val query: String,
        val sort: String = "date_desc",
        val target: String = "partial_match_for_tags",
        val startDate: String? = null,
        val endDate: String? = null,
    ) : ListSource {
        override val tag get() = "Search"
        override suspend fun firstPage(retrofit: RetrofitRepository) =
            sortSearchResults(
                retrofit.api.getSearchIllust(query, sort, target, startDate, endDate, null).toPage(),
            )

        fun sortSearchResults(page: Page<Illust>): Page<Illust> =
            if (sort == "popular_desc") page.copy(items = page.items.sortedByDescending { it.total_bookmarks })
            else page
    }
}

enum class Restrict(val apiValue: String) { All("all"), Public("public"), Private("private") }

internal fun IIllustNext.toPage() = Page(illusts, next_url)
