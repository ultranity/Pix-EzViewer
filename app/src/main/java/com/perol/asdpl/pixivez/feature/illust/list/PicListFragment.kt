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
import android.graphics.Rect
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.get
import androidx.core.view.isVisible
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
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentListFabBinding
import com.perol.asdpl.pixivez.databinding.HeaderFilterBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.home.trend.CalendarViewModel
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.illust.WORK_ACTION_TRANSITION
import com.perol.asdpl.pixivez.feature.illust.WorkActionFab
import com.perol.asdpl.pixivez.feature.illust.WorkActionFabMenu
import com.perol.asdpl.pixivez.feature.illust.WorkActions
import com.perol.asdpl.pixivez.feature.illust.actionLabel
import com.perol.asdpl.pixivez.feature.illust.springForce
import com.perol.asdpl.pixivez.feature.illust.workActionAnimationsEnabled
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
    protected open val animateGridEntries = false
    protected val workGrid: RecyclerView get() = binding.workGridContainer.findViewById(R.id.recyclerview)
    private var selection: WorkListSelection? = null
    private lateinit var selectionBack: OnBackPressedCallback
    private var selectionToolbarShowing = false
    private var selectionToolbarAnimation: SpringAnimation? = null
    private var workGridBottomPadding = 0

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
        workGridBottomPadding = 0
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
        setupQuickAction()
        pinFloatingButtonsToViewport()
        val grid = workGrid
        workGridBottomPadding = grid.paddingBottom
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
                glide,
                onOpenWork = ::openWork,
                onOpenAuthor = { authorView, user ->
                    UserMActivity.start(requireContext(), user, transitionOptions(authorView))
                },
                isSelecting = { viewModel.selecting.value },
                onSelectWork = { work ->
                    startSelection()
                    selection?.tracker?.select(work.id.toLong())
                },
                slideIn = animateGridEntries,
                singleAuthor = viewModel.source is ListSource.UserWorks,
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
            WorkListSelection(grid, gridAdapter, header.itemCount, { viewModel.selecting.value }) { ids, count ->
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
                ::startSelection,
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
                launch { appSettings.cardStyle.collect(gridAdapter::updateStyle) }
                launch { WorkDownloadStates.states.collect(gridAdapter::updateDownloads) }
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
        updateHeader(page, rows)
    }

    @SuppressLint("SetTextI18n")
    private fun updateHeader(
        page: PagerState<Illust>,
        rows: List<WorkRow>,
    ) {
        headerBinding.imgBtnConfig.text = "${rows.size}/${page.items.size}"
        headerBinding.imgBtnConfig.contentDescription =
            getString(R.string.filter_settings_count, rows.size, page.items.size)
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
        if (manager.spanCount == spanCount) return
        workGrid.stopScroll()
        manager.spanCount = spanCount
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
        startWorkDetail(ids, index, viewModel.detailPagerKey(), view)
    }

    protected fun startWorkDetail(
        ids: IntArray,
        index: Int,
        pagerKey: String? = null,
        sourceView: View? = null,
    ) {
        val fab = binding.workActionFab.root
        val shareFab = appSettings.animation && fab.isShown
        val options =
            if (shareFab) {
                ActivityOptions.makeSceneTransitionAnimation(requireActivity(), fab, WORK_ACTION_TRANSITION).toBundle()
            } else {
                transitionOptions(sourceView)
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
        )
    }

    private fun setupQuickAction() {
        val fab = binding.workActionFab.root
        val renderer = WorkActionFab(fab)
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
        val fab = binding.workActionFab.root
        val bottomBar = requireActivity().findViewById<View>(R.id.bottom_navigation)
        val visible = Rect()
        val location = IntArray(2)
        // Use the visible viewport, including when a collapsing header clips the pager.
        val listener =
            ViewTreeObserver.OnPreDrawListener {
                if (fab.isVisible && viewport.getLocalVisibleRect(visible)) {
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
                    if (buttons.translationY != translation) buttons.translationY = translation
                } else if (buttons.translationY != 0f) {
                    buttons.translationY = 0f
                }
                true
            }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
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
        binding.selectionAll.setOnClickListener {
            viewModel.selectAll()
            restoreSelection()
        }
        binding.selectionInvert.setOnClickListener {
            viewModel.invertSelection()
            restoreSelection()
        }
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
        binding.workActionFab.root.isVisible = appSettings.showQuickAction && !selecting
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

        if (!requireContext().workActionAnimationsEnabled()) {
            toolbar.isVisible = show
            toolbar.translationY = 0f
            if (show) {
                toolbar.doOnLayout {
                    if (selectionToolbarShowing) updateWorkGridBottomPadding(it)
                }
            } else {
                restoreWorkGridBottomPadding()
            }
            return
        }

        if (show) {
            toolbar.isVisible = true
            toolbar.doOnLayout {
                if (selectionToolbarShowing) {
                    updateWorkGridBottomPadding(it)
                    startSelectionToolbarAnimation(it, show = true)
                }
            }
            return
        }
        if (toolbar.height == 0) {
            toolbar.isVisible = false
            restoreWorkGridBottomPadding()
            return
        }
        startSelectionToolbarAnimation(toolbar, show = false)
    }

    private fun startSelectionToolbarAnimation(
        toolbar: View,
        show: Boolean,
    ) {
        if (show && toolbar.translationY == 0f) toolbar.translationY = toolbar.height.toFloat()
        val finalPosition = if (show) 0f else toolbar.height.toFloat()
        val animation =
            SpringAnimation(toolbar, DynamicAnimation.TRANSLATION_Y).apply {
                spring =
                    requireContext().springForce(com.google.android.material.R.attr.motionSpringDefaultSpatial).apply {
                        this.finalPosition = finalPosition
                    }
                addEndListener { _, canceled, _, _ ->
                    if (!canceled && !show) {
                        toolbar.isVisible = false
                        toolbar.translationY = 0f
                        restoreWorkGridBottomPadding()
                    }
                }
            }
        selectionToolbarAnimation = animation
        animation.start()
    }

    private fun updateWorkGridBottomPadding(toolbar: View) {
        val marginBottom = (toolbar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        workGrid.setPadding(
            workGrid.paddingLeft,
            workGrid.paddingTop,
            workGrid.paddingRight,
            workGridBottomPadding + toolbar.height + marginBottom,
        )
    }

    private fun restoreWorkGridBottomPadding() {
        workGrid.setPadding(
            workGrid.paddingLeft,
            workGrid.paddingTop,
            workGrid.paddingRight,
            workGridBottomPadding,
        )
    }

    private fun downloadSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.download)
            .setMessage(resources.getQuantityString(R.plurals.work_selection_count, works.size, works.size))
            .setPositiveButton(R.string.ok) { _, _ ->
                WorkActions.download(requireContext(), works)
            }.show()
    }

    private fun bookmarkSelected() {
        val works = viewModel.selectedWorks()
        if (works.isEmpty()) return

        fun applyBookmarks(target: Boolean?) {
            works.forEach { work ->
                val bookmark = target ?: !work.is_bookmarked
                if (bookmark != work.is_bookmarked) WorkActions.bookmark(work, target = bookmark)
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
