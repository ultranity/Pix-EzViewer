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

package com.perol.asdpl.pixivez.feature.user

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.model.ListUserResponse
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.FragmentListBinding
import com.perol.asdpl.pixivez.feature.user.list.UserListAdapter
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.getMaxColumn
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.ui.common.view.AverageGridItemDecoration
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class UsersViewModel : BaseViewModel() {
    private var currentIllustId: Int? = null
    private lateinit var pager: NextUrlPager<User>

    val state: StateFlow<PagerState<User>>
        get() = pager.state

    fun setup(illustId: Int) {
        if (currentIllustId == illustId) return

        currentIllustId = illustId
        pager =
            NextUrlPager(
                firstPage = { retrofit.api.getIllustBookmarkUsers(illustId).toPage() },
                nextPage = { url -> retrofit.getNextUser(url).toPage() },
            )
    }

    fun refresh() {
        viewModelScope.launch { pager.refresh() }
    }

    fun loadMore() {
        viewModelScope.launch {
            val loadState = pager.state.value.loadState
            if (loadState is LoadState.Error) {
                pager.retry()
            } else {
                pager.loadMore()
            }
        }
    }

    private fun ListUserResponse.toPage() =
        Page(
            items = users.toList(),
            nextUrl = next_url,
        )
}

class UsersFragment : Fragment() {
    companion object {
        fun start(
            context: Context,
            illustid: Int,
        ) {
            FragmentActivity.start(
                context,
                "Users",
                R.string.bookmarked,
                Bundle().apply {
                    putInt("illustid", illustid)
                },
            )
        }
    }

    private val viewModel: UsersViewModel by viewModels()
    private var _binding: FragmentListBinding? = null
    private val binding get() = requireNotNull(_binding)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel.setup(requireArguments().getInt("illustid"))
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        requireActivity().actionBar?.setTitle(R.string.bookmark)
        val usersAdapter = UsersAdapter()
        val footer = PagerFooterAdapter(viewModel::loadMore)
        val grid = binding.recyclerview
        grid.adapter = ConcatAdapter(usersAdapter, footer)
        grid.layoutManager =
            GridLayoutManager(
                requireContext(),
                getMaxColumn(UserListAdapter.ITEM_WIDTH),
            ).apply {
                spanSizeLookup =
                    object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int) = if (position >= usersAdapter.itemCount) spanCount else 1
                    }
            }
        grid.addItemDecoration(AverageGridItemDecoration(UserListAdapter.itemWidthPx))
        val checkMore =
            grid.loadMoreNearEnd(
                preload = 1,
                canLoad = {
                    viewLifecycleOwnerLiveData.value
                        ?.lifecycle
                        ?.currentState
                        ?.isAtLeast(Lifecycle.State.STARTED) == true &&
                        viewModel.state.value.let { it.loadState == LoadState.Idle && it.nextUrl != null }
                },
                loadMore = viewModel::loadMore,
            )
        binding.swipeRefreshLayout.setOnRefreshListener { viewModel.refresh() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.state.collect { state ->
                    val loading = state.loadState == LoadState.LoadingFirst
                    binding.loading.visibility = if (loading && state.items.isEmpty()) View.VISIBLE else View.GONE
                    binding.swipeRefreshLayout.isRefreshing = loading && state.items.isNotEmpty()
                    usersAdapter.submitList(state.items) {
                        footer.render(state)
                        if (grid.adapter != null) checkMore()
                    }
                }
            }
        }
        val state = viewModel.state.value
        if (state.loadState == LoadState.Idle && state.nextUrl == null) viewModel.refresh()
    }

    override fun onDestroyView() {
        binding.recyclerview.adapter = null
        _binding = null
        super.onDestroyView()
    }
}
