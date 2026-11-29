package com.perol.asdpl.pixivez.feature.search

import android.view.View
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.illust.list.ListSource
import com.perol.asdpl.pixivez.feature.illust.list.PicListFragment
import com.perol.asdpl.pixivez.feature.illust.list.PicListViewModel
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.Page
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.Calendar

class SearchResultFragment : PicListFragment() {
    private var keyword: String by argument()
    override val initialSource get() = ListSource.Search(keyword)
    override val viewModel: SearchResultViewModel by viewModels(
        ownerProducer = { requireActivity() },
        factoryProducer = { SearchResultViewModel.factory(keyword) },
    )

    override fun configSourceControls() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.openWork.collect { PictureActivity.start(requireContext(), it) }
            }
        }
        headerBinding.imgBtnR.setText(R.string.sort_by)
        headerBinding.imgBtnR.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setSingleChoiceItems(R.array.sort, viewModel.sort) { _, index ->
                    if (index != viewModel.sort) {
                        viewModel.sort = index
                        viewModel.search()
                    }
                }
            }
        }
        binding.fab.visibility = View.VISIBLE
        binding.fab.setOnClickListener {
            val terms =
                bookmarkThresholds
                    .map {
                        when (it) {
                            -1 -> "$keyword 000"
                            0 -> "$keyword users入り"
                            else -> "$keyword ${it}users入り"
                        }
                    }.toTypedArray()
            MaterialAlertDialogBuilder(requireActivity())
                .setTitle("users入り")
                .setItems(terms) { _, which ->
                    viewModel.search(terms[which])
                    workGrid.scrollToPosition(0)
                }.show()
        }
    }

    override fun requestFirstLoad() = viewModel.search()

    companion object {
        private val bookmarkThresholds = intArrayOf(50000, 30000, 20000, 10000, 5000, 1000, 500, 250, 100, 0, -1)

        fun newInstance(word: String) =
            SearchResultFragment().apply {
                keyword = word
            }
    }
}

fun Calendar?.generateDateString(): String? =
    this?.run {
        "${get(Calendar.YEAR)}-${get(Calendar.MONTH) + 1}-${get(Calendar.DATE)}"
    }

class SearchResultViewModel(
    keyword: String,
) : PicListViewModel(ListSource.Search(keyword)) {
    companion object {
        fun factory(keyword: String) =
            viewModelFactory {
                initializer { SearchResultViewModel(keyword) }
            }

        private val sortOptions = listOf("date_desc", "date_asc", "popular_desc")
        private val searchTargets = listOf("partial_match_for_tags", "exact_match_for_tags", "title_and_caption")
    }

    var sort = 0
    var searchTarget = 0
    val startDate = MutableStateFlow<Calendar?>(null)
    val endDate = MutableStateFlow<Calendar?>(null)
    private val workId = Channel<Int>(Channel.CONFLATED)
    val openWork = workId.receiveAsFlow()

    fun search(query: String = (source as ListSource.Search).query) {
        val start = startDate.value
        val end = endDate.value
        if (start != null && end != null && start.timeInMillis >= end.timeInMillis) {
            startDate.value = null
            endDate.value = null
        }
        refresh(
            ListSource.Search(
                query,
                sortOptions[sort],
                searchTargets[searchTarget],
                startDate.value.generateDateString(),
                endDate.value.generateDateString(),
            ),
        )
    }

    override fun onFirstPageLoaded(page: Page<Illust>) {
        if (page.items.isEmpty()) {
            (source as ListSource.Search).query.toIntOrNull()?.let { workId.trySend(it) }
        }
    }
}
