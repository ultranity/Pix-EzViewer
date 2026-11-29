/*
 * MIT License
 *
 * Copyright (c) 2023 Ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.core

import android.annotation.SuppressLint
import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.children
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.core.paging.LoadState
import com.perol.asdpl.pixivez.core.paging.PagerState
import com.perol.asdpl.pixivez.core.paging.renderPagerFooter
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentListFabBinding
import com.perol.asdpl.pixivez.databinding.HeaderFilterBinding
import com.perol.asdpl.pixivez.networks.NetworkRecovery
import com.perol.asdpl.pixivez.objects.DataHolder
import com.perol.asdpl.pixivez.objects.ToastQ
import com.perol.asdpl.pixivez.objects.argument
import com.perol.asdpl.pixivez.services.Event
import com.perol.asdpl.pixivez.services.FlowEventBus
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.ui.FragmentActivity
import com.perol.asdpl.pixivez.ui.home.trend.CalendarViewModel
import com.perol.asdpl.pixivez.ui.pic.PictureActivity
import com.perol.asdpl.pixivez.ui.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.user.TagsShowDialog
import com.perol.asdpl.pixivez.view.BounceEdgeEffectFactory
import com.perol.asdpl.pixivez.view.SafeStaggeredGridLayoutManager
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

open class PicListFragment : Fragment() {
    companion object {
        fun newInstance(source: ListSource) = PicListFragment().apply {
            sourceArgument = source
        }
    }

    private var sourceArgument: ListSource by argument()
    protected open val initialSource: ListSource get() = sourceArgument

    private val sharedRankFilter: FilterViewModel by viewModels({ requireParentFragment() })
    protected open val viewModel: PicListViewModel by viewModels {
        viewModelFactory {
            initializer {
                if (initialSource is ListSource.Rank) PicListViewModel(initialSource, sharedRankFilter)
                else PicListViewModel(initialSource)
            }
        }
    }
    protected val filterModel get() = viewModel.filters

    private var _binding: FragmentListFabBinding? = null
    private var _headerBinding: HeaderFilterBinding? = null
    protected val binding get() = requireNotNull(_binding)
    protected val headerBinding get() = requireNotNull(_headerBinding)
    private lateinit var picListAdapter: PicListAdapter
    protected val listAdapter get() = picListAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentListFabBinding.inflate(inflater, container, false)
        _headerBinding = HeaderFilterBinding.inflate(inflater)
        return binding.root
    }

    override fun onDestroyView() {
        binding.recyclerview.adapter = null
        super.onDestroyView()
        _binding = null
        _headerBinding = null
    }

    override fun onPause() {
        // Stop the staggered grid's fling before a hidden tab receives list updates.
        _binding?.recyclerview?.stopScroll()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        filterModel.publishFilter()
        viewModel.refreshVisibility()
        if (viewModel.pageState.value.loadState == LoadState.Idle &&
            viewModel.pageState.value.nextUrl == null
        ) {
            requestFirstLoad()
        }
    }

    protected open fun requestFirstLoad() = viewModel.refresh()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        filterModel.spanNum = 2 * resources.configuration.orientation
        filterModel.updateBlocked(BlockViewModel.getBlockTagString(), BlockViewModel.getBlockUIDs())
        binding.recyclerview.layoutManager = SafeStaggeredGridLayoutManager(
            filterModel.spanNum, StaggeredGridLayoutManager.VERTICAL,
        )
        binding.recyclerview.edgeEffectFactory = BounceEdgeEffectFactory()
        configAdapter(renew = false)

        FlowEventBus.observe<Event.BlockTagsChanged>(viewLifecycleOwner) {
            filterModel.updateBlockTags(it.blockTags)
        }
        FlowEventBus.observe<Event.BlockUsersChanged>(viewLifecycleOwner) {
            filterModel.updateBlockUsers(it.blockUsers)
        }
        headerBinding.imgBtnConfig.setOnLongClickListener {
            viewModel.toggleAutoLoad()
            ToastQ.post(if (viewModel.canAutoLoad) R.string.loading else R.string.all_stop)
            true
        }
        headerBinding.imgBtnConfig.setOnClickListener {
            showFilterDialog(
                requireContext(),
                this,
                filterModel,
                layoutInflater,
                binding.recyclerview.layoutManager as StaggeredGridLayoutManager,
            ).apply {
                if (initialSource !is ListSource.Collect) {
                    neutralButton(R.string.download) {
                        val page = viewModel.pageState.value
                        DataHolder.dataListRef = page.items
                        DataHolder.nextUrlRef = page.nextUrl
                        FragmentActivity.start(requireContext(), ListSource.Collect.tag)
                    }
                }
            }
        }
        configSourceControls()
        binding.swipeRefreshLayout.setOnRefreshListener { requestFirstLoad() }
        view.findViewById<View>(R.id.list_state_retry).setOnClickListener {
            if (viewModel.pageState.value.loadState is LoadState.Error) viewModel.retry()
            else requestFirstLoad()
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.pageState,
                    viewModel.visibleItems,
                    viewModel.selectedIds,
                    viewModel.autoLoad,
                ) { page, visible, selected, _ ->
                    val rows = if (selected.isEmpty()) visible else visible.map {
                        it.copy(selected = it.illust.id.toLong() in selected)
                    }
                    page to rows
                }.collect { (page, rows) -> render(page, rows) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                NetworkRecovery.events.collect {
                    if ((viewModel.pageState.value.loadState as? LoadState.Error)?.isFirstPage == true
                        && viewModel.pageState.value.items.isEmpty()
                    ) {
                        requestFirstLoad()
                    }
                }
            }
        }
    }

    private fun render(page: PagerState<Illust>, rows: List<WorkRow>) {
        binding.swipeRefreshLayout.isRefreshing = page.loadState == LoadState.LoadingFirst
        val adapter = picListAdapter
        adapter.isAutoLoadMore = viewModel.canAutoLoad && page.loadState == LoadState.Idle
        adapter.submitRows(rows) {
            if (_binding != null && binding.recyclerview.adapter === adapter) {
                renderFooter(adapter, viewModel.pageState.value)
            }
        }
        val message = if (rows.isNotEmpty()) null else when (page.loadState) {
            LoadState.LoadingFirst -> R.string.loading
            is LoadState.Error -> R.string.list_load_failed
            LoadState.End -> R.string.list_empty
            else -> null
        }
        val stateView = binding.root.findViewById<View>(R.id.list_state)
        stateView.visibility = if (message == null) View.GONE else View.VISIBLE
        if (message != null) {
            val loading = page.loadState == LoadState.LoadingFirst
            stateView.findViewById<View>(R.id.list_state_loading).visibility =
                if (loading) View.VISIBLE else View.GONE
            stateView.findViewById<TextView>(R.id.list_state_message).setText(message)
            stateView.findViewById<View>(R.id.list_state_retry).visibility =
                if (loading) View.GONE else View.VISIBLE
        }
        updateHeader(page, rows)
    }

    private fun renderFooter(adapter: PicListAdapter, page: PagerState<Illust>) {
        adapter.isAutoLoadMore = viewModel.canAutoLoad && page.loadState == LoadState.Idle
        adapter.renderPagerFooter(page)
    }

    @SuppressLint("SetTextI18n")
    protected open fun updateHeader(page: PagerState<Illust>, rows: List<WorkRow>) {
        headerBinding.imgBtnConfig.text = "${rows.size}/${page.items.size}"
    }

    protected open fun configSourceControls() {
        when (val source = viewModel.source) {
            is ListSource.UserBookmark -> configureBookmarks(source)
            is ListSource.Rank -> configureRanking()
            is ListSource.MyFollow -> configureFollow(source)
            else -> headerBinding.imgBtnR.visibility = View.GONE
        }
    }

    private fun configureBookmarks(source: ListSource.UserBookmark) {
        fun showRestrict(restrict: String) {
            headerBinding.imgBtnR.setText(if (restrict == "public") R.string.publics else R.string.privates)
        }
        showRestrict(source.restrict)
        childFragmentManager.setFragmentResultListener(TagsShowDialog.RESULT_KEY, viewLifecycleOwner) { _, result ->
            val tag = requireNotNull(result.getString(TagsShowDialog.RESULT_TAG))
            val restrict = requireNotNull(result.getString(TagsShowDialog.RESULT_RESTRICT))
            showRestrict(restrict)
            viewModel.refresh(source.copy(restrict = restrict, bookmarkTag = tag))
        }
        headerBinding.imgBtnR.setOnClickListener {
            val current = viewModel.source as ListSource.UserBookmark
            val tab = if (current.restrict == "public") 0 else 1
            TagsShowDialog.newInstance(source.userId, tab).show(childFragmentManager)
        }
    }

    private fun configureRanking() {
        val calendar: CalendarViewModel by viewModels({ requireParentFragment() })
        calendar.picDateShare.observe(viewLifecycleOwner) { date ->
            val source = viewModel.source as ListSource.Rank
            if (source.date != date) viewModel.refresh(source.copy(date = date))
        }
        headerBinding.imgBtnR.apply {
            setText(R.string.choose_date)
            setIconResource(R.drawable.ic_calendar)
            setTextColor(
                AppCompatResources.getColorStateList(
                    requireContext(),
                    com.google.android.material.R.color.mtrl_tabs_icon_color_selector_colored,
                )
            )
            setOnClickListener {
                val dateNow = calendar.getDateStr()
                val ymd = calendar.ymd
                DatePickerDialog(
                    requireContext(),
                    { _, year, month, day ->
                        ymd.setDate(year, month, day)
                        calendar.picDateShare.value = ymd.toStr().takeUnless { it == dateNow }
                    },
                    ymd.year, ymd.month, ymd.day,
                ).also { it.datePicker.maxDate = System.currentTimeMillis() }.show()
            }
        }
    }

    private fun configureFollow(source: ListSource.MyFollow) {
        val restrictTypes = resources.getStringArray(R.array.restrict_type)
        headerBinding.imgBtnR.text = restrictTypes[source.restrict.ordinal]
        headerBinding.imgBtnR.setOnClickListener {
            val current = viewModel.source as ListSource.MyFollow
            MaterialDialogs(requireContext()).show {
                setSingleChoiceItems(restrictTypes, current.restrict.ordinal) { _, index ->
                    val restrict = Restrict.entries[index]
                    if (restrict != current.restrict) {
                        headerBinding.imgBtnR.text = restrictTypes[index]
                        viewModel.refresh(current.copy(restrict = restrict))
                    }
                }
            }
        }
    }

    internal fun sortBy(sort: LocalSort) = viewModel.sortBy(sort)

    protected open fun createAdapter(): PicListAdapter = filterModel.getAdapter()

    open fun configAdapter(renew: Boolean = true) {
        val headers = if (renew) {
            picListAdapter.headerLayout?.children?.toList().orEmpty().also {
                picListAdapter.removeAllHeaderView()
            }
        } else {
            listOf(headerBinding.root)
        }
        val adapter = createAdapter()
        picListAdapter = adapter
        headers.forEach { adapter.addHeaderView(it) }
        adapter.onOpenWork = { view, clicked ->
            val current = viewModel.visibleItems.value.map { it.illust }
            // A row can still be on screen while DiffUtil removes it.
            val index = current.indexOfFirst { it.id == clicked.id }
            if (index >= 0) {
                DataHolder.setIllustList(current)
                val options = if (PxEZApp.animationEnable) adapter.viewPicsOptions(view, clicked) else null
                PictureActivity.start(requireContext(), clicked.id, index, options = options)
            }
        }
        var manualRequest = false
        adapter.setOnManualLoadMoreListener { manualRequest = true }
        adapter.setOnLoadMoreListener {
            val manual = manualRequest
            manualRequest = false
            if (adapter === picListAdapter && _binding != null &&
                viewLifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            ) {
                if (!viewModel.loadMore(manual)) {
                    renderFooter(adapter, viewModel.pageState.value)
                }
            }
        }
        binding.recyclerview.adapter = adapter
        val visible = viewModel.visibleItems.value
        val selected = viewModel.selectedIds.value
        render(viewModel.pageState.value, visible.map { it.copy(selected = it.illust.id.toLong() in selected) })
    }
}
