/*
 * MIT License
 *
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

package com.perol.asdpl.pixivez.core

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.core.paging.LoadState
import com.perol.asdpl.pixivez.core.paging.NextUrlPager
import com.perol.asdpl.pixivez.core.paging.Page
import com.perol.asdpl.pixivez.core.paging.PagerState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.model.SearchUserResponse
import com.perol.asdpl.pixivez.data.model.UserPreviewsBean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.properties.Delegates

class UserListViewModel : BaseViewModel() {
    var needHeader: Boolean = false
    private lateinit var loadFirstPage: suspend () -> SearchUserResponse

    private val blockedUserIds = MutableStateFlow<Set<Int>>(emptySet())
    private val pager = NextUrlPager(
        firstPage = { loadFirstPage().toPage() },
        nextPage = { url -> retrofit.getNextSearchUser(url).toPage() }
    )

    private val _restrict = MutableStateFlow("public")
    val restrict: StateFlow<String> = _restrict.asStateFlow()

    val pagerState: StateFlow<PagerState<UserPreviewsBean>>
        get() = pager.state

    val visibleItems: StateFlow<List<UserPreviewsBean>> = combine(
        pagerState,
        blockedUserIds
    ) { state, blocked ->
        state.items.filter { it.user.id !in blocked }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setonLoadFirstRx(mode: String) {
        if (mode == "Following") needHeader = AppDataRepo.isSelfPage(userid)
        loadFirstPage = when (mode) {
            "Following" -> {
                { retrofit.api.getUserFollowing(userid, _restrict.value) }
            }

            "Follower" -> {
                { retrofit.api.getUserFollower(userid, _restrict.value) }
            }

            "Related" -> {
                { retrofit.api.getUserRelated(userid) }
            }

            "Search" -> {
                { retrofit.api.getSearchUser(keyword) }
            }

            "MyPixiv" -> {
                { retrofit.api.getMyPixivFriend(userid) }
            }

            else -> {
                { retrofit.api.getUserRecommended() }
            }
        }
    }

    lateinit var keyword: String
    var userid by Delegates.notNull<Int>()

    fun setRestrictedUsers(ids: Set<Int>) {
        blockedUserIds.value = ids
        pager.state.value.items.forEach { preview ->
            preview.user.is_blocked = preview.user.id in ids
        }
    }

    fun setRestrict(value: String) {
        _restrict.value = value
    }

    fun onLoadFirst() {
        viewModelScope.launch { pager.refresh() }
    }

    fun onLoadMore() {
        viewModelScope.launch {
            val state = pager.state.value
            if (state.loadState is LoadState.Error) {
                pager.retry()
            } else {
                pager.loadMore()
            }
        }
    }

    private fun SearchUserResponse.toPage() = Page(
        items = user_previews.toList(),
        nextUrl = next_url
    )
}
