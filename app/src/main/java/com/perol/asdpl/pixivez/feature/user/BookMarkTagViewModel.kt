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

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.model.BookmarkTagsBean
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookMarkTagViewModel : BaseViewModel() {
    private var pager: NextUrlPager<BookmarkTagsBean>? = null
    private val _selectedRestrict = MutableStateFlow("public")
    private val _loadedRestrict = MutableStateFlow<String?>(null)
    val selectedRestrict: StateFlow<String> = _selectedRestrict.asStateFlow()
    val loadedRestrict: StateFlow<String?> = _loadedRestrict.asStateFlow()
    val state: StateFlow<PagerState<BookmarkTagsBean>>
        get() = requireNotNull(pager).state

    fun setup(
        id: Int,
        initialRestrict: String,
    ): Boolean {
        if (pager != null) return false

        _selectedRestrict.value = initialRestrict
        pager =
            NextUrlPager(
                firstPage = {
                    retrofit.api.getIllustBookmarkTags(id, _selectedRestrict.value).let {
                        Page(it.bookmark_tags, it.next_url)
                    }
                },
                nextPage = { url ->
                    retrofit.getNextTags(url).let { Page(it.bookmark_tags, it.next_url) }
                },
            )
        return true
    }

    fun isSelectable(restrict: String): Boolean = _selectedRestrict.value == restrict && _loadedRestrict.value == restrict

    fun refresh(restrict: String) {
        _selectedRestrict.value = restrict
        _loadedRestrict.value = null
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val page = requireNotNull(pager).refresh()
            if (page != null && _selectedRestrict.value == restrict) {
                _loadedRestrict.value = restrict
            }
        }
    }

    fun loadMore() {
        if (state.value.loadState is LoadState.Error) {
            retry()
            return
        }
        if (!isSelectable(_selectedRestrict.value)) return
        viewModelScope.launch { requireNotNull(pager).loadMore() }
    }

    fun retry() {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            val restrict = _selectedRestrict.value
            val page = requireNotNull(pager).retry()
            if (page != null && _selectedRestrict.value == restrict) {
                _loadedRestrict.value = restrict
            }
        }
    }
}
