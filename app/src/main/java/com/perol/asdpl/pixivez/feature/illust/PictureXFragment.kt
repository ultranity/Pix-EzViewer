/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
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

package com.perol.asdpl.pixivez.feature.illust

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.TooltipCompat
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.slider.Slider
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseFragment
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.FragmentPictureXBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.download.WorkDownloads
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dp
import com.perol.asdpl.pixivez.ui.common.view.BounceEdgeEffectFactory
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import com.perol.asdpl.pixivez.util.UtilFunc.firstCommonTags
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import com.google.android.material.R as MaterialR

class PictureXFragment : BaseFragment() {
    private val model: PictureXViewModel by viewModels()
    private val illustId get() = requireArguments().getInt(ARG_ILLUSTID)
    private val pictureActivity get() = requireActivity() as PictureActivity
    private val primaryAction get() = pictureActivity.primaryAction
    private val shareWorkAction
        get() = pictureActivity.intent.getBooleanExtra(PictureActivity.ARG_SHARE_WORK_ACTION, false)

    private var _binding: FragmentPictureXBinding? = null
    private val binding get() = requireNotNull(_binding)
    private var sheetLayout: DetailSheetLayout? = null

    internal fun snackbarAnchor() = sheetLayout?.snackbarAnchor()

    private var infoSheet: PictureInfoSheet? = null
    private val pageAdapter get() = binding.recyclerview.adapter as? PicturePageAdapter
    private var savedSheetState = DetailSheetState.Collapsed
    private var showedWork = false
    private var ugoiraView: UgoiraView = UgoiraView.Idle

    override fun loadData() {
        model.firstGet(illustId)
    }

    override fun onStart() {
        super.onStart()
        if (infoSheet == null && !model.detailFailed.value) showCachedPreview()
    }

    // Neighbors are STARTED while the finger is moving. Only the selected work reaches
    // onResume, which loads the detail, records history and starts the info sheet.
    private fun showCachedPreview() {
        val work = pictureActivity.previewWork(illustId)
        binding.recyclerview.isVisible = work != null
        if (work == null) {
            binding.progressView.isVisible = true
            binding.recyclerview.adapter = null
        } else if (pageAdapter == null) {
            binding.progressView.isVisible = false
            bindPages(work, previewOnly = true)
        }
    }

    private fun bindPages(
        work: Illust,
        previewOnly: Boolean,
    ): PicturePageAdapter {
        val pages = PicturePageAdapter(work, model, pictureActivity, binding, previewOnly)
        binding.recyclerview.adapter = pages
        return pages
    }

    override fun onResume() {
        if (shareWorkAction) binding.workActionFab.transitionName = WORK_ACTION_TRANSITION
        isLoaded = model.illustDetail.value != null
        super.onResume()
        pageAdapter?.resumeAnimation()
    }

