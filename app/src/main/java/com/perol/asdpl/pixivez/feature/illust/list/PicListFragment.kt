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
import android.app.DatePickerDialog
import android.content.Context
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK
import androidx.core.view.doOnLayout
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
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
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentListFabBinding
import com.perol.asdpl.pixivez.databinding.HeaderFilterBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.home.MainActivity
import com.perol.asdpl.pixivez.feature.home.trend.CalendarViewModel
import com.perol.asdpl.pixivez.feature.illust.ListWorkActionFab
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.illust.WORK_ACTION_TRANSITION
import com.perol.asdpl.pixivez.feature.illust.WorkActionFabMenu
import com.perol.asdpl.pixivez.feature.illust.actionLabel
import com.perol.asdpl.pixivez.feature.illust.springForce
import com.perol.asdpl.pixivez.feature.search.SearchResultActivity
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
import kotlinx.coroutines.awaitCancellation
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
    protected open val showListHeader = true
    protected open val animateGridEntries = false
    protected val workGrid: RecyclerView get() = binding.workGridContainer.findViewById(R.id.recyclerview)
    private var selection: WorkListSelection? = null
    private lateinit var selectionBack: OnBackPressedCallback
    private var selectionToolbarShowing = false
    private var selectionToolbarAnimation: SpringAnimation? = null
    private var workGridBottomPadding = 0
    private var mainListBottomInset = 0
    private var _workActionUndo: WorkActionUndo? = null
    private val workActionUndo get() = requireNotNull(_workActionUndo)

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentListFabBinding.inflate(inflater, container, false)
        _headerBinding = HeaderFilterBinding.inflate(inflater)
        selectionToolbarShowing = false
        selectionToolbarAnimation = null
        return binding.root
    }

    override fun onDestroyView() {
        selectionToolbarShowing = false
        selectionToolbarAnimation?.cancel()
        selectionToolbarAnimation = null
        selection?.close()
        selection = null
        gridAdapter.selectionTracker = null
        workGrid.adapter = null
        super.onDestroyView()
        _binding = null
        _headerBinding = null
        _workActionUndo = null
        workGridBottomPadding = 0
        mainListBottomInset = 0
    }

    override fun onPause() {
        // Stop the staggered grid's fling before a hidden tab receives list updates.
        selectionBack.isEnabled = false
        workActionUndo.dismiss()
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
        filterModel.spanNum = requireContext().workGridColumns()
        viewModel.refreshBlockFilters()
        val owner = viewLifecycleOwner
        _workActionUndo =
            WorkActionUndo(binding.coordinatorlayout) {
                owner.lifecycle.currentState == Lifecycle.State.RESUMED
            }
        setupSelectionControls()
        setupQuickAction()
        pinFloatingButtonsToViewport()
        val grid = workGrid
        workGridBottomPadding = grid.paddingBottom
        (activity as? MainActivity)?.bindMainList(grid, viewLifecycleOwner) { inset ->
            mainListBottomInset = inset
            updateWorkGridBottomPadding()
        }
        (activity as? SearchResultActivity)?.bindList(
            SearchResultActivity.WORKS,
            grid,
            binding.swipeRefreshLayout,
            owner,
        ) { inset ->
            mainListBottomInset = inset
            updateWorkGridBottomPadding()
        }
        val glide = Glide.with(this)
        grid.apply {
            layoutManager =
                StaggeredGridLayoutManager(
                    filterModel.spanNum,
                    StaggeredGridLayoutManager.VERTICAL,
                ).apply { gapStrategy = StaggeredGridLayoutManager.GAP_HANDLING_NONE }
            edgeEffectFactory = BounceEdgeEffectFactory()
            setHasFixedSize(true)
            setItemViewCacheSize(20)
            (itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        }
        gridAdapter =
            IllustGridAdapter(
                glide,
                onOpenWork = ::openWork,
                onOpenAuthor = { authorView, user ->
                    UserMActivity.start(requireContext(), user, transitionOptions(authorView))
                },
                isSelecting = { viewModel.selecting.value },
                onSelectWork = { work ->
                    workGrid.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    startSelection()
                    selection?.tracker?.select(work.id.toLong())
                },
                onBookmarkTap = { workActionUndo.bookmark(listOf(it), target = null) },
                onDownloadTap = { workActionUndo.download(listOf(it)) },
                onBookmarkDownloadFollowTap = { workActionUndo.bookmarkDownloadFollow(listOf(it)) },
                slideIn = animateGridEntries,
                singleAuthor = viewModel.source is ListSource.UserWorks,
            )
        val header = if (showListHeader) SingleViewAdapter(headerBinding.root) else null
        val footer = PagerFooterAdapter { viewModel.loadMore(manual = true) }
        grid.adapter = ConcatAdapter(listOfNotNull(header, gridAdapter, footer))
        val fastFlingThresholdPx = (resources.displayMetrics.density * 48f).toInt().coerceAtLeast(96)
        val scrollOptimizer =
            WorkListScrollOptimizer(
                glide = glide,
                adapter = gridAdapter,
                headerCount = header?.itemCount ?: 0,
                fastFlingThresholdPx = fastFlingThresholdPx,
            )
        grid.addOnScrollListener(scrollOptimizer)
        selection =
            WorkListSelection(grid, gridAdapter, header?.itemCount ?: 0, { viewModel.selecting.value }) { ids, count ->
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
        headerBinding.imgBtnConfig.setOnLongClickListener { toggleAutoLoad() }
        headerBinding.imgBtnConfig.setOnClickListener { openLocalFilter() }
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
                launch { appSettings.cardStyle.collect(gridAdapter::updateStyle) }
                launch { WorkDownloadStates.updates.collect(gridAdapter::updateDownloads) }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.listState, viewModel.autoLoad) { state, _ -> state }.collect { (page, rows) ->
                    render(page, rows)
                    gridAdapter.submitRows(rows) {
                        if (grid.adapter != null) {
                            footer.render(page, hasItems = rows.isNotEmpty())
                            val selected = viewModel.selectedIds.value
                            if (selected.isNotEmpty()) {
                                val current = rows.mapNotNullTo(HashSet(), WorkRow::selectionId)
                                viewModel.replaceSelection(selected.intersect(current))
                            }
                            restoreSelection()
                            checkMore()
                            scrollOptimizer.preloadAhead(grid)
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
            rows.isNotEmpty() &&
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
            stateView.findViewById<TextView>(R.id.list_state_message).apply {
                visibility = if (loading) View.GONE else View.VISIBLE
                if (!loading) setText(message)
            }
            stateView.findViewById<View>(R.id.list_state_retry).visibility =
                if (loading) View.GONE else View.VISIBLE
        }
        updateFilterCount(rows.size, page.items.size)
    }

    @SuppressLint("SetTextI18n")
    protected open fun updateFilterCount(
        visible: Int,
        loaded: Int,
    ) {
        headerBinding.imgBtnConfig.text = "$visible/$loaded"
        headerBinding.imgBtnConfig.contentDescription = getString(R.string.filter_settings_count, visible, loaded)
    }

    protected fun toggleAutoLoad(): Boolean {
        viewModel.toggleAutoLoad()
        Toasty.show(if (viewModel.canAutoLoad) R.string.loading else R.string.all_stop)
        return true
    }

    protected fun openLocalFilter() {
        showFilterDialog(
            requireContext(),
            this,
            filterModel,
            layoutInflater,
            (workGrid.layoutManager as StaggeredGridLayoutManager).spanCount,
            ::startSelection,
        )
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
        if (manager.spanCount == spanCount) return
        workGrid.stopScroll()
        manager.spanCount = spanCount
        onWorkGridColumnsChanged()
    }

    /** Current column count of the work grid. */
    protected val workGridSpanCount get() = (workGrid.layoutManager as StaggeredGridLayoutManager).spanCount

    /** Called after the user changed the column count; content laid out on the same columns follows it here. */
    protected open fun onWorkGridColumnsChanged() = Unit

    protected fun prependWorkHeader(view: View) {
        headerBinding.root.addView(view, 0)
    }

    private fun transitionOptions(view: View?) = view?.let { requireActivity().sharedElementOptions(it) }

    private fun openWork(
        view: View?,
        clicked: Illust,
    ) {
        val ids = gridAdapter.currentList.map { it.illust.id }.toIntArray()
        val index = ids.indexOf(clicked.id)
        if (index < 0) return
        startWorkDetail(ids, index, viewModel.detailPagerKey(), view)
    }

    protected fun startWorkDetail(
        ids: IntArray,
        index: Int,
        pagerKey: String? = null,
        sourceView: View? = null,
    ) {
        val fab = binding.workActionFab
        val shareFab = sourceView === fab && fab.isShown && fab.context.systemAnimationsEnabled()
        val options =
            when {
                shareFab -> requireActivity().sharedElementOptions(fab, WORK_ACTION_TRANSITION)
                sourceView !== fab -> transitionOptions(sourceView)
                else -> null
            }
        val spanCount = (workGrid.layoutManager as StaggeredGridLayoutManager).spanCount
        PictureActivity.start(
            requireContext(),
            ids,
            index,
            pagerKey,
            options = options,
            shareWorkAction = shareFab,
            thumbWidth = workGrid.width / spanCount,
            maxSanity = filterModel.maxSanity,
        )
    }

    private fun setupQuickAction() {
        val fab = binding.workActionFab
        val renderer = ListWorkActionFab(fab)
        val actionMenu =
            WorkActionFabMenu(
                fab,
                binding.coordinatorlayout,
                WorkAction.tapActions,
                viewLifecycleOwner,
                requireActivity().onBackPressedDispatcher,
            ) { action ->
                appSettings.listTapAction = action
                if (action == WorkAction.Select) startSelection()
            }
        fab.transitionName = WORK_ACTION_TRANSITION
        fab.setOnClickListener { actionMenu.toggle(appSettings.listTapAction) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(appSettings.listTapActionState, appSettings.showQuickActionState) { action, enabled ->
                    action to enabled
                }.collect { (action, enabled) ->
                    renderer.render(action)
                    fab.contentDescription = getString(R.string.work_quick_action_description, getString(action.actionLabel))
                    fab.isVisible = enabled && !viewModel.selecting.value
                }
            }
        }
    }

    private fun pinFloatingButtonsToViewport() {
        val viewport = binding.coordinatorlayout
        val buttons = binding.listFloatingButtons
        val toolbar = binding.workSelectionToolbar
        val searchHost = activity as? SearchResultActivity
        val bottomBar = searchHost?.searchBar ?: requireActivity().findViewById<View>(R.id.main_bottom_bar)
        val visible = Rect()
        val location = IntArray(2)
        var lastButtonsTranslation = Float.NaN
        var lastButtonsVisibility = -1
        var lastToolbarTranslation = Float.NaN
        var lastSnackbarBottom = Int.MIN_VALUE
        // Use the visible viewport, including when a collapsing header clips the pager.
        val listener =
            ViewTreeObserver.OnPreDrawListener {
                if (viewport.isShown && viewport.getLocalVisibleRect(visible)) {
                    viewport.getLocationInWindow(location)
                    val bottomInset =
                        ViewCompat
                            .getRootWindowInsets(viewport)
                            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
                            ?.bottom ?: 0
                    val viewportTop = location[1]
                    var safeBottom = viewport.rootView.height - bottomInset
                    if (bottomBar?.isShown == true) {
                        bottomBar.getLocationInWindow(location)
                        safeBottom = minOf(safeBottom, location[1])
                    }
                    val bottom = minOf(visible.bottom, safeBottom - viewportTop)
                    val translation = (bottom - viewport.height).coerceAtMost(0).toFloat()
                    if (searchHost == null) {
                        if (lastButtonsTranslation != translation) {
                            lastButtonsTranslation = translation
                            buttons.translationY = translation
                        }
                    } else {
                        val progress = searchHost.chromeProgress
                        val shownOffset =
                            requireNotNull(bottomBar).height + (bottomBar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
                        val targetTranslation = -shownOffset * (1f - progress) + buttons.height * progress
                        if (lastButtonsTranslation != targetTranslation) {
                            lastButtonsTranslation = targetTranslation
                            buttons.translationY = targetTranslation
                        }
                        val targetVisibility = if (progress == 1f) View.INVISIBLE else View.VISIBLE
                        if (lastButtonsVisibility != targetVisibility) {
                            lastButtonsVisibility = targetVisibility
                            buttons.visibility = targetVisibility
                        }
                    }
                    if (lastToolbarTranslation != translation) {
                        lastToolbarTranslation = translation
                        toolbar.translationY = translation
                    }
                    var snackbarBottom = bottom
                    if (buttons.isShown && buttons.height > 0) {
                        snackbarBottom = minOf(snackbarBottom, buttons.y.toInt())
                    }
                    if (toolbar.isShown && toolbar.height > 0) {
                        snackbarBottom = minOf(snackbarBottom, toolbar.y.toInt())
                    }
                    val clampedSnackbarBottom = snackbarBottom.coerceAtLeast(0)
                    if (lastSnackbarBottom != clampedSnackbarBottom) {
                        lastSnackbarBottom = clampedSnackbarBottom
                        workActionUndo.positionAbove(clampedSnackbarBottom)
                    }
                }
                true
            }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val observer = viewport.viewTreeObserver
                observer.addOnPreDrawListener(listener)
                try {
                    awaitCancellation()
                } finally {
                    val currentObserver = if (observer.isAlive) observer else viewport.viewTreeObserver
                    currentObserver.removeOnPreDrawListener(listener)
                }
            }
        }
    }

    private fun startSelection() {
        viewModel.startSelection()
        updateSelectionControls()
    }

    private fun setupSelectionControls() {
        selectionBack =
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, false) {
                clearSelection()
            }
        binding.selectionClose.setOnClickListener { clearSelection() }
        binding.selectionDownload.setOnClickListener { downloadSelected() }
        binding.selectionBookmark.setOnClickListener { bookmarkSelected() }
        binding.selectionBookmark.setSelectionShortcut(R.string.bookmark_all_selected) { bookmarkSelected(bookmarkAll = true) }
        binding.selectionAll.setOnClickListener {
            viewModel.selectAll()
            restoreSelection()
        }
        binding.selectionInvert.setOnClickListener {
            viewModel.invertSelection()
            restoreSelection()
        }
    }

    private fun View.setSelectionShortcut(
        label: Int,
        execute: () -> Unit,
    ) {
        val description = getString(label)
        TooltipCompat.setTooltipText(this, description)
        // View provides the long-press haptic when the listener handles the gesture.
        setOnLongClickListener {
            execute()
            true
        }
        ViewCompat.replaceAccessibilityAction(this, ACTION_LONG_CLICK, description) { _, _ -> performLongClick() }
    }

    private fun clearSelection() {
        viewModel.endSelection()
        selection?.tracker?.clearSelection()
        updateSelectionControls()
    }

    private fun restoreSelection() {
        selection?.restore(viewModel.selectedIds.value)
        updateSelectionControls()
    }

    private fun updateSelectionControls(count: Int = viewModel.selectedIds.value.size) {
        val selecting = viewModel.selecting.value
        selectionBack.isEnabled = isResumed && selecting
        binding.swipeRefreshLayout.isEnabled = !selecting
        binding.workActionFab.isVisible = appSettings.showQuickAction && !selecting
        binding.selectionCount.text = resources.getQuantityString(R.plurals.work_selection_count, count, count)
        if (selectionToolbarShowing != selecting) {
            selectionToolbarShowing = selecting
            animateSelectionToolbar(selecting)
        }
    }

    private fun animateSelectionToolbar(show: Boolean) {
        val toolbar = binding.workSelectionToolbar
        selectionToolbarAnimation?.cancel()
        selectionToolbarAnimation = null

        if (!requireContext().systemAnimationsEnabled()) {
            toolbar.isVisible = show
            toolbar.alpha = 1f
            if (show) {
                toolbar.doOnLayout { updateWorkGridBottomPadding() }
            } else {
                updateWorkGridBottomPadding()
            }
            return
        }

        if (show) {
            if (!toolbar.isVisible) toolbar.alpha = 0f
            toolbar.isVisible = true
            toolbar.doOnLayout { updateWorkGridBottomPadding() }
        }
        val animation =
            SpringAnimation(toolbar, DynamicAnimation.ALPHA).apply {
                spring =
                    requireContext().springForce(com.google.android.material.R.attr.motionSpringFastEffects).apply {
                        finalPosition = if (show) 1f else 0f
                    }
                addEndListener { _, canceled, _, _ ->
                    if (!canceled && !show) {
                        toolbar.isVisible = false
                        updateWorkGridBottomPadding()
                    }
                }
            }
        selectionToolbarAnimation = animation
        animation.start()
    }

    private fun updateWorkGridBottomPadding() {
        val toolbar = binding.workSelectionToolbar
        val toolbarPadding =
            if (toolbar.isVisible) {
                toolbar.height + (toolbar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
            } else {
                0
            }
        workGrid.updatePadding(bottom = workGridBottomPadding + mainListBottomInset + toolbarPadding)
    }

    private fun downloadSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return
        clearSelection()
        workActionUndo.download(works)
    }

    private fun bookmarkSelected(bookmarkAll: Boolean = false) {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return

        fun applyBookmarks(target: Boolean?) {
            clearSelection()
            workActionUndo.bookmark(works, target)
        }
        if (bookmarkAll) {
            applyBookmarks(true)
            return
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

/** Default column count of the work grid. Other grids of cards (pixivision) use the same columns. */
internal fun Context.workGridColumns() = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 4 else 2
