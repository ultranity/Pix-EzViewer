package com.perol.asdpl.pixivez.feature.search

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.util.KotlinUtil.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

internal class SearchViewModel : BaseViewModel() {
    val historyDao = HistoryDatabase.getInstance(PxEZApp.instance).searchHistoryDao()
    val history = historyDao.observeWords().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _trends = MutableStateFlow<Result<List<TrendingTag>>?>(null)
    val trends = _trends.asStateFlow()

    private val _suggestions = MutableStateFlow<Result<List<Tag>>?>(null)
    val suggestions: StateFlow<Result<List<Tag>>?> = _suggestions.asStateFlow()
    private var autocompleteJob: Job? = null

    init {
        loadTrends()
    }

    fun loadTrends() {
        val novel = appSettings.novelMode
        TrendingTagCache.get(novel)?.let {
            _trends.value = Result.success(it)
            return
        }
        viewModelScope.launch {
            _trends.value = null
            _trends.value =
                runSuspendCatching {
                    if (novel) {
                        retrofit.api
                            .getNovelTrendTags()
                            .trend_tags
                            .map { it.toTrendingTag() }
                    } else {
                        retrofit.api
                            .getIllustTrendTags()
                            .trend_tags
                            .map { it.toTrendingTag() }
                    }
                }.onSuccess { TrendingTagCache.put(novel, it) }
        }
    }

    fun autocomplete(word: String) {
        autocompleteJob?.cancel()
        _suggestions.value = null
        if (word.isEmpty()) return
        autocompleteJob =
            viewModelScope.launch {
                delay(250)
                _suggestions.value = runSuspendCatching { retrofit.api.getSearchAutoCompleteKeywords(word).tags }
            }
    }
}