    override fun onPause() {
        binding.workActionFab.transitionName = null
        pageAdapter?.pauseAnimation()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putSerializable(ARG_SHEET_STATE, sheetLayout?.saveState() ?: savedSheetState)
        super.onSaveInstanceState(outState)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentPictureXBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        savedSheetState =
            savedInstanceState?.let { BundleCompat.getSerializable(it, ARG_SHEET_STATE, DetailSheetState::class.java) }
                ?: savedSheetState
        sheetLayout = DetailSheetLayout(binding, savedSheetState) { expanded -> infoSheet?.setExpanded(expanded) }
        binding.detailFabContainer.isVisible = shareWorkAction
        val list = binding.recyclerview
        val layoutManager = LinearLayoutManager(requireContext())
        list.layoutManager = layoutManager
        list.edgeEffectFactory = BounceEdgeEffectFactory(0.3F)
        list.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    updateCounter(layoutManager)
                    // Pages whose image has not loaded have no height yet; the end only counts once they show.
                    val atEnd = !list.canScrollVertically(1) && list.children.all { it.height > 0 }
                    sheetLayout?.onArtworkScroll(dy, atEnd)
                }
            },
        )

        binding.detailBack.setOnClickListener { pictureActivity.finishAfterTransition() }
        TooltipCompat.setTooltipText(binding.pageCounter, getString(R.string.detail_jump_page))
        binding.pageCounter.setOnClickListener { showPageJumpDialog(layoutManager) }
        binding.detailRetryButton.setOnClickListener {
            binding.detailErrorView.isVisible = false
            binding.progressView.isVisible = true
            model.firstGet(illustId)
        }
        binding.jumpButton.setOnClickListener { FragmentActivity.start(requireContext(), "Block") }
        binding.jumpButton.setOnLongClickListener {
            val work = model.illustDetail.value ?: return@setOnLongClickListener false
            MaterialDialogs(requireContext()).show {
                setTitle(R.string.work_detail)
                setMessage(work.toDetailString())
                setPositiveButton(R.string.setting) { _, _ -> FragmentActivity.start(requireContext(), "Block") }
                setNeutralButton(R.string.detail_show_artwork) { _, _ -> showWork(work) }
                cancelButton()
            }
            true
        }
        bindActions()
        observeWork()
    }

    private fun showPageJumpDialog(layoutManager: LinearLayoutManager) {
        val total = pageAdapter?.itemCount ?: return
        if (total <= 1) return
        val current = currentPage(layoutManager, total)
        val ctx = requireContext()
        val label =
            TextView(ctx).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                text = getString(R.string.detail_page_counter, current, total)
                textSize = 18f
            }
        var chosen = current
        val slider =
            Slider(ctx).apply {
                valueFrom = 1f
                valueTo = total.toFloat()
                stepSize = 1f
                value = current.toFloat()
                addOnChangeListener { _, value, fromUser ->
                    val page = value.toInt().coerceIn(1, total)
                    if (page != chosen) {
                        chosen = page
                        label.text = getString(R.string.detail_page_counter, page, total)
                        if (fromUser) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
            }
        val content =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(24.dp, 16.dp, 24.dp, 8.dp)
                addView(label)
                addView(slider)
            }
        MaterialDialogs(ctx).show {
            setTitle(R.string.detail_jump_page)
            setView(content)
            confirmButton { _, _ ->
                layoutManager.scrollToPositionWithOffset(chosen - 1, 0)
            }
            cancelButton()
        }
    }

    private fun observeWork() {
        // A detached pager fragment keeps its model. Recreating a neighbor's view must not
        // record another visit or start its detail requests until it is selected again.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.illustDetail.filterNotNull().collect(::checkBlockThenShow)
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    model.detailFailed.collect { failed ->
                        if (failed) {
                            binding.progressView.isVisible = false
                            binding.detailErrorView.isVisible = true
                            pictureActivity.supportStartPostponedEnterTransition()
                        }
                    }
                }
                launch {
                    combine(model.followUser, model.privateFollow) { followed, private -> followed to private }
                        .collect { (followed, private) -> infoSheet?.renderFollow(followed, private) }
                }
                launch { model.related.collect { infoSheet?.renderRelated(it) } }
                launch {
                    model.ugoira.collect {
                        ugoiraView = it
                        pageAdapter?.renderAnimationState(it)
                    }
                }
            }
        }

        fun refreshBlocks() {
            val work = model.illustDetail.value
            if (work != null && (isResumed || infoSheet != null)) {
                checkBlockThenShow(work)
            } else if (!model.detailFailed.value) {
                showCachedPreview()
            }
            infoSheet?.renderRelated(model.related.value)
        }
        FlowEventBus.observe<Event.BlockTagsChanged>(viewLifecycleOwner) { refreshBlocks() }
        FlowEventBus.observe<Event.BlockUsersChanged>(viewLifecycleOwner) { refreshBlocks() }
    }

    private fun checkBlockThenShow(work: Illust) {
        binding.progressView.isVisible = false
        binding.detailErrorView.isVisible = false
        val blockedUser = work.user.id in BlockViewModel.getBlockUIDs()
        val blockedTag = firstCommonTags(BlockViewModel.getBlockTagString(), work.tags)
        if (!blockedUser && blockedTag == null) {
            showWork(work)
            if (!showedWork) {
                showedWork = true
                PxEZApp.instance.applicationScope.launch(Dispatchers.IO) {
                    val history = HistoryDatabase.getInstance(PxEZApp.instance).viewHistoryDao()
                    val oldEntry = history.getEntity(work.id)
                    if (oldEntry != null) {
                        history.increment(oldEntry)
                    } else {
                        history.insert(HistoryEntity(work.id, work.title, work.meta[0].square_medium))
                    }
                }
            }
            return
        }
        binding.blocktagTextview.text = if (blockedUser) work.user.id.toString() else blockedTag?.vis()
        binding.blocktagInfo.text = if (blockedUser) work.user.name else work.title
        binding.blockView.isVisible = true
        binding.recyclerview.isVisible = false
        binding.pageCounter.isVisible = false
        sheetLayout?.setAvailable(false)
        binding.detailFabContainer.isVisible = false
        pageAdapter?.pauseAnimation()
        pictureActivity.supportStartPostponedEnterTransition()
    }

    private fun showWork(work: Illust) {
        binding.blockView.isVisible = false
        binding.recyclerview.isVisible = true
        if (infoSheet == null) {
            val pages = pageAdapter ?: bindPages(work, previewOnly = false)
            pages.showPages()
            pages.renderAnimationState(ugoiraView)
            infoSheet =
                PictureInfoSheet(
                    binding.infoSheet,
                    pictureActivity,
                    work,
                    model,
                    openComments = { CommentDialog.newInstance(work.id).show(childFragmentManager) },
                    expand = { sheetLayout?.expand() },
                    blockTag = { tag -> viewLifecycleOwner.lifecycleScope.launch { BlockViewModel.insertBlockTag(tag) } },
                ).apply {
                    renderFollow(model.followUser.value, model.privateFollow.value)
                    renderRelated(model.related.value)
                }
        }
        sheetLayout?.setAvailable(true)
        binding.detailFabContainer.isVisible = true
        if (isResumed) pageAdapter?.resumeAnimation()
        updateCounter(binding.recyclerview.layoutManager as LinearLayoutManager)
    }

    private fun currentPage(
        layout: LinearLayoutManager,
        total: Int,
    ): Int {
        val list = binding.recyclerview
        if (!list.canScrollVertically(1) && list.canScrollVertically(-1)) return total
        return (layout.findFirstVisibleItemPosition() + 1).coerceIn(1, total)
    }

    private fun updateCounter(layout: LinearLayoutManager) {
        val total = pageAdapter?.itemCount ?: return
        binding.pageCounter.isVisible = total > 1 && binding.recyclerview.isVisible
        if (total > 1) {
            val page = currentPage(layout, total)
            val counter = getString(R.string.detail_page_counter, page, total)
            if (binding.pageCounter.text != counter) binding.pageCounter.text = counter
        }
    }

    private fun bindActions() {
        val secondaryAction = if (primaryAction == WorkAction.Download) WorkAction.Bookmark else WorkAction.Download
        bindAction(binding.workActionFab, primaryAction)
        bindAction(binding.infoSheet.secondaryAction, secondaryAction)

        fun render(
            bookmarked: Boolean,
            download: WorkDownloadState?,
        ) {
            renderAction(binding.workActionFab, binding.fabDownloadProgress, primaryAction, bookmarked, download, primary = true)
            renderAction(binding.infoSheet.secondaryAction, binding.infoSheet.secondaryProgress, secondaryAction, bookmarked, download)
        }

        // The page count is unknown until the work loads; history then tells complete from partial.
        fun downloadState(
            downloads: WorkDownloads,
            work: Illust?,
        ) = downloads.state(illustId, work?.meta?.size)
        render(model.likeIllust.value, downloadState(WorkDownloadStates.current, model.illustDetail.value))
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    model.likeIllust,
                    combine(WorkDownloadStates.updates, model.illustDetail, ::downloadState).distinctUntilChanged(),
                ) { bookmarked, download -> bookmarked to download }
                    .collect { (bookmarked, download) -> render(bookmarked, download) }
            }
        }
    }

    private fun bindAction(
        button: View,
        action: WorkAction,
    ) {
        button.setOnClickListener {
            val work = model.illustDetail.value ?: return@setOnClickListener
            button.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            if (action == WorkAction.Bookmark) {
                WorkActions.toggleBookmark(work, ActionSource.Detail)
            } else if (work.isUgoira) {
                pageAdapter?.showAnimationSheet(download = true)
            } else {
                WorkActions.download(binding.root, work, ActionSource.Detail, binding.detailFabContainer)
            }
        }
        if (action == WorkAction.Bookmark) {
            button.setOnLongClickListener {
                BookmarkSheet.show(childFragmentManager, illustId)
                true
            }
            ViewCompat.replaceAccessibilityAction(
                button,
                AccessibilityActionCompat.ACTION_LONG_CLICK,
                getString(R.string.bookmark_tags),
            ) { _, _ -> button.performLongClick() }
        }
    }

    private fun renderAction(
        button: View,
        indicator: CircularProgressIndicator,
        action: WorkAction,
        bookmarked: Boolean,
        state: WorkDownloadState?,
        primary: Boolean = false,
    ) {
        val download = state.detailDownloadFeedback().takeIf { action == WorkAction.Download }
        val tint =
            when {
                action == WorkAction.Bookmark && bookmarked -> requireContext().workBookmarkColor()
                download?.highlighted == true -> requireContext().workHighlightColor()
                action == WorkAction.Download && state == WorkDownloadState.Failed ->
                    MaterialColors.getColor(button, androidx.appcompat.R.attr.colorError)
                primary -> MaterialColors.getColor(button, MaterialR.attr.colorOnPrimaryContainer)
                else -> MaterialColors.getColor(button, MaterialR.attr.colorOnSurfaceVariant)
            }
        val icon = download?.iconRes ?: action.icon(bookmarked)
        when (button) {
            is FloatingActionButton -> {
                button.setImageResource(icon)
                button.imageTintList = ColorStateList.valueOf(tint)
            }
            is MaterialButton -> {
                button.setIconResource(icon)
                button.iconTint = ColorStateList.valueOf(tint)
            }
        }
        button.contentDescription = getString(if (action == WorkAction.Bookmark && bookmarked) R.string.dislike else action.actionLabel)
        val indeterminate = download?.indeterminate == true
        if (indicator.isIndeterminate != indeterminate) {
            indicator.isVisible = false
            indicator.isIndeterminate = indeterminate
        }
        indicator.isVisible = indeterminate || download?.progressPercent != null
        download?.progressPercent?.let { indicator.setProgressCompat(it, indicator.context.systemAnimationsEnabled()) }
        val description =
            if (action == WorkAction.Bookmark && bookmarked) {
                getString(R.string.bookmarked)
            } else {
                download?.stateDescription(requireContext())
            }
        ViewCompat.setStateDescription(button, description)
    }

    override fun onDestroyView() {
        savedSheetState = sheetLayout?.saveState() ?: savedSheetState
        pageAdapter?.pauseAnimation()
        binding.recyclerview.adapter = null
        binding.infoSheet.infoList.adapter = null
        infoSheet = null
        sheetLayout = null
        showedWork = false
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val ARG_ILLUSTID = "illustid"
        private const val ARG_SHEET_STATE = "detailSheetState"

        fun newInstance(id: Int) =
            PictureXFragment().apply {
                arguments = Bundle().apply { putInt(ARG_ILLUSTID, id) }
            }
    }
}
