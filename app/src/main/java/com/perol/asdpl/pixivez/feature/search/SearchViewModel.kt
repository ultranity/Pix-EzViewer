package com.perol.asdpl.pixivez.feature.search

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.util.KotlinUtil.runSuspendCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Bounded in-memory LRU cache for search tag autocomplete responses. */
internal class AutocompleteCache(
    private val maxEntries: Int = 64,
    private val ttlMillis: Long = 5L * 60L * 1000L,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(
        val tags: List<Tag>,
        val expiresAt: Long,
    )

    private val entries = LinkedHashMap<String, Entry>(maxEntries, 0.75f, true)

    fun get(word: String): List<Tag>? {
        val key = normalize(word)
        val entry = entries[key] ?: return null
        if (clock() >= entry.expiresAt) {
            entries.remove(key)
            return null
        }
        return entry.tags
    }

    fun put(
        word: String,
        tags: List<Tag>,
    ) {
        val key = normalize(word)
        entries[key] = Entry(tags, clock() + ttlMillis)
        if (entries.size > maxEntries) {
            val eldest = entries.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
    }

    private fun normalize(word: String) = word.trim().lowercase()
}

/**
 * Coordinates debounced tag autocomplete with caching, immediate clearing on cache miss,
 * and monotonic request guards so late responses never overwrite a newer query.
 */
internal class AutocompleteController(
    private val scope: CoroutineScope,
    private val fetch: suspend (String) -> List<Tag>,
    private val cache: AutocompleteCache = AutocompleteCache(),
    private val debounceMs: Long = DEFAULT_DEBOUNCE_MS,
) {
    private val _suggestions = MutableStateFlow<Result<List<Tag>>?>(null)
    val suggestions: StateFlow<Result<List<Tag>>?> = _suggestions.asStateFlow()
    private var activeJob: Job? = null
    private var requestId = 0L

    fun submit(word: String) {
        activeJob?.cancel()
        val currentId = ++requestId
        if (word.isBlank()) {
            _suggestions.value = null
            return
        }
        cache.get(word)?.let { cached ->
            _suggestions.value = Result.success(cached)
            return
        }
        _suggestions.value = null
        activeJob =
            scope.launch {
                delay(debounceMs)
                val result = runSuspendCatching { fetch(word) }
                if (currentId != requestId) return@launch
                result.onSuccess { cache.put(word, it) }
                _suggestions.value = result
            }
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS = 160L
    }
}

internal class SearchViewModel : BaseViewModel() {
    val historyDao = HistoryDatabase.getInstance(PxEZApp.instance).searchHistoryDao()
    val history = historyDao.observeWords().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _trends = MutableStateFlow<Result<List<TrendingTag>>?>(null)
    val trends = _trends.asStateFlow()

    private val autocompleteController =
        AutocompleteController(
            scope = viewModelScope,
            fetch = { word -> retrofit.api.getSearchAutoCompleteKeywords(word).tags },
        )
    val suggestions: StateFlow<Result<List<Tag>>?> = autocompleteController.suggestions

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

    fun autocomplete(word: String) = autocompleteController.submit(word)
}
