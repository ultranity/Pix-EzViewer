package com.perol.asdpl.pixivez.feature.novel

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.model.Novel
import com.perol.asdpl.pixivez.data.model.NovelResponse
import com.perol.asdpl.pixivez.feature.search.SearchRequest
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
    internal var searchRequest: SearchRequest? = null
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
                    val request = requireNotNull(searchRequest)
                    if (request.preview) {
                        retrofit.api.getSearchNovelPreview(
                            request.word,
                            request.target,
                            request.previewDuration,
                            request.startDate,
                            request.endDate,
                        )
                    } else {
                        retrofit.api.getSearchNovel(
                            request.word,
                            request.sort,
                            request.target,
                            request.startDate,
                            request.endDate,
                            null,
                            null,
                        )
                    }
                }
            }
        }

    private suspend fun loadFirstPage(): Page<Novel> {
        val response = loadFirstRx()()
        return Page(response.novels, response.next_url.takeUnless { tag == NOVEL_TAG.Search && searchRequest?.preview == true })
    }

    internal fun search(request: SearchRequest) {
        searchRequest = request
        refresh(clearItems = true)
    }

    fun refresh(clearItems: Boolean = false) {
        viewModelScope.launch { pager.refresh(clearItems) }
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
