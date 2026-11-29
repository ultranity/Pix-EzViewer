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

package com.perol.asdpl.pixivez.feature.illust

import android.widget.Toast
import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Restrict
import com.perol.asdpl.pixivez.feature.download.UgoiraFetch
import com.perol.asdpl.pixivez.feature.download.UgoiraKey
import com.perol.asdpl.pixivez.feature.download.UgoiraPlaybackPlan
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution
import com.perol.asdpl.pixivez.feature.download.UgoiraStore
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.planUgoiraPlayback
import com.perol.asdpl.pixivez.feature.download.ugoiraPlaybackResolution
import com.perol.asdpl.pixivez.feature.illust.list.toPage
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable

class PictureXViewModel : BaseViewModel() {
    private val _illustDetail = MutableStateFlow<Illust?>(null)
    val illustDetail = _illustDetail.asStateFlow()
    private val _detailFailed = MutableStateFlow(false)
    val detailFailed = _detailFailed.asStateFlow()
    private val relatedPager =
        NextUrlPager(
            firstPage = { retrofit.api.getIllustRelated(illust.id).toPage() },
            nextPage = { retrofit.getIllustNext(it).toPage() },
        )
    val related = relatedPager.state
    private val _likeIllust = MutableStateFlow(false)
    val likeIllust = _likeIllust.asStateFlow()
    private val _followUser = MutableStateFlow(false)
    val followUser = _followUser.asStateFlow()
    private val _privateFollow = MutableStateFlow(false)
    val privateFollow = _privateFollow.asStateFlow()
    private var followPrivacyRequest: Job? = null

    init {
        viewModelScope.launch {
            IllustCacheRepo.changes.collect { change ->
                if (illustDetail.value?.id == change.id) _likeIllust.value = change.bookmarked
            }
        }
        viewModelScope.launch {
            UserCacheRepo.changes.collect { change ->
                if (illustDetail.value?.user?.id == change.id) {
                    _followUser.value = change.followed
                    updateFollowPrivacy(change.id, change.followed)
                }
            }
        }
    }

    private val illust: Illust
        get() = illustDetail.value!!

    /** Which sources of which work the page plays and loads; null until playback starts. */
    private data class UgoiraShown(
        val id: Int,
        val plan: UgoiraPlaybackPlan,
    ) {
        val keys get() = listOfNotNull(plan.playNow, plan.fetch).map { UgoiraKey(id, it) }
    }

    private val ugoiraShown = MutableStateFlow<UgoiraShown?>(null)

    /** Set when the ZIP being played disappeared; the page then offers to play again. */
    private val ugoiraMissing = MutableStateFlow(false)
    private var ugoiraLease: Pair<UgoiraKey, Closeable>? = null

    /** Every fetch of the work's sources, including those a download or an earlier visit started. */
    private val ugoiraFetches = MutableStateFlow<Map<UgoiraResolution, UgoiraFetch>>(emptyMap())
    private var watchingUgoira = false

    /**
     * What the ugoira page shows. While nothing plays, a fetch of any source of the work shows its progress instead of
     * the play button. The page holds the ZIPs it loads and leases the one it plays.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal val ugoira: StateFlow<UgoiraView> =
        combine(ugoiraShown.flatMapLatest(::ugoiraView), ugoiraFetches, ugoiraMissing) { view, fetches, missing ->
            when {
                missing -> UgoiraView.Failed
                view is UgoiraView.Playing || view is UgoiraView.Loading -> view
                else ->
                    fetches.entries
                        .filter { it.value is UgoiraFetch.Loading }
                        .maxByOrNull { it.key }
                        ?.let { UgoiraView.Loading((it.value as UgoiraFetch.Loading).progress) } ?: view
            }
        }.onEach(::leasePlayed)
            .stateIn(viewModelScope, SharingStarted.Eagerly, UgoiraView.Idle)

    /** Follows every fetch of [work]; one that completes while nothing plays starts playing, except original frames. */
    private fun watchUgoira(work: Illust) {
        if (watchingUgoira) return
        watchingUgoira = true
        viewModelScope.launch {
            UgoiraStore.workStates(work.id).collect { fetches ->
                ugoiraFetches.value = fetches
                if (ugoiraShown.value != null || ugoiraMissing.value) return@collect
                val ready = fetches.filter { it.key != UgoiraResolution.Original && it.value is UgoiraFetch.Ready }.keys.maxOrNull()
                if (ready != null) showUgoira(work, UgoiraPlaybackPlan(ready, null))
            }
        }
    }

    private fun ugoiraView(shown: UgoiraShown?): Flow<UgoiraView> {
        shown ?: return flowOf(UgoiraView.Idle)
        val now = shown.plan.playNow?.let { UgoiraStore.state(UgoiraKey(shown.id, it)) } ?: flowOf(null)
        val fetched = shown.plan.fetch?.let { UgoiraStore.state(UgoiraKey(shown.id, it)) } ?: flowOf(null)
        return combine(now, fetched, ::ugoiraView)
    }

