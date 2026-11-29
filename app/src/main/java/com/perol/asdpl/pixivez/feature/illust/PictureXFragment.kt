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

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.content.res.ColorStateList
import android.os.Bundle
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.GridLayoutManager.SpanSizeLookup
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseFragment
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.FragmentPictureXBinding
import com.perol.asdpl.pixivez.databinding.ViewPicturexBlankBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.view.BounceEdgeEffectFactory
import com.perol.asdpl.pixivez.ui.common.view.loadUserImage
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import com.perol.asdpl.pixivez.util.UtilFunc.firstCommonTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.properties.Delegates

/**
 * A simple [Fragment] subclass for single pic detail.
 */
class PictureXFragment : BaseFragment() {
    private var illustid by Delegates.notNull<Int>()

    private val shareWorkAction
        get() = requireActivity().intent.getBooleanExtra(PictureActivity.ARG_SHARE_WORK_ACTION, false)
    private val fab get() = binding.workActionFab.root
    private val fabAction get() = detailFabAction(appSettings.showQuickAction, appSettings.listTapAction)

    private val autoLoadRelated get() = appSettings.loadRelatedIllust
    private lateinit var pictureXViewModel: PictureXViewModel

    override fun loadData() {
        pictureXViewModel.firstGet(illustid)
    }

    override fun onDestroyView() {
        pageAdapter?.pauseAnimation()
        binding.recyclerview.adapter = null
        pageAdapter = null
        infoAdapter = null
        relatedAdapter = null
        _binding = null
        illustLoaded = false
        super.onDestroyView()
    }

    override fun onResume() {
        isLoaded = pictureXViewModel.illustDetail.value != null
        super.onResume()
        if (shareWorkAction) fab.transitionName = WORK_ACTION_TRANSITION
        pageAdapter?.resumeAnimation()
    }

    override fun onPause() {
        fab.transitionName = null
        pageAdapter?.pauseAnimation()
        super.onPause()
    }

    private var pageAdapter: PicturePageAdapter? = null
    private var infoAdapter: PictureInfoAdapter? = null
    private var relatedAdapter: PictureRelatedAdapter? = null

    /**
     * Block view and return true if need block.
     */
    @SuppressLint("SetTextI18n")
    private fun checkBlockThenLoad(illust: Illust) {
        illustBlocked = BlockViewModel.getBlockUIDs().contains(illust.user.id).also {
            binding.blocktagTextview.text = illust.user.id.toString()
            binding.blocktagInfo.text = illust.user.name
        } ||
            run {
                val blockTags = BlockViewModel.getBlockTagString()
                firstCommonTags(blockTags, illust.tags)?.also {
                    binding.blocktagTextview.text = it.vis()
                    binding.blocktagInfo.text = illust.title
                } != null
            }
        if (illustBlocked) {
            binding.blockView.visibility = View.VISIBLE
            binding.recyclerview.visibility = View.GONE
            binding.blockView.bringToFront()
            binding.detailFabContainer.isVisible = false
            requireActivity().supportStartPostponedEnterTransition()
        } else {
            binding.blockView.visibility = View.GONE
            binding.recyclerview.visibility = View.VISIBLE
            binding.detailFabContainer.isVisible = true
        }
        if (!illustBlocked && !illustLoaded) {
            val historyDatabase = HistoryDatabase.getInstance(PxEZApp.instance)
            CoroutineScope(Dispatchers.IO).launch {
                val ee = historyDatabase.viewHistoryDao().getEntity(illust.id)
                if (ee != null) {
                    historyDatabase.viewHistoryDao().increment(ee)
                } else {
                    historyDatabase.viewHistoryDao().insert(
                        HistoryEntity(illust.id, illust.title, illust.meta[0].square_medium),
                    )
                }
            }
        }
        loadIllust(illust)
    }

