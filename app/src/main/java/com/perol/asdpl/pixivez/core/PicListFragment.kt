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
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.core.paging.LoadState
import com.perol.asdpl.pixivez.core.paging.PagerState
import com.perol.asdpl.pixivez.core.paging.renderPagerFooter
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentListFabBinding
import com.perol.asdpl.pixivez.databinding.HeaderFilterBinding
import com.perol.asdpl.pixivez.networks.NetworkRecovery
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.ToastQ
import com.perol.asdpl.pixivez.objects.argument
import com.perol.asdpl.pixivez.services.Event
import com.perol.asdpl.pixivez.services.FlowEventBus
import com.perol.asdpl.pixivez.services.Works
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
    protected val workGrid: RecyclerView get() = binding.workGridContainer.findViewById(R.id.recyclerview)
    private var selection: WorkListSelection? = null
    private lateinit var selectionBack: OnBackPressedCallback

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
        selection?.close()
        selection = null
        picListAdapter.selectionTracker = null
        workGrid.adapter = null
        super.onDestroyView()
        _binding = null
        _headerBinding = null
    }

    override fun onPause() {
        // Stop the staggered grid's fling before a hidden tab receives list updates.
        selectionBack.isEnabled = false
        workGrid.stopScroll()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        updateSelectionControls()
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
        workGrid.layoutManager = SafeStaggeredGridLayoutManager(
            filterModel.spanNum, StaggeredGridLayoutManager.VERTICAL,
        )
        workGrid.edgeEffectFactory = BounceEdgeEffectFactory()
        setupSelectionControls()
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
                workGrid.layoutManager as StaggeredGridLayoutManager,
            )
        }
        configSourceControls()
        binding.swipeRefreshLayout.setOnChildScrollUpCallback { _, _ -> workGrid.canScrollVertically(-1) }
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
                    viewModel.autoLoad,
                ) { page, rows, _ ->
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
        binding.swipeRefreshLayout.isRefreshing =
            viewModel.selectedIds.value.isEmpty() && page.loadState == LoadState.LoadingFirst
        val adapter = picListAdapter
        adapter.isAutoLoadMore = viewModel.canAutoLoad && page.loadState == LoadState.Idle
        adapter.submitRows(rows) {
            if (_binding != null && workGrid.adapter === adapter) {
                val selected = viewModel.selectedIds.value
                if (selected.isNotEmpty()) {
                    val current = rows.mapNotNullTo(HashSet(), WorkRow::selectionId)
                    viewModel.replaceSelection(selected.intersect(current))
                }
                restoreSelection()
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
    private fun updateHeader(page: PagerState<Illust>, rows: List<WorkRow>) {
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

    internal fun configAdapter(renew: Boolean = true) {
        val headers = if (renew) {
            picListAdapter.headerLayout?.children?.toList().orEmpty().also {
                picListAdapter.removeAllHeaderView()
            }
        } else {
            listOf(headerBinding.root)
        }
        val adapter = filterModel.getAdapter()
        picListAdapter = adapter
        headers.forEach { adapter.addHeaderView(it) }
        adapter.onOpenWork = ::openWork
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
        val grid = if (renew) replaceWorkGrid() else workGrid
        (grid.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        grid.adapter = adapter
        selection = WorkListSelection(grid, adapter) { ids, count ->
            viewModel.replaceSelection(ids)
            updateSelectionControls(count)
        }.also { adapter.selectionTracker = it.tracker }
        render(viewModel.pageState.value, viewModel.visibleItems.value)
    }

    private fun replaceWorkGrid(): RecyclerView {
        // SelectionTracker binds to one RecyclerView and one adapter for its lifetime.
        val old = workGrid
        val parent = binding.workGridContainer
        val manager = old.layoutManager
        val position = manager?.onSaveInstanceState()
        selection?.close()
        old.adapter = null
        old.layoutManager = null
        parent.removeView(old)
        return RecyclerView(requireContext()).apply {
            id = R.id.recyclerview
            background = old.background?.constantState?.newDrawable(resources)
            layoutManager = manager
            edgeEffectFactory = BounceEdgeEffectFactory()
            if (position != null) manager?.onRestoreInstanceState(position)
            parent.addView(this, old.layoutParams)
        }
    }

    private fun openWork(view: View?, clicked: Illust) {
        val ids = viewModel.visibleItems.value.map { it.illust.id }.toIntArray()
        val index = ids.indexOf(clicked.id)
        // A row can still be on screen while DiffUtil removes it.
        if (index < 0) return
        val options = if (view != null && appSettings.animation) {
            picListAdapter.viewPicsOptions(view, clicked)
        } else null
        PictureActivity.start(requireContext(), ids, index, viewModel.detailPagerKey(), options = options)
    }

    private fun setupSelectionControls() {
        selectionBack = requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, false) {
            clearSelection()
        }
        binding.workSelectionBar.setNavigationOnClickListener { clearSelection() }
        binding.workSelectionBar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.selection_download -> downloadSelected()
                R.id.selection_bookmark -> bookmarkSelected()
                R.id.selection_view -> viewModel.selectedWorks().singleOrNull()?.let {
                    clearSelection()
                    openWork(null, it)
                }
                R.id.selection_all -> {
                    viewModel.selectAll()
                    restoreSelection()
                }
                R.id.selection_invert -> {
                    viewModel.invertSelection()
                    restoreSelection()
                }
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
    }

    private fun clearSelection() {
        selection?.tracker?.clearSelection()
        viewModel.replaceSelection(emptySet())
        updateSelectionControls()
    }

    private fun restoreSelection() {
        selection?.restore(viewModel.selectedIds.value)
        updateSelectionControls()
    }

    private fun updateSelectionControls(count: Int = viewModel.selectedIds.value.size) {
        val selecting = count > 0
        selectionBack.isEnabled = isResumed && selecting
        binding.swipeRefreshLayout.isEnabled = !selecting
        binding.workSelectionBar.apply {
            isVisible = selecting
            if (selecting) title = resources.getQuantityString(R.plurals.work_selection_count, count, count)
            menu.findItem(R.id.selection_view).isVisible = count == 1 && appSettings.collectMode == 2
        }
    }

    private fun downloadSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.download)
            .setMessage(resources.getQuantityString(R.plurals.work_selection_count, works.size, works.size))
            .setPositiveButton(R.string.ok) { _, _ ->
                requireContext().withDownloadRoot { Works.downloadAll(works) }
            }
            .show()
    }

    private fun bookmarkSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return
        fun applyBookmarks(target: Boolean?) {
            works.forEach { work ->
                val bookmark = target ?: !work.is_bookmarked
                if (bookmark != work.is_bookmarked) {
                    if (bookmark) InteractionUtil.like(work) { viewModel.refreshVisibility() }
                    else InteractionUtil.unlike(work) { viewModel.refreshVisibility() }
                }
            }
        }
        when {
            works.all { it.is_bookmarked } -> applyBookmarks(false)
            works.none { it.is_bookmarked } -> applyBookmarks(true)
            else -> MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.bookmark)
                .setMessage(resources.getQuantityString(R.plurals.work_selection_count, works.size, works.size))
                .setPositiveButton(R.string.bookmark) { _, _ -> applyBookmarks(true) }
                .setNeutralButton(R.string.dislike) { _, _ -> applyBookmarks(false) }
                .setNegativeButton(R.string.flip) { _, _ -> applyBookmarks(null) }
                .show()
        }
    }
}
