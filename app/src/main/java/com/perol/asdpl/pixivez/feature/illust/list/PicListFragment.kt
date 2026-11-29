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

package com.perol.asdpl.pixivez.feature.illust.list

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.DatePickerDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.Glide
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentListFabBinding
import com.perol.asdpl.pixivez.databinding.HeaderFilterBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import com.perol.asdpl.pixivez.feature.home.trend.CalendarViewModel
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.user.TagsShowDialog
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.networks.NetworkRecovery
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.BounceEdgeEffectFactory
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

open class PicListFragment : Fragment() {
    companion object {
        fun newInstance(source: ListSource) =
            PicListFragment().apply {
                sourceArgument = source
            }
    }

    private var sourceArgument: ListSource by argument()
    protected open val initialSource: ListSource get() = sourceArgument

    private val sharedRankFilter: FilterViewModel by viewModels({ requireParentFragment() })
    protected open val viewModel: PicListViewModel by viewModels {
        viewModelFactory {
            initializer {
                if (initialSource is ListSource.Rank) {
                    PicListViewModel(initialSource, sharedRankFilter)
                } else {
                    PicListViewModel(initialSource)
                }
            }
        }
    }
    protected val filterModel get() = viewModel.filters

    private var _binding: FragmentListFabBinding? = null
    private var _headerBinding: HeaderFilterBinding? = null
    protected val binding get() = requireNotNull(_binding)
    protected val headerBinding get() = requireNotNull(_headerBinding)
    private lateinit var gridAdapter: IllustGridAdapter
    protected open val animateGridEntries = false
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
        gridAdapter.selectionTracker = null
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

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        filterModel.spanNum = 2 * resources.configuration.orientation
        filterModel.updateBlocked(BlockViewModel.getBlockTagString(), BlockViewModel.getBlockUIDs())
        setupSelectionControls()
        val grid = workGrid
        val glide = Glide.with(this)
        grid.apply {
            layoutManager =
                StaggeredGridLayoutManager(
                    filterModel.spanNum,
                    StaggeredGridLayoutManager.VERTICAL,
                ).apply { gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE }
            edgeEffectFactory = BounceEdgeEffectFactory()
            setHasFixedSize(true)
            setItemViewCacheSize(12)
            (itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
            addOnScrollListener(
                object : RecyclerView.OnScrollListener() {
                    override fun onScrollStateChanged(
                        recyclerView: RecyclerView,
                        newState: Int,
                    ) {
                        if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                            glide.resumeRequests()
                        } else {
                            glide.pauseRequests()
                        }
                    }
                },
            )
        }
        gridAdapter =
            IllustGridAdapter(
                filterModel.gridConfig,
                glide,
                onOpenWork = ::openWork,
                onOpenAuthor = { authorView, user ->
                    UserMActivity.start(requireContext(), user, transitionOptions(authorView))
                },
                slideIn = animateGridEntries,
            )
        val header =
            SingleViewAdapter(
                LinearLayout(requireContext()).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(headerBinding.root)
                },
            )
        val footer = PagerFooterAdapter { viewModel.loadMore(manual = true) }
        grid.adapter = ConcatAdapter(header, gridAdapter, footer)
        selection =
            WorkListSelection(grid, gridAdapter, header.itemCount) { ids, count ->
                viewModel.replaceSelection(ids)
                updateSelectionControls(count)
            }.also { gridAdapter.selectionTracker = it.tracker }
        val checkMore =
            grid.loadMoreNearEnd(
                canLoad = {
                    viewLifecycleOwnerLiveData.value
                        ?.lifecycle
                        ?.currentState
                        ?.isAtLeast(Lifecycle.State.STARTED) == true &&
                        !gridAdapter.hasPendingRows &&
                        viewModel.canAutoLoad &&
                        viewModel.pageState.value.let { it.loadState == LoadState.Idle && it.nextUrl != null }
                },
                loadMore = { viewModel.loadMore() },
            )

        FlowEventBus.observe<Event.BlockTagsChanged>(viewLifecycleOwner) {
            filterModel.updateBlockTags(it.blockTags)
        }
        FlowEventBus.observe<Event.BlockUsersChanged>(viewLifecycleOwner) {
            filterModel.updateBlockUsers(it.blockUsers)
        }
        headerBinding.imgBtnConfig.setOnLongClickListener {
            viewModel.toggleAutoLoad()
            Toasty.show(if (viewModel.canAutoLoad) R.string.loading else R.string.all_stop)
            true
        }
        headerBinding.imgBtnConfig.setOnClickListener {
            showFilterDialog(
                requireContext(),
                this,
                filterModel,
                layoutInflater,
                (grid.layoutManager as StaggeredGridLayoutManager).spanCount,
            )
        }
        configSourceControls()
        binding.swipeRefreshLayout.setOnChildScrollUpCallback { _, _ -> workGrid.canScrollVertically(-1) }
        binding.swipeRefreshLayout.setOnRefreshListener { requestFirstLoad() }
        view.findViewById<View>(R.id.list_state_retry).setOnClickListener {
            if (viewModel.pageState.value.loadState is LoadState.Error) {
                viewModel.retry()
            } else {
                requestFirstLoad()
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.pageState,
                    viewModel.visibleItems,
                    viewModel.autoLoad,
                ) { page, rows, _ ->
                    page to rows
                }.collect { (page, rows) ->
                    render(page, rows)
                    footer.render(page, hasItems = rows.isNotEmpty())
                    gridAdapter.submitRows(rows) {
                        if (grid.adapter != null) {
                            val selected = viewModel.selectedIds.value
                            if (selected.isNotEmpty()) {
                                val current = rows.mapNotNullTo(HashSet(), WorkRow::selectionId)
                                viewModel.replaceSelection(selected.intersect(current))
                            }
                            restoreSelection()
                            checkMore()
                        }
                    }
                    checkMore()
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                NetworkRecovery.events.collect {
                    if ((viewModel.pageState.value.loadState as? LoadState.Error)?.isFirstPage == true &&
                        viewModel.pageState.value.items
                            .isEmpty()
                    ) {
                        requestFirstLoad()
                    }
                }
            }
        }
    }

    private fun render(
        page: PagerState<Illust>,
        rows: List<WorkRow>,
    ) {
        binding.swipeRefreshLayout.isRefreshing =
            viewModel.selectedIds.value.isEmpty() &&
            page.loadState == LoadState.LoadingFirst
        val message =
            if (rows.isNotEmpty()) {
                null
            } else {
                when (page.loadState) {
                    LoadState.LoadingFirst -> R.string.loading
                    is LoadState.Error -> R.string.list_load_failed
                    LoadState.End -> R.string.list_empty
                    else -> null
                }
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

    @SuppressLint("SetTextI18n")
    private fun updateHeader(
        page: PagerState<Illust>,
        rows: List<WorkRow>,
    ) {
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
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                calendar.picDateShare.collect { date ->
                    val source = viewModel.source as ListSource.Rank
                    if (source.date != date) viewModel.refresh(source.copy(date = date))
                }
            }
        }
        headerBinding.imgBtnR.apply {
            setText(R.string.choose_date)
            setIconResource(R.drawable.ic_calendar)
            setTextColor(
                AppCompatResources.getColorStateList(
                    requireContext(),
                    com.google.android.material.R.color.mtrl_tabs_icon_color_selector_colored,
                ),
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
                    ymd.year,
                    ymd.month,
                    ymd.day,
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

    internal fun updateGridLayout(spanCount: Int) {
        val manager = workGrid.layoutManager as StaggeredGridLayoutManager
        val config = filterModel.gridConfig
        if (manager.spanCount == spanCount && gridAdapter.config == config) return
        workGrid.stopScroll()
        manager.spanCount = spanCount
        gridAdapter.config = config
    }

    protected fun prependWorkHeader(view: View) {
        (headerBinding.root.parent as LinearLayout).addView(view, 0)
    }

    private fun transitionOptions(view: View?) =
        if (view != null && appSettings.animation) {
            ActivityOptions
                .makeSceneTransitionAnimation(
                    requireActivity(),
                    view,
                    "shared_element_container",
                ).toBundle()
        } else {
            null
        }

    private fun openWork(
        view: View?,
        clicked: Illust,
    ) {
        val ids = gridAdapter.currentList.map { it.illust.id }.toIntArray()
        val index = ids.indexOf(clicked.id)
        if (index < 0) return
        PictureActivity.start(
            requireContext(),
            ids,
            index,
            viewModel.detailPagerKey(),
            options = transitionOptions(view),
        )
    }

    private fun setupSelectionControls() {
        selectionBack =
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, false) {
                clearSelection()
            }
        binding.workSelectionBar.setNavigationOnClickListener { clearSelection() }
        binding.workSelectionBar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.selection_download -> downloadSelected()
                R.id.selection_bookmark -> bookmarkSelected()
                R.id.selection_view ->
                    viewModel.selectedWorks().singleOrNull()?.let {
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
            }.show()
    }

    private fun bookmarkSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return

        fun applyBookmarks(target: Boolean?) {
            works.forEach { work ->
                val bookmark = target ?: !work.is_bookmarked
                if (bookmark != work.is_bookmarked) {
                    if (bookmark) {
                        InteractionUtil.like(work) { viewModel.refreshVisibility() }
                    } else {
                        InteractionUtil.unlike(work) { viewModel.refreshVisibility() }
                    }
                }
            }
        }
        when {
            works.all { it.is_bookmarked } -> applyBookmarks(false)
            works.none { it.is_bookmarked } -> applyBookmarks(true)
            else ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.bookmark)
                    .setMessage(resources.getQuantityString(R.plurals.work_selection_count, works.size, works.size))
                    .setPositiveButton(R.string.bookmark) { _, _ -> applyBookmarks(true) }
                    .setNeutralButton(R.string.dislike) { _, _ -> applyBookmarks(false) }
                    .setNegativeButton(R.string.flip) { _, _ -> applyBookmarks(null) }
                    .show()
        }
    }
}