    private fun initViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    pictureXViewModel.illustDetail.filterNotNull().collect {
                        binding.progressView.visibility = View.GONE
                        page_size = it.meta.size
                        if (!illustLoaded) checkBlockThenLoad(it)
                    }
                }
                launch {
                    pictureXViewModel.detailFailed.collect { failed ->
                        if (failed) {
                            binding.progressView.visibility = View.GONE
                            if (parentFragmentManager.backStackEntryCount <= 1) {
                                activity?.finish()
                            } else {
                                parentFragmentManager.popBackStack()
                            }
                        }
                    }
                }
                launch { pictureXViewModel.related.collect(::renderRelated) }
                launch { pictureXViewModel.followUser.collect(::renderFollow) }
                launch { pictureXViewModel.progress.collect { pageAdapter?.setProgress(it) } }
                launch {
                    pictureXViewModel.ugoiraLoadState.collect { pageAdapter?.renderAnimationState(it) }
                }
            }
        }

        FlowEventBus.observe<Event.BlockTagsChanged>(viewLifecycleOwner) {
            pictureXViewModel.illustDetail.value?.let(::checkBlockThenLoad)
            renderRelated(pictureXViewModel.related.value)
        }
    }

    private fun renderFollow(followed: Boolean) {
        val context = requireContext()
        binding.imageviewUserPicX.strokeColor =
            ColorStateList.valueOf(
                if (followed) context.workHighlightColor() else ThemeUtil.getColorPrimary(context),
            )
        infoAdapter?.userFollowed = followed
    }

    private fun renderRelated(state: PagerState<Illust>) {
        val blockedUsers = BlockViewModel.getBlockUIDs()
        val blockedTags = BlockViewModel.getBlockTagString()
        val items =
            state.items
                .filterNot {
                    it.user.id in blockedUsers || firstCommonTags(blockedTags, it.tags) != null
                }.distinctBy { it.id }
        relatedAdapter?.render(items, state)
    }

    private var illustLoaded = false
    private var illustBlocked = false

    private fun loadIllust(it: Illust) {
        if (illustLoaded) return
        illustLoaded = true
        binding.apply {
            loadUserImage(binding.imageviewUserPicX, it.user.profile_image_urls.medium)
            textViewTitle.text = it.title
            textViewUserName.text = it.user.name
            textViewIllustCreateDate.text = it.create_date
        }

        val list = binding.recyclerview
        val pages =
            PicturePageAdapter(it, pictureXViewModel, requireActivity()) onImageLoaded@{
                if (_binding?.recyclerview !== list) return@onImageLoaded
                if (!hasMoved) {
                    (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(0, 0)
                }
                if (autoLoadRelated) pictureXViewModel.getRelated()
            }
        val info =
            PictureInfoAdapter(
                data = it,
                mContext = requireContext(),
                onOpenRelated = pictureXViewModel::getRelated,
                mViewCommentListen = { CommentDialog.newInstance(illustid).show(childFragmentManager) },
                mUserPicLongClick = pictureXViewModel::likeUser,
                onDownload = ::download,
                onBookmarkTags = {
                    TagsBookMarkDialog().show(childFragmentManager, TagsBookMarkDialog.TAG)
                },
            ).apply {
                bindFabAction(fabAction, pictureXViewModel.likeIllust.value)
                bindDownloadState(WorkDownloadStates.states.value[illustid])
            }
        val related = PictureRelatedAdapter(requireContext(), pictureXViewModel::onLoadMoreRelated)
        pageAdapter = pages
        infoAdapter = info
        relatedAdapter = related
        if (resources.configuration.screenWidthDp > 840) {
            list.layoutManager =
                GridLayoutManager(requireContext(), 2).apply {
                    spanSizeLookup =
                        object : SpanSizeLookup() {
                            override fun getSpanSize(position: Int): Int =
                                if (position ==
                                    pages.itemCount + info.itemCount
                                ) {
                                    spanCount
                                } else {
                                    1
                                }
                        }
                }
        }
        val spacer = ViewPicturexBlankBinding.inflate(layoutInflater, list, false)
        list.adapter = ConcatAdapter(pages, info, related, SingleViewAdapter(spacer.root))
        list.edgeEffectFactory = BounceEdgeEffectFactory(0.3F)
        renderFollow(pictureXViewModel.followUser.value)
        renderRelated(pictureXViewModel.related.value)
        binding.imageviewUserPicX.setOnLongClickListener {
            pictureXViewModel.likeUser()
            true
        }
        binding.imageviewUserPicX.setOnClickListener { _ ->
            val options =
                if (appSettings.animation) {
                    ActivityOptions
                        .makeSceneTransitionAnimation(
                            context as Activity,
                            Pair(binding.imageviewUserPicX, "shared_element_container"), // "userimage")
                        ).toBundle()
                } else {
                    null
                }
            UserMActivity.start(requireContext(), it.user, options)
        }

        // 数据绑定
    }

    var hasMoved = false

    private fun download() {
        val work = pictureXViewModel.illustDetail.value ?: return
        if (work.type == "ugoira") {
            pageAdapter?.downloadAnimation()
        } else {
            WorkActions.download(requireContext(), work)
        }
    }

    private fun toggleBookmark() {
        pictureXViewModel.illustDetail.value?.let(WorkActions::toggleBookmark)
    }

    private fun bookmarkPrivately() {
        pictureXViewModel.illustDetail.value?.let { WorkActions.bookmark(it, forcePrivate = true) }
    }

    private fun initView() {
        val renderer = WorkActionFab(fab)
        val bookmarkTint = requireContext().workBookmarkColor()
        val highlightTint = requireContext().workHighlightColor()
        val menu =
            WorkActionFabMenu(
                fab,
                binding.frameLayout,
                listOf(WorkAction.Bookmark),
                viewLifecycleOwner,
                requireActivity().onBackPressedDispatcher,
                onPrivateBookmark = ::bookmarkPrivately,
            ) { toggleBookmark() }

        fun renderFab(
            action: WorkAction,
            bookmarked: Boolean,
            state: WorkDownloadState?,
        ) {
            val download = if (action == WorkAction.Download) state.detailDownloadFeedback() else null
            renderer.render(
                action,
                bookmarked,
                download?.iconRes ?: action.icon(bookmarked),
                bookmarkTint,
                state == WorkDownloadState.Done,
                highlightTint,
            )
            renderFabDownloadFeedback(download)
            fab.contentDescription =
                getString(if (action == WorkAction.Bookmark && bookmarked) R.string.dislike else action.actionLabel)
            val longAction = if (action == WorkAction.Download) R.string.work_action_dialog else R.string.bookmark_private
            ViewCompat.replaceAccessibilityAction(fab, AccessibilityActionCompat.ACTION_LONG_CLICK, getString(longAction)) { _, _ ->
                fab.performLongClick()
            }
        }
        renderFab(fabAction, pictureXViewModel.likeIllust.value, WorkDownloadStates.states.value[illustid])
        fab.isVisible = true
        binding.detailFabContainer.isVisible = shareWorkAction
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    appSettings.showQuickActionState,
                    appSettings.listTapActionState,
                    pictureXViewModel.likeIllust,
                    WorkDownloadStates.states.map { it[illustid] }.distinctUntilChanged(),
                ) { enabled, tapAction, bookmarked, state ->
                    Triple(detailFabAction(enabled, tapAction), bookmarked, state)
                }.collect { (action, bookmarked, state) ->
                    if (action != WorkAction.Download) menu.dismiss()
                    menu.renderBookmark(bookmarked)
                    renderFab(action, bookmarked, state)
                    infoAdapter?.bindFabAction(action, bookmarked)
                    infoAdapter?.bindDownloadState(state)
                }
            }
        }

        fab.setOnClickListener {
            if (fabAction == WorkAction.Download) {
                download()
            } else {
                toggleBookmark()
            }
        }
        fab.setOnLongClickListener {
            if (pictureXViewModel.illustDetail.value == null) return@setOnLongClickListener false
            if (fabAction == WorkAction.Download) {
                menu.toggle(bookmarked = pictureXViewModel.likeIllust.value)
            } else {
                bookmarkPrivately()
            }
            true
        }
        binding.imageButton.setOnClickListener {
            binding.recyclerview.scrollToPosition(page_size)
            binding.constraintLayoutFold.visibility = View.INVISIBLE
        }
        binding.recyclerview.layoutManager = LinearLayoutManager(requireActivity())
        binding.recyclerview.setHasFixedSize(true)
        binding.recyclerview.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(
                    recyclerView: RecyclerView,
                    newState: Int,
                ) {
                    super.onScrollStateChanged(recyclerView, newState)
                    hasMoved = true
                }

                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    (binding.recyclerview.layoutManager as LinearLayoutManager).run {
                    /*Log.d("test", "onScrolled: "+
                            findFirstCompletelyVisibleItemPosition().toString()+" "+
                            findLastCompletelyVisibleItemPosition().toString()+" "+
                            findFirstVisibleItemPosition().toString() +" "+
                            findLastVisibleItemPosition().toString()+" "+position)*/
                        if (findFirstVisibleItemPosition() <= page_size && findLastVisibleItemPosition() >= page_size - 1) {
                            binding.constraintLayoutFold.visibility = View.INVISIBLE
                        } else if (findFirstVisibleItemPosition() > page_size || findLastVisibleItemPosition() < page_size) {
                            binding.constraintLayoutFold.visibility = View.VISIBLE
                        }
                    }
                }
            },
        )

        binding.jumpButton.setOnClickListener {
            FragmentActivity.start(requireContext(), "Block")
        }
        binding.jumpButton.setOnLongClickListener {
            val illust = pictureXViewModel.illustDetail.value!!
            MaterialDialogs(requireContext()).show {
                setMessage(illust.toDetailString())
                setTitle("Detail")
                setPositiveButton(R.string.setting) { _, _ ->
                    FragmentActivity.start(requireContext(), "Block")
                }
                setNeutralButton("Just Show IT") { _, _ ->
                    binding.blockView.visibility = View.GONE
                    binding.recyclerview.visibility = View.VISIBLE
                    binding.detailFabContainer.isVisible = true
                }
                cancelButton()
            }
            true
        }
    }

    private fun renderFabDownloadFeedback(feedback: DetailDownloadFeedback?) {
        val indicator = binding.fabDownloadProgress
        val indeterminate = feedback?.indeterminate == true
        val progress = feedback?.progressPercent
        indicator.isIndeterminate = indeterminate
        progress?.let { indicator.setProgressCompat(it, indicator.isVisible) }
        indicator.isVisible = indeterminate || progress != null
        ViewCompat.setStateDescription(fab, feedback?.stateDescriptionRes?.let { getString(it, progress) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        illustid = requireArguments().getInt(ARG_ILLUSTID)
        pictureXViewModel = ViewModelProvider(this)[PictureXViewModel::class.java]
    }

    private var _binding: FragmentPictureXBinding? = null
    private val binding: FragmentPictureXBinding
        get() = requireNotNull(_binding) { "The property of binding has been destroyed." }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        // Inflate the layout for this fragment
        _binding = FragmentPictureXBinding.inflate(inflater, container, false)
        return binding.root
    }

    var page_size = 1

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val list = binding.recyclerview
        val initialBottom = list.paddingBottom
        val bottomControls =
            listOf(binding.detailFabContainer, binding.constraintLayoutFold).associateWith {
                (it.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
            }
        list.clipToPadding = false
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val safe =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            // The activity applies the top inset only when the detail status bar setting is on.
            list.updatePadding(bottom = initialBottom + safe.bottom)
            bottomControls.forEach { (control, margin) ->
                val safeMargin = margin + safe.bottom
                if ((control.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin != safeMargin) {
                    control.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = safeMargin }
                }
            }
            insets
        }
        ViewCompat.requestApplyInsets(view)
        initView()
        initViewModel()
    }

    companion object {
        private const val ARG_ILLUSTID = "illustid"

        fun newInstance(id: Int) =
            PictureXFragment().apply {
                arguments = Bundle().apply { putInt(ARG_ILLUSTID, id) }
            }
    }
}
