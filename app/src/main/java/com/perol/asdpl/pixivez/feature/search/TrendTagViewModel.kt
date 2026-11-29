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

package com.perol.asdpl.pixivez.feature.search

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.model.TrendTagsBean
import com.perol.asdpl.pixivez.util.KotlinUtil.asMutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TrendTagViewModel : BaseViewModel() {
    private var historyDatabase = HistoryDatabase.getInstance(PxEZApp.instance)
    private val _searchHistory = MutableStateFlow<List<String>>(emptyList())
    val searchHistory = _searchHistory.asStateFlow()
    private val _trendTags = MutableStateFlow<List<TrendTagsBean>?>(null)
    val trendTags = _trendTags.asStateFlow()

    init {
        reloadSearchHistory()
    }

    fun getIllustTrendTags() =
        viewModelScope.launch {
            _trendTags.value =
                try {
                    retrofit.api.getIllustTrendTags().trend_tags
                } catch (e: Exception) {
                    null
                }
        }

    fun addHistory(keyword: String) =
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                historyDatabase.searchHistoryDao().insert(keyword)
            }
            _searchHistory.value = listOf(keyword) + _searchHistory.value.filterNot { it == keyword }
        }

    fun clearHistory() =
        viewModelScope.launch {
            withContext(Dispatchers.IO) { historyDatabase.searchHistoryDao().clear() }
            _searchHistory.value = emptyList()
        }

    private fun reloadSearchHistory() {
        viewModelScope.launch {
            val history =
                historyDatabase
                    .searchHistoryDao()
                    .getAll()
                    .asReversed()
                    .map { it.word }
                    .asMutableList()
            _searchHistory.value = history
        }
    }

    fun deleteHistory(word: String) =
        viewModelScope.launch {
            withContext(Dispatchers.IO) { historyDatabase.searchHistoryDao().delete(word) }
            _searchHistory.value = _searchHistory.value.filterNot { it == word }
        }
}
