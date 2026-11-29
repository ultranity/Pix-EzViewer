package com.perol.asdpl.pixivez.feature.novel

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.model.Novel
import com.perol.asdpl.pixivez.data.model.NovelResponse
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

// 小说列表数据源类型:决定首屏拉取哪个端点
enum class NOVEL_TAG {
    Recommend,
    Rank,
    Follow,
    UserNovels,
    UserBookmark,
    Search,
}

// Follow / UserBookmark 经 restrict 切换公开/非公开。
class NovelListViewModel : BaseViewModel() {
    private lateinit var pager: NextUrlPager<Novel>
    val state: StateFlow<PagerState<Novel>>
        get() = pager.state

    val restrict = MutableStateFlow("public")

    lateinit var tag: NOVEL_TAG
        private set
    private var args: MutableMap<String, Any?> = mutableMapOf()

    fun setup(
        tag: NOVEL_TAG,
        args: MutableMap<String, Any?>?,
    ) {
        this.tag = tag
        if (args != null) this.args = args
        if (::pager.isInitialized) return

        pager =
            NextUrlPager(
                firstPage = { loadFirstPage() },
                nextPage = { url ->
                    retrofit.getNextNovels(url).let { Page(it.novels, it.next_url) }
                },
            )
    }

    private fun loadFirstRx(): suspend () -> NovelResponse =
        when (tag) {
            NOVEL_TAG.Recommend -> {
                { retrofit.api.getNovelRecommend() }
            }

            NOVEL_TAG.Rank -> {
                { retrofit.api.getNovelRanking(args["mode"] as String, args["date"] as String?) }
            }

            NOVEL_TAG.Follow -> {
                { retrofit.api.getNovelFollow(restrict.value) }
            }

            NOVEL_TAG.UserNovels -> {
                { retrofit.api.getUserNovels(args["userid"] as Int) }
            }

            NOVEL_TAG.UserBookmark -> {
                { retrofit.api.getUserBookmarkNovel(args["userid"] as Int, restrict.value) }
            }

            NOVEL_TAG.Search -> {
                {
                    retrofit.api.getSearchNovel(
                        args["keyword"] as String,
                        args["sort"] as? String ?: "date_desc",
                        args["search_target"] as? String ?: "partial_match_for_tags",
                        args["start_date"] as? String,
                        args["end_date"] as? String,
                        null,
                        null,
                    )
                }
            }
        }

    private suspend fun loadFirstPage(): Page<Novel> {
        val response = loadFirstRx()()
        return Page(response.novels, response.next_url)
    }

    fun refresh() {
        viewModelScope.launch { pager.refresh() }
    }

    fun loadMore() {
        viewModelScope.launch {
            if (state.value.loadState is LoadState.Error) {
                pager.retry()
            } else {
                pager.loadMore()
            }
        }
    }
}
