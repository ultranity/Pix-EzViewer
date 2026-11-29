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

package com.perol.asdpl.pixivez.feature.user.list

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseVBFragment
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.InteractionUtil.visRestrictTag
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.FragmentListBinding
import com.perol.asdpl.pixivez.databinding.ViewRestrictButtonBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.search.SearchResultActivity
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.argumentNullable
import com.perol.asdpl.pixivez.ui.common.getMaxColumn
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.SingleViewAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.AverageGridItemDecoration
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Fragment of userid following/followed users
 */
class UserListFragment : BaseVBFragment<FragmentListBinding>() {
    override fun loadData() {
        viewModel.onLoadFirst()
    }

    override fun onResume() {
        viewModel.setRestrictedUsers(BlockViewModel.getBlockUIDs())
        val state = viewModel.pagerState.value
        isLoaded = state.loadState != LoadState.Idle || state.nextUrl != null
        super.onResume()
    }

    override var TAG: String by argument("UserListFragment")

    // -----------------
    private val searchHost get() = activity as? SearchResultActivity

    // -----------------
    private var userid: Int? by argumentNullable()
    // -----------------

    private var _bindingHeader: ViewRestrictButtonBinding? = null
    private val bindingHeader: ViewRestrictButtonBinding
        get() = requireNotNull(_bindingHeader) { "The property of binding has been destroyed." }
    private val viewModel: UserListViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        searchHost?.let { viewModel.setInitialSearchKeyword(it.query.value) }
        userid?.let { viewModel.userid = it }
        viewModel.setonLoadFirstRx(TAG)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View? {
        if (viewModel.needHeader) {
            _bindingHeader = ViewRestrictButtonBinding.inflate(inflater)
        }
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val userListAdapter =
            if (searchHost != null) {
                SearchUserAdapter(::openUser, ::openIllust, viewModel::toggleFollow)
            } else {
                UserListAdapter(::openUser, ::openIllust)
            }

        if (viewModel.needHeader) {
            bindingHeader.buttonAll.visibility = View.GONE
            bindingHeader.toggleRestrict.check(
                if (viewModel.restrict.value == "public") R.id.button_public else R.id.button_private,
            )
            bindingHeader.toggleRestrict.addOnButtonCheckedListener { group, checkedId, isChecked ->
                if (isChecked) {
                    val checkedIndex = group.indexOfChild(group.findViewById(checkedId))
                    val value = visRestrictTag(checkedIndex == 2)
                    if (viewModel.restrict.value != value) {
                        viewModel.setRestrict(value)
                        viewModel.onLoadFirst()
                    }
                }
            }
        }
        val footerAdapter = PagerFooterAdapter(viewModel::onLoadMore)
        val gridLayoutManager =
            GridLayoutManager(
                requireContext(),
                getMaxColumn(UserListAdapter.ITEM_WIDTH),
            )
        gridLayoutManager.spanSizeLookup =
            object : GridLayoutManager.SpanSizeLookup() {
                override fun getSpanSize(position: Int): Int {
                    val headerCount = if (viewModel.needHeader) 1 else 0
                    val firstFooter = headerCount + userListAdapter.itemCount
                    return if (position < headerCount || position >= firstFooter) gridLayoutManager.spanCount else 1
                }
            }
        val grid = binding.recyclerview
        grid.apply {
            adapter =
                ConcatAdapter(
                    if (viewModel.needHeader) {
                        listOf(SingleViewAdapter(bindingHeader.root), userListAdapter, footerAdapter)
                    } else {
                        listOf(userListAdapter, footerAdapter)
                    },
                )
            layoutManager = gridLayoutManager
            if (searchHost == null && itemDecorationCount == 0) {
                addItemDecoration(AverageGridItemDecoration(UserListAdapter.itemWidthPx))
            }
        }
        searchHost?.let { host ->
            host.bindList(SearchResultActivity.USERS, grid, binding.swipeRefreshLayout, viewLifecycleOwner)
            viewLifecycleOwner.lifecycleScope.launch {
                viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    host.query.collect { word ->
                        if (viewModel.keyword != word) {
                            grid.stopScroll()
                            grid.scrollToPosition(0)
                            viewModel.search(word)
                        }
                    }
                }
            }
        }
        val checkLoadMore =
            grid.loadMoreNearEnd(
                preload = 1,
                canLoad = {
                    viewLifecycleOwnerLiveData.value
                        ?.lifecycle
                        ?.currentState
                        ?.isAtLeast(Lifecycle.State.STARTED) == true &&
                        viewModel.pagerState.value.let { it.loadState == LoadState.Idle && it.nextUrl != null }
                },
                loadMore = viewModel::onLoadMore,
            )
        binding.swipeRefreshLayout.setOnRefreshListener {
            viewModel.onLoadFirst()
        }
        viewModel.setRestrictedUsers(BlockViewModel.getBlockUIDs())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    FlowEventBus.getFlow<Event.BlockUsersChanged>("BlockUsersChanged").collect {
                        viewModel.setRestrictedUsers(it.blockUsers)
                    }
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.visibleItems, viewModel.pagerState, ::Pair).collect { (items, state) ->
                    val loading = state.loadState == LoadState.LoadingFirst
                    binding.loading.visibility = if (loading && items.isEmpty()) View.VISIBLE else View.GONE
                    binding.emptyUsers.isVisible = searchHost != null && state.loadState == LoadState.End && items.isEmpty()
                    binding.swipeRefreshLayout.isRefreshing = loading && items.isNotEmpty()
                    userListAdapter.submitList(items) {
                        footerAdapter.render(
                            state,
                            hasItems =
                                searchHost == null || items.isNotEmpty() || state.loadState is LoadState.Error,
                        )
                        if (grid.adapter != null) checkLoadMore()
                    }
                }
            }
        }
    }

    private fun openUser(
        view: View,
        user: User,
    ) {
        UserMActivity.start(requireContext(), user, requireActivity().sharedElementOptions(view))
    }

    private fun openIllust(
        view: View,
        illust: Illust,
        items: List<Illust>,
    ) {
        val index = items.indexOfFirst { it.id == illust.id }
        if (index >= 0) {
            PictureActivity.start(
                requireContext(),
                items.map { it.id }.toIntArray(),
                index,
                squareThumbHint = true,
                options = requireActivity().sharedElementOptions(view, "mainimage"),
            )
        }
    }

    override fun onDestroyView() {
        binding.recyclerview.adapter = null
        _bindingHeader = null
        super.onDestroyView()
    }

    companion object {
        fun start(
            context: Context,
            userid: Int,
            getFollowing: Boolean? = null,
            getMyPixiv: Boolean = false,
        ) {
            val title =
                when (getFollowing) {
                    true -> R.string.followings
                    false -> R.string.followers
                    null -> if (getMyPixiv) R.string.goodpfriend else R.string.related
                }
            FragmentActivity.start(
                context,
                "UserList",
                title,
                Bundle().apply {
                    putInt("userid", userid)
                    putString(
                        "TAG",
                        when (getFollowing) {
                            true -> "Following"
                            false -> "Follower"
                            null -> if (getMyPixiv) "MyPixiv" else "Related"
                        },
                    )
                },
            )
        }

        @JvmStatic
        fun newInstance(
            userid: Int,
            getFollowing: Boolean? = null,
        ) = UserListFragment().apply {
            this.userid = userid
            this.TAG =
                when (getFollowing) {
                    true -> "Following"
                    false -> "Follower"
                    null -> "Related"
                }
        }

        @JvmStatic
        fun searchUser() =
            UserListFragment().apply {
                this.TAG = "Search"
            }

        @JvmStatic
        fun recommendUser() =
            UserListFragment().apply {
                this.TAG = "Recommend"
            }
    }
}