    private fun leasePlayed(view: UgoiraView) {
        val key = (view as? UgoiraView.Playing)?.ready?.key
        if (ugoiraLease?.first == key) return
        ugoiraLease?.second?.close()
        ugoiraLease = key?.let { it to UgoiraStore.lease(it) }
    }

    /**
     * Plays [resolution]: right away when it, or a better source, is cached (a ZIP saved by this app counts); otherwise
     * the best cached source plays while [resolution] loads, and replaces it when ready.
     */
    internal fun playUgoira(resolution: UgoiraResolution = ugoiraPlaybackResolution(appSettings.imageQuality)) {
        val work = illust
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { UgoiraStore.cachedOrSaved(work.id, Works.ugoiraSource(work)) }
            showUgoira(work, planUgoiraPlayback(resolution, cached))
        }
    }

    /**
     * On opening a work: plays the best cached source, and shows the progress of any fetch of the work, such as a
     * download or a fetch left running by an earlier visit. Original frames play only when chosen.
     */
    private fun resumeUgoira(work: Illust) {
        watchUgoira(work)
        viewModelScope.launch {
            val best = (withContext(Dispatchers.IO) { UgoiraStore.cached(work.id) } - UgoiraResolution.Original).maxOrNull()
            if (best != null && ugoiraShown.value == null) showUgoira(work, UgoiraPlaybackPlan(best, null))
        }
    }

    private fun showUgoira(
        work: Illust,
        plan: UgoiraPlaybackPlan,
    ) {
        val shown = UgoiraShown(work.id, plan)
        // Holding keeps a paused download from stopping a fetch this page waits for; closing the page does not stop it.
        shown.keys.forEach { UgoiraStore.hold(it, foreground = true) }
        ugoiraShown.value?.keys?.forEach { UgoiraStore.release(it, foreground = true, cancel = false) }
        ugoiraMissing.value = false
        ugoiraShown.value = shown
        val source = Works.ugoiraSource(work)
        shown.keys.forEach { UgoiraStore.load(it, source) }
    }

    /** The played ZIP could not be read: forget it and offer to play again, which fetches it anew. */
    internal fun onUgoiraUnreadable(ready: UgoiraFetch.Ready) {
        UgoiraStore.forgetMissing(ready.key)
        ugoiraMissing.value = true
    }

    override fun onCleared() {
        ugoiraShown.value?.keys?.forEach { UgoiraStore.release(it, foreground = true, cancel = false) }
        ugoiraLease?.second?.close()
        super.onCleared()
    }

    private fun showIllust(illust: Illust) {
        val canonical = IllustCacheRepo.update(illust.id, illust)
        _illustDetail.value = canonical
        if (canonical.isUgoira) resumeUgoira(canonical)
        _likeIllust.value = canonical.is_bookmarked
        _followUser.value = canonical.user.is_followed
        updateFollowPrivacy(canonical.user.id, canonical.user.is_followed)
    }

    fun firstGet(pid: Int) {
        _detailFailed.value = false
        IllustCacheRepo.get(pid)?.let {
            showIllust(it)
            return
        }
        viewModelScope.launchCatching({
            retrofit.api.getIllust(pid)
        }, {
            showIllust(it.illust)
        }, {
            Toasty.show("Failed pid:$pid ${it.message}", Toast.LENGTH_LONG)
            _detailFailed.value = true
        })
    }

    internal fun onRelated(
        trigger: RelatedLoadTrigger,
        autoLoad: RelatedAutoLoad,
    ) {
        viewModelScope.launch {
            when (related.value.relatedLoadRequest(autoLoad, trigger)) {
                RelatedLoadRequest.First -> relatedPager.refresh()
                RelatedLoadRequest.More -> relatedPager.loadMore()
                RelatedLoadRequest.Retry -> relatedPager.retry()
                null -> Unit
            }
        }
    }

    fun likeUser(
        showReminder: Boolean = true,
        onConfirmed: () -> Unit = {},
    ) {
        if (_followUser.value) {
            unfollowUser(showReminder, onConfirmed)
        } else {
            setFollowPrivacy(privateFollow = false, showReminder = showReminder, onConfirmed = onConfirmed)
        }
    }

    fun unfollowUser(
        showReminder: Boolean = true,
        onConfirmed: () -> Unit = {},
    ) = InteractionUtil.unfollow(illust.user, showReminder, onConfirmed)

    fun setFollowPrivacy(
        privateFollow: Boolean,
        showReminder: Boolean = true,
        onConfirmed: () -> Unit = {},
    ) {
        InteractionUtil.follow(illust.user, privateFollow, showReminder) {
            followPrivacyRequest?.cancel()
            _privateFollow.value = privateFollow
            onConfirmed()
        }
    }

    private fun updateFollowPrivacy(
        userId: Int,
        followed: Boolean,
    ) {
        followPrivacyRequest?.cancel()
        if (!followed) {
            _privateFollow.value = false
            return
        }
        followPrivacyRequest =
            viewModelScope.launch {
                launchCatching(
                    { retrofit.api.getFollowDetail(userId) },
                    { _privateFollow.value = it.follow_detail.restrict == Restrict.PRIVATE.value },
                    { Toasty.show(R.string.detail_follow_privacy_failed) },
                )
            }
    }
}
