package com.perol.asdpl.pixivez.feature.illust.list

import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.bumptech.glide.RequestManager
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.download.Works
import kotlin.math.abs

/**
 * Decides when Glide image loading should pause or resume during list scrolling.
 *
 * Pausing unconditionally on `SCROLL_STATE_DRAGGING` freezes images while the user browses at
 * reading speed. Instead, keep image loading active during dragging and gentle settling, pause
 * only during high-velocity flings, and resume as soon as deceleration drops below the resume
 * threshold or hits `SCROLL_STATE_IDLE`.
 */
internal class ScrollImagePolicy(
    private val fastFlingThresholdPx: Int,
    private val resumeThresholdPx: Int = fastFlingThresholdPx / 3,
) {
    private var scrollState = RecyclerView.SCROLL_STATE_IDLE
    var isPaused = false
        private set

    fun onScrollStateChanged(newState: Int): Boolean? {
        scrollState = newState
        return when (newState) {
            RecyclerView.SCROLL_STATE_IDLE,
            RecyclerView.SCROLL_STATE_DRAGGING,
            -> setPaused(false)
            else -> null
        }
    }

    fun onScrolled(dy: Int): Boolean? {
        if (scrollState != RecyclerView.SCROLL_STATE_SETTLING) return null
        val speed = abs(dy)
        return when {
            !isPaused && speed >= fastFlingThresholdPx -> setPaused(true)
            isPaused && speed <= resumeThresholdPx -> setPaused(false)
            else -> null
        }
    }

    private fun setPaused(paused: Boolean): Boolean? {
        if (isPaused == paused) return null
        isPaused = paused
        return paused
    }
}

/**
 * Returns the adapter index range to preload ahead of the visible viewport in the current scroll
 * direction. Returns an empty range when nothing needs preloading.
 */
internal fun computePreloadIndices(
    firstVisible: Int,
    lastVisible: Int,
    itemCount: Int,
    scrollingDown: Boolean,
    lookahead: Int = WORK_LIST_PRELOAD_AHEAD,
): IntRange {
    if (itemCount <= 0 || lookahead <= 0 || firstVisible < 0 || lastVisible < firstVisible) {
        return IntRange.EMPTY
    }
    return if (scrollingDown) {
        val start = lastVisible + 1
        if (start >= itemCount) IntRange.EMPTY else start..minOf(itemCount - 1, start + lookahead - 1)
    } else {
        val end = firstVisible - 1
        if (end < 0) IntRange.EMPTY else maxOf(0, end - lookahead + 1)..end
    }
}

internal const val WORK_LIST_PRELOAD_AHEAD = 10

/**
 * Combines fling-aware Glide throttling with direction-aware thumbnail preloading for [PicListFragment].
 * Preloaded thumbnails use [RequestManager.workThumbnail] so Glide cache keys match [IllustGridAdapter]
 * identically and cards entering the viewport decode directly from memory/disk cache.
 */
internal class WorkListScrollOptimizer(
    private val glide: RequestManager,
    private val adapter: IllustGridAdapter,
    private val headerCount: Int,
    fastFlingThresholdPx: Int,
) : RecyclerView.OnScrollListener() {
    private val policy = ScrollImagePolicy(fastFlingThresholdPx)
    private val preloadedKeys = LinkedHashSet<String>(MAX_TRACKED_KEYS)
    private var spanPositions = IntArray(0)
    private var scrollingDown = true

    override fun onScrollStateChanged(
        recyclerView: RecyclerView,
        newState: Int,
    ) {
        policy.onScrollStateChanged(newState)?.let(::applyPauseState)
        if (newState == RecyclerView.SCROLL_STATE_IDLE) {
            preloadAhead(recyclerView)
        }
    }

    override fun onScrolled(
        recyclerView: RecyclerView,
        dx: Int,
        dy: Int,
    ) {
        if (dy != 0) scrollingDown = dy > 0
        policy.onScrolled(dy)?.let(::applyPauseState)
        if (!policy.isPaused && dy != 0) {
            preloadAhead(recyclerView)
        }
    }

    private fun applyPauseState(paused: Boolean) {
        if (paused) {
            glide.pauseRequests()
        } else {
            glide.resumeRequests()
        }
    }

    fun preloadAhead(recyclerView: RecyclerView) {
        if (policy.isPaused) return
        val layoutManager = recyclerView.layoutManager as? StaggeredGridLayoutManager ?: return
        val spanCount = layoutManager.spanCount
        if (spanCount <= 0 || recyclerView.width <= 0) return
        if (spanPositions.size != spanCount) {
            spanPositions = IntArray(spanCount)
        }
        layoutManager.findFirstVisibleItemPositions(spanPositions)
        var minPos = Int.MAX_VALUE
        for (pos in spanPositions) {
            if (pos != RecyclerView.NO_POSITION && pos < minPos) minPos = pos
        }
        layoutManager.findLastVisibleItemPositions(spanPositions)
        var maxPos = -1
        for (pos in spanPositions) {
            if (pos != RecyclerView.NO_POSITION && pos > maxPos) maxPos = pos
        }
        if (minPos == Int.MAX_VALUE || maxPos < minPos) return

        val rows = adapter.currentList
        val firstWork = (minPos - headerCount).coerceAtLeast(0)
        val lastWork = (maxPos - headerCount).coerceAtMost(rows.lastIndex)
        val range = computePreloadIndices(firstWork, lastWork, rows.size, scrollingDown)
        if (range.isEmpty()) return

        val cellWidth = recyclerView.width / spanCount
        val quality = appSettings.imageQuality
        for (index in range) {
            val row = rows.getOrNull(index) ?: continue
            if (!row.visibility.isPreloadEligible()) continue
            val urls = row.illust.meta.firstOrNull() ?: continue
            val url = if (Works.needSmall(row.illust, quality)) urls.square_medium else urls.medium
            val cacheKey = "$url@$cellWidth"
            if (rememberKey(cacheKey)) {
                glide.workThumbnail(url, cellWidth).preload()
            }
        }
    }

    private fun rememberKey(key: String): Boolean {
        if (!preloadedKeys.add(key)) return false
        if (preloadedKeys.size > MAX_TRACKED_KEYS) {
            val iterator = preloadedKeys.iterator()
            if (iterator.hasNext()) {
                iterator.next()
                iterator.remove()
            }
        }
        return true
    }

    companion object {
        private const val MAX_TRACKED_KEYS = 240
    }
}

internal fun WorkVisibility.isPreloadEligible(): Boolean = this == WorkVisibility.Normal
