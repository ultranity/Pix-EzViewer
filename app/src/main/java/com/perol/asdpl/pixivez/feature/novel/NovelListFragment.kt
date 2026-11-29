package com.perol.asdpl.pixivez.feature.novel

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseVBFragment
import com.perol.asdpl.pixivez.databinding.FragmentNovelListBinding
import com.perol.asdpl.pixivez.feature.home.MainActivity
import com.perol.asdpl.pixivez.feature.search.SearchResultActivity
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.argumentNullable
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import kotlinx.coroutines.launch

// 泛化小说列表:按 NOVEL_TAG 选数据源,next_url 上拉分页。
// Follow / UserBookmark 顶部提供 公开/非公开 切换。
class NovelListFragment : BaseVBFragment<FragmentNovelListBinding>() {
    private var novelTag: String by argument(NOVEL_TAG.UserNovels.name)
    private var extraArgs: MutableMap<String, Any?>? by argumentNullable()
    private lateinit var novelListAdapter: NovelListAdapter
    private lateinit var footerAdapter: PagerFooterAdapter
    private lateinit var scheduleLoadMore: () -> Unit
    private val viewModel: NovelListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.setup(NOVEL_TAG.valueOf(novelTag), extraArgs)
        if (viewModel.tag == NOVEL_TAG.Search && viewModel.searchRequest == null) {
            viewModel.searchRequest = (requireActivity() as SearchResultActivity).workRequest
        }
    }

    override fun loadData() {
        viewModel.refresh()
    }

    override fun onResume() {
        val state = viewModel.state.value
        isLoaded = state.loadState != LoadState.Idle || state.nextUrl != null
        super.onResume()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        novelListAdapter = NovelListAdapter()
        footerAdapter = PagerFooterAdapter(viewModel::loadMore)
        binding.recyclerview.apply {
            adapter = ConcatAdapter(novelListAdapter, footerAdapter)
            layoutManager = LinearLayoutManager(requireContext())
            val initialBottomPadding = paddingBottom
            (activity as? MainActivity)?.bindMainList(this, viewLifecycleOwner) { inset ->
                updatePadding(bottom = initialBottomPadding + inset)
            }
        }
        (activity as? SearchResultActivity)?.let { host ->
            host.bindList(SearchResultActivity.WORKS, binding.recyclerview, binding.swipeRefreshLayout, viewLifecycleOwner)
            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    host.workRequests.collect { request ->
                        if (request != viewModel.searchRequest) {
                            binding.recyclerview.stopScroll()
                            binding.recyclerview.scrollToPosition(0)
                            viewModel.search(request)
                        }
                    }
                }
            }
        }
        scheduleLoadMore =
            binding.recyclerview.loadMoreNearEnd(
                canLoad = {
                    viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                        viewModel.state.value.loadState == LoadState.Idle &&
                        viewModel.state.value.nextUrl != null
                },
                loadMore = viewModel::loadMore,
            )
        initViewModel()
        binding.swipeRefreshLayout.setOnRefreshListener {
            viewModel.refresh()
        }
        configRestrict()
    }

    // 仅 Follow / UserBookmark 显示公开/非公开切换,照插画动态页的做法
    private fun configRestrict() {
        val toggleable =
            viewModel.tag == NOVEL_TAG.Follow || viewModel.tag == NOVEL_TAG.UserBookmark
        if (!toggleable) {
            binding.btnRestrict.visibility = View.GONE
            return
        }
        binding.btnRestrict.visibility = View.VISIBLE
        renderRestrict()
        val items = arrayOf(getString(R.string.publics), getString(R.string.privates))
        binding.btnRestrict.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setSingleChoiceItems(
                    items,
                    if (viewModel.restrict.value == "public") 0 else 1,
                ) { _, index ->
                    viewModel.restrict.value = if (index == 0) "public" else "private"
                    renderRestrict()
                    viewModel.refresh()
                }
            }
        }
    }

    private fun renderRestrict() {
        binding.btnRestrict.setText(
            if (viewModel.restrict.value == "public") R.string.publics else R.string.privates,
        )
    }

    private fun initViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    binding.swipeRefreshLayout.isRefreshing = state.loadState == LoadState.LoadingFirst && state.items.isNotEmpty()
                    binding.initialLoading.visibility =
                        if (state.loadState == LoadState.LoadingFirst && state.items.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyFollow.isVisible =
                        state.isEmptyFollowPage(viewModel.tag) ||
                        (viewModel.tag == NOVEL_TAG.Search && state.loadState == LoadState.End && state.items.isEmpty())
                    novelListAdapter.submitList(state.items) {
                        footerAdapter.render(
                            state,
                            hasItems = state.items.isNotEmpty() || state.loadState is LoadState.Error,
                        )
                        scheduleLoadMore()
                    }
                }
            }
        }
    }

    companion object {
        fun newInstance(
            tag: NOVEL_TAG,
            extraArgs: MutableMap<String, Any?>? = null,
        ) = NovelListFragment().apply {
            this.novelTag = tag.name
            this.extraArgs = extraArgs
        }
    }
}

internal fun PagerState<*>.isEmptyFollowPage(tag: NOVEL_TAG): Boolean =
    tag == NOVEL_TAG.Follow && loadState == LoadState.End && items.isEmpty()
