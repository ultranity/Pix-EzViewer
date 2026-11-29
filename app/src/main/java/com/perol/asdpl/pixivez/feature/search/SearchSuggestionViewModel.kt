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

package com.perol.asdpl.pixivez.feature.search

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.util.KotlinUtil.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class SearchSuggestionViewModel : BaseViewModel() {
    private val historyDatabase = HistoryDatabase.getInstance(PxEZApp.instance)
    private val _autoCompleteTags = MutableStateFlow<List<Tag>>(emptyList())
    val autoCompleteTags = _autoCompleteTags.asStateFlow()
    private var queryJob: Job? = null

    fun clearSuggestions() {
        queryJob?.cancel()
        _autoCompleteTags.value = emptyList()
    }

    fun onQueryTextChange(newText: String) {
        clearSuggestions()
        queryJob =
            viewModelScope.launch {
                runSuspendCatching { retrofit.api.getSearchAutoCompleteKeywords(newText) }
                    .onSuccess { _autoCompleteTags.value = it.tags }
                    .onFailure { Timber.tag("Search").e(it, "Failed to load search suggestions") }
            }
    }

    fun addHistory(tag: Tag) =
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                historyDatabase.searchHistoryDao().insert(tag.vis())
            }
        }
}
