package com.perol.asdpl.pixivez.feature.illust.list

import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.feature.download.DownloadHistory
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.common.paging.EmptyPageGuard
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerSessionRegistry
import com.perol.asdpl.pixivez.ui.common.paging.PagerState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class WorkRow(
    val illust: Illust,
    val visibility: WorkVisibility,
    val bookmarked: Boolean = illust.is_bookmarked,
    val followed: Boolean = illust.user.is_followed,
) {
    val selectionId: Long?
        get() = if (visibility == WorkVisibility.Blocked) null else illust.id.toLong()
}

/**
 * Pairs each page with the rows derived from that page's own item list. The rows come through a separate flow and can
 * trail a new page by one emission; that page is held back until its rows arrive, so a page is never shown with the
 * rows of an earlier one.
 */
internal fun <T, R> Flow<PagerState<T>>.withDerivedRows(rows: Flow<Pair<List<T>, R>>): Flow<Pair<PagerState<T>, R>> =
    combine(this, rows) { page, (items, derived) -> if (items === page.items) page to derived else null }.filterNotNull()

open class PicListViewModel(
    initialSource: ListSource,
    val filters: FilterViewModel = FilterViewModel(),
) : BaseViewModel() {
    var source = initialSource
        private set

    init {
        filters.init(initialSource.tag)
    }

    private var blockFilterUpdate: Job? = null

    internal fun refreshBlockFilters() {
        blockFilterUpdate?.cancel()
        blockFilterUpdate =
            viewModelScope.launch {
                filters.updateBlocked(BlockViewModel.loadBlockTags(), BlockViewModel.loadBlockUsers())
            }
    }

    private val pager =
        NextUrlPager(
            firstPage = {
                blockFilterUpdate?.join()
                source.firstPage(retrofit)
            },
            nextPage = { url -> retrofit.getIllustNext(url).toPage() },
        )
    val pageState = pager.state
    private var detailPagerKey: String? = null

    private val filterRefresh = MutableStateFlow(0)
    private val sortState = MutableStateFlow<LocalSort?>(null)
    private val loadedItems = pageState.map { it.items }.distinctUntilChanged { old, new -> old === new }

    // The "hide downloaded" filter follows download history (load, new downloads, imports, clearing); lists that do not
    // filter by download ignore history changes.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val historyForFilter =
        filters.filterState
            .map { it.filterDownloads }
            .distinctUntilChanged()
            .flatMapLatest { if (it) DownloadHistory.version else flowOf(0L) }
    private val loadedRows =
        combine(loadedItems, filters.filterState, sortState, filterRefresh, historyForFilter) { items, filter, sort, _, _ ->
            items to visibleRows(items, filter, sort)
        }.flowOn(Dispatchers.Default)

    /** The current page and the rows shown for its items. */
    val listState =
        pageState
            .withDerivedRows(loadedRows)
            .stateIn(viewModelScope, SharingStarted.Eagerly, pageState.value to emptyList())
    private val shownRows get() = listState.value.second

    init {
        viewModelScope.launch {
            IllustCacheRepo.changes.collect { change ->
                if (pageState.value.items.any { it.id == change.id }) refreshVisibility()
            }
        }
        viewModelScope.launch {
            UserCacheRepo.changes.collect { change ->
                if (pageState.value.items.any { it.user.id == change.id }) refreshVisibility()
            }
        }
    }

    private fun visibleRows(
        items: List<Illust>,
        filter: FilterState,
        sort: LocalSort?,
    ): List<WorkRow> {
        val rows =
            items
                .asSequence()
                .distinctBy { it.id }
                .mapNotNull { item ->
                    filter.visibilityFor(item)?.let { WorkRow(item, it) }
                }.toList()
        return if (sort == null) {
            rows
        } else {
            val comparator = sort.comparator
            rows.sortedWith { a, b -> comparator.compare(a.illust, b.illust) }
        }
    }

    fun sortBy(sort: LocalSort) {
        sortState.value = sort
    }

    fun refreshVisibility() {
        filterRefresh.update { it + 1 }
    }

    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds = _selectedIds.asStateFlow()

    private val _selecting = MutableStateFlow(false)

    /** Multi-select is entered explicitly and stays on, even with nothing selected, until closed. */
    val selecting = _selecting.asStateFlow()

    fun startSelection() {
        _selecting.value = true
    }

    fun endSelection() {
        _selecting.value = false
        _selectedIds.value = emptySet()
    }

    fun replaceSelection(ids: Set<Long>) {
        _selectedIds.value = ids
    }

    fun selectAll() = updateVisibleSelection(SelectionChange.Select)

    fun invertSelection() = updateVisibleSelection(SelectionChange.Invert)

    private fun updateVisibleSelection(change: SelectionChange) {
        val visibleIds = shownRows.mapNotNullTo(HashSet(), WorkRow::selectionId)
        _selectedIds.update { it.changeSelection(visibleIds, change) }
    }

    fun selectedWorks(): List<Illust> {
        val selected = selectedIds.value
        return shownRows.filter { it.selectionId in selected }.map { it.illust }
    }

    private val emptyPageGuard = MutableStateFlow(EmptyPageGuard())
    private val manualPause = MutableStateFlow(false)
    val autoLoad =
        combine(emptyPageGuard, manualPause) { guard, paused ->
            !guard.paused && !paused
        }.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun toggleAutoLoad() {
        if (emptyPageGuard.value.paused) {
            emptyPageGuard.update { it.resume() }
            manualPause.value = false
        } else {
            manualPause.update { !it }
        }
    }

    fun refresh(newSource: ListSource = source) {
        closeDetailPager()
        val clearItems = newSource is ListSource.Search && source != newSource
        source = newSource
        viewModelScope.launch {
            pager.refresh(clearItems)?.let {
                emptyPageGuard.value = EmptyPageGuard()
                recordPage(it)
                refreshVisibility()
                onFirstPageLoaded(it)
            }
        }
    }

    protected open fun onFirstPageLoaded(page: Page<Illust>) = Unit

    val canAutoLoad get() = !emptyPageGuard.value.paused && !manualPause.value

    fun loadMore(manual: Boolean = false): Boolean {
        val page = pageState.value
        if (!manual && !canAutoLoad) return false
        if (manual && page.loadState is LoadState.Error) {
            emptyPageGuard.update { it.resume() }
            retry()
            return true
        }
        if (page.loadState != LoadState.Idle || page.nextUrl == null) return false
        if (manual) emptyPageGuard.update { it.resume() }
        viewModelScope.launch { requestNextPage() }
        return true
    }

    private suspend fun requestNextPage() {
        val previous = pageState.value.items
        pager.loadMore()?.let { recordPage(it, previous) }
    }

    internal fun detailPagerKey(): String =
        detailPagerKey ?: UUID.randomUUID().toString().also { key ->
            detailPagerKey = key
            PagerSessionRegistry.register(key) { knownIds ->
                viewModelScope.async { loadDetailPage(key, knownIds) }.await()
            }
        }

    private suspend fun loadDetailPage(
        key: String,
        knownIds: Set<Int>,
    ): IntArray {
        while (detailPagerKey == key) {
            val page = pageState.value
            val newIds =
                visibleRows(page.items, filters.filterState.value, sortState.value)
                    .map { it.illust.id }
                    .filterNot(knownIds::contains)
                    .toIntArray()
            if (newIds.isNotEmpty()) return newIds

            when {
                page.loadState == LoadState.LoadingMore ->
                    pageState.first { it.loadState != LoadState.LoadingMore }
                page.loadState == LoadState.Idle && page.nextUrl != null && canAutoLoad ->
                    requestNextPage()
                else -> break
            }
        }
        return intArrayOf()
    }

    private fun closeDetailPager() {
        detailPagerKey?.let(PagerSessionRegistry::unregister)
        detailPagerKey = null
    }

    override fun onCleared() {
        closeDetailPager()
        super.onCleared()
    }

    fun retry() {
        viewModelScope.launch { retryPage() }
    }

    private suspend fun retryPage() {
        val page = pageState.value
        val first = (page.loadState as? LoadState.Error)?.isFirstPage ?: return
        pager.retry()?.let {
            if (first) emptyPageGuard.value = EmptyPageGuard()
            recordPage(it, if (first) emptyList() else page.items)
            if (first) {
                refreshVisibility()
                onFirstPageLoaded(it)
            }
        }
    }

    private fun recordPage(
        page: Page<Illust>,
        previousItems: List<Illust> = emptyList(),
    ) {
        val filter = filters.filterState.value
        val newVisibleIds =
            page.items
                .filter { filter.visibilityFor(it) != null }
                .mapTo(HashSet()) { it.id }
        previousItems.forEach { newVisibleIds.remove(it.id) }
        emptyPageGuard.update { it.recordPage(newVisibleIds.isNotEmpty()) }
    }

    private fun FilterState.visibilityFor(item: Illust) =
        evaluate(item, filterDownloads && !DownloadHistory.state(item.id, item.meta.size).isNone)
}
