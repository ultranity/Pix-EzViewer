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
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Restrict
import com.perol.asdpl.pixivez.feature.download.UgoiraKey
import com.perol.asdpl.pixivez.feature.download.UgoiraPlaybackPlan
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution
import com.perol.asdpl.pixivez.feature.download.UgoiraStore
import com.perol.asdpl.pixivez.feature.download.planUgoiraPlayback
import com.perol.asdpl.pixivez.feature.download.ugoiraPlaybackResolution
import com.perol.asdpl.pixivez.feature.illust.list.toPage
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

    private val _ugoiraPlan = MutableStateFlow<UgoiraPlaybackPlan?>(null)

    /** The source playing now and the one loading; null until playback starts. */
    internal val ugoiraPlan = _ugoiraPlan.asStateFlow()

    internal fun ugoiraView(plan: UgoiraPlaybackPlan?): Flow<UgoiraView> {
        plan ?: return flowOf(UgoiraView.Idle)
        val id = illust.id
        val shown = plan.playNow?.let { UgoiraStore.state(UgoiraKey(id, it)) } ?: flowOf(null)
        val fetched = plan.fetch?.let { UgoiraStore.state(UgoiraKey(id, it)) } ?: flowOf(null)
        return combine(shown, fetched, ::ugoiraView)
    }

    /**
     * Plays [resolution]: right away when it, or a better source, is cached; otherwise the best cached source plays
     * while [resolution] loads, and replaces it when ready.
     */
    internal fun playUgoira(resolution: UgoiraResolution = ugoiraPlaybackResolution(appSettings.imageQuality)) {
        val work = illust
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { UgoiraStore.cached(work.id) }
            showUgoira(work, planUgoiraPlayback(resolution, cached))
        }
    }

    /** On opening a work: shows the best cached source and follows a fetch still running from an earlier visit. */
    private fun resumeUgoira(work: Illust) {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { UgoiraStore.cached(work.id) }
            val running = UgoiraStore.fetching(work.id).maxOrNull()
            val best = cached.maxOrNull()
            val plan =
                when {
                    running != null -> planUgoiraPlayback(running, cached)
                    best != null -> UgoiraPlaybackPlan(best, null)
                    else -> return@launch
                }
            showUgoira(work, plan)
        }
    }

    private fun showUgoira(
        work: Illust,
        plan: UgoiraPlaybackPlan,
    ) {
        _ugoiraPlan.value = plan
        val firstFrame = work.meta[0].original
        plan.playNow?.let { UgoiraStore.load(UgoiraKey(work.id, it), firstFrame) }
        plan.fetch?.let { UgoiraStore.load(UgoiraKey(work.id, it), firstFrame) }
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
        autoLoad: Boolean,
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
