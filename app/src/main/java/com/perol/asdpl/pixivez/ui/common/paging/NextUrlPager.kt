package com.perol.asdpl.pixivez.ui.common.paging

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import timber.log.Timber
import java.util.Collections

data class Page<T>(
    val items: List<T>,
    val nextUrl: String?,
)

sealed interface LoadState {
    data object Idle : LoadState

    data object LoadingFirst : LoadState

    data object LoadingMore : LoadState

    data class Error(
        val throwable: Throwable,
        val isFirstPage: Boolean,
    ) : LoadState

    data object End : LoadState
}

data class PagerState<T>(
    val items: List<T> = emptyList(),
    val nextUrl: String? = null,
    val loadState: LoadState = LoadState.Idle,
)

class NextUrlPager<T>(
    private val firstPage: suspend () -> Page<T>,
    private val nextPage: suspend (String) -> Page<T>,
) {
    private val lock = Any()
    private var generation = 0L
    private var settled = PagerState<T>()
    private val _state = MutableStateFlow(settled)
    val state = _state.asStateFlow()

    suspend fun refresh(clearItems: Boolean = false): Page<T>? = request(refresh = true, clearItems = clearItems)

    suspend fun loadMore(): Page<T>? = request()

    suspend fun retry(): Page<T>? = request(retry = true)

    private suspend fun request(
        refresh: Boolean = false,
        retry: Boolean = false,
        clearItems: Boolean = false,
    ): Page<T>? {
        val previous: PagerState<T>
        val version: Long
        val isFirstPage: Boolean
        val url: String?
        synchronized(lock) {
            if (clearItems) settled = PagerState()
            previous = if (clearItems) settled else _state.value
            isFirstPage =
                when {
                    refresh -> true
                    retry -> (previous.loadState as? LoadState.Error)?.isFirstPage ?: return null
                    previous.loadState == LoadState.Idle -> false
                    else -> return null
                }
            if (isFirstPage) {
                version = ++generation
                url = null
            } else {
                url = previous.nextUrl ?: return null
                version = generation
            }
            _state.value =
                previous.copy(
                    loadState = if (isFirstPage) LoadState.LoadingFirst else LoadState.LoadingMore,
                )
        }

        try {
            val page = if (url == null) firstPage() else nextPage(url)
            currentCoroutineContext().ensureActive()
            return synchronized(lock) {
                if (version != generation) return@synchronized null
                val nextUrl = page.nextUrl?.takeUnless(String::isBlank)
                val items = if (isFirstPage) page.items.toList() else previous.items + page.items
                settled =
                    PagerState(
                        items = Collections.unmodifiableList(items),
                        nextUrl = nextUrl,
                        loadState = if (nextUrl == null) LoadState.End else LoadState.Idle,
                    )
                _state.value = settled
                page
            }
        } catch (cancelled: CancellationException) {
            synchronized(lock) {
                if (version == generation) {
                    _state.value = settled
                }
            }
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "List page load failed")
            synchronized(lock) {
                if (version == generation) {
                    settled = previous.copy(loadState = LoadState.Error(error, isFirstPage))
                    _state.value = settled
                }
            }
            return null
        }
    }
}
