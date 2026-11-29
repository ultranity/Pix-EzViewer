package com.perol.asdpl.pixivez.feature.search

import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.feature.illust.list.ListSource
import com.perol.asdpl.pixivez.feature.illust.list.PicListFragment
import com.perol.asdpl.pixivez.feature.illust.list.PicListViewModel
import com.perol.asdpl.pixivez.ui.common.paging.Page
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class SearchResultFragment : PicListFragment() {
    private val resultHost get() = requireActivity() as SearchResultActivity
    override val initialSource get() = resultHost.workRequest.toListSource()
    override val showListHeader = false
    override val viewModel: SearchResultViewModel by viewModels {
        viewModelFactory { initializer { SearchResultViewModel(initialSource) } }
    }

    override fun configSourceControls() {
        resultHost.bindLocalFilter(::openLocalFilter, ::toggleAutoLoad)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                resultHost.workRequests.collect { request ->
                    val source = request.toListSource()
                    if (viewModel.source != source) {
                        workGrid.stopScroll()
                        workGrid.scrollToPosition(0)
                        viewModel.refresh(source)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                viewModel.openWork.collect { id ->
                    if (resultHost.workRequest.word.toIntOrNull() == id) startWorkDetail(intArrayOf(id), 0)
                }
            }
        }
    }

    override fun updateFilterCount(
        visible: Int,
        loaded: Int,
    ) {
        resultHost.renderLocalFilter(visible, loaded)
    }
}

private fun SearchRequest.toListSource() = ListSource.Search(word, sort, target, startDate, endDate, preview, previewDuration)

class SearchResultViewModel(
    source: ListSource.Search,
) : PicListViewModel(source) {
    private val workId = Channel<Int>(Channel.CONFLATED)
    val openWork = workId.receiveAsFlow()

    override fun onFirstPageLoaded(page: Page<Illust>) {
        if (page.items.isEmpty()) {
            (source as ListSource.Search).query.toIntOrNull()?.let { workId.trySend(it) }
        }
    }
}
