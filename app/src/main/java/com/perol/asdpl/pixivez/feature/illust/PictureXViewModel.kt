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
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.Restrict
import com.perol.asdpl.pixivez.data.model.UgoiraMetadataBean
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.download.SkippedDownload
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.illust.list.toPage
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

internal enum class UgoiraLoadState { Idle, Loading, Ready, Failed }

class PictureXViewModel : BaseViewModel() {
    private val _illustDetail = MutableStateFlow<Illust?>(null)
    val illustDetail = _illustDetail.asStateFlow()
    private val _detailFailed = MutableStateFlow(false)
    val detailFailed = _detailFailed.asStateFlow()
    private val _ugoiraDetail = MutableStateFlow<UgoiraMetadataBean?>(null)
    val ugoiraDetail = _ugoiraDetail.asStateFlow()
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
    private val _progress = MutableStateFlow(0)
    val progress = _progress.asStateFlow()
    private val _ugoiraLoadState = MutableStateFlow(UgoiraLoadState.Idle)
    internal val ugoiraLoadState = _ugoiraLoadState.asStateFlow()
    private val encoding = AtomicBoolean()
    private val zipMutex = Mutex()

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
    val duration: Int
        get() = ugoiraDetail.value!!.frames[0].delay

    internal suspend fun downloadUgoira(): SkippedDownload? {
        val metadata = ugoiraDetail.value ?: loadUgoiraMetadata(illust.id)
        return Works.ugoiraDownloadAll(illust.extendUgoira(metadata.frames.size))
    }

    private val saveStem by lazy { Works.parseSaveFormat(illust).substringBeforeLast(".") }
    private val zipTarget by lazy { Works.downloadTarget(illust, "$saveStem.zip") }
    private val gifTarget by lazy { Works.downloadTarget(illust, "$saveStem.gif") }
    val fileCachedZIP by lazy {
        File(PxEZApp.instance.cacheDir.toString() + File.separatorChar + illust.id + ".zip")
    }
    private val fileCachedZIPTemp by lazy {
        File(PxEZApp.instance.cacheDir.toString() + File.separatorChar + illust.id + ".zip.tmp")
    }
    private val fileCachedGIF by lazy {
        File(PxEZApp.instance.cacheDir.toString() + File.separatorChar + illust.id + ".gif")
    }

    /** Fills [fileCachedZIP] from a previously saved zip; playback and encoding read the cache. */
    private suspend fun restoreCachedZip(): Boolean {
        if (fileCachedZIP.exists()) return true
        val saved = Storage.find(zipTarget) ?: return false
        Storage.openInput(saved.uri).use { input ->
            fileCachedZIPTemp.outputStream().use { input.copyTo(it) }
        }
        return fileCachedZIPTemp.renameTo(fileCachedZIP)
    }

    private fun alreadySaved(target: List<String>): Boolean {
        val saved = Storage.find(target) ?: return false
        FeedbackKind.DownloadSaved.show {
            Toasty.show("${PxEZApp.instance.getString(R.string.alreadysaved)}:${saved.name}")
        }
        return true
    }

    suspend fun saveZIP() {
        if (alreadySaved(zipTarget)) return
        prepareUgoiraZip()
        Works.save(illust, zipTarget, fileCachedZIP)
        FeedbackKind.DownloadSaved.toast(R.string.save_zip_success)
    }

    suspend fun saveGIF() {
        if (!encoding.compareAndSet(false, true)) {
            Toasty.show(R.string.already_encoding)
            return
        }
        try {
            if (alreadySaved(gifTarget)) return
            prepareUgoiraZip()
            withContext(Dispatchers.Default) {
                encodeUgoiraGif(fileCachedZIP, fileCachedGIF, ugoiraDetail.value!!.frames)
            }
            Works.save(illust, gifTarget, fileCachedGIF)
            FeedbackKind.DownloadSaved.toast(R.string.savegifsuccess)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Toasty.show(R.string.savegifsuccesserr)
            val message = "save GIF failed"
            Timber.tag("Ugoira").e(e, message)
            Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
        } finally {
            fileCachedGIF.delete()
            encoding.set(false)
        }
    }

    suspend fun loadUgoiraMetadata(id: Int) =
        withContext(Dispatchers.Main) {
            val resp = retrofit.api.getUgoiraMetadata(id)
            _ugoiraDetail.value = resp.ugoira_metadata
            resp.ugoira_metadata
        }

    fun loadUgoiraZip() {
        _progress.value = 0
        _ugoiraLoadState.value = UgoiraLoadState.Loading
        viewModelScope.launch(Dispatchers.IO) {
            val success =
                try {
                    prepareUgoiraZip()
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = "load ugoira zip failed"
                    Timber.tag("Ugoira").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                    false
                }
            _ugoiraLoadState.value = if (success) UgoiraLoadState.Ready else UgoiraLoadState.Failed
        }
    }

    private suspend fun prepareUgoiraZip() =
        zipMutex.withLock {
            val metadata = ugoiraDetail.value ?: loadUgoiraMetadata(illust.id)
            if (restoreCachedZip() && ZipFile(fileCachedZIP).isValidZipFile) return@withLock
            val medium = metadata.zip_urls.medium
            val quality = appSettings.imageQuality
            val mediaUrl =
                if (maxOf(quality, appSettings.downloadQuality) == 0) {
                    medium
                } else {
                    medium.replace("600x600", "1920x1080")
                }
            downloadUgoiraZip(mediaUrl)
        }

    private suspend fun downloadUgoiraZip(mediaURL: String) {
        val response = retrofit.gif.getGIFFile(mediaURL)
        val totalLen = response.contentLength()
        var bytesCopied: Long = 0
        fileCachedZIPTemp.delete()
        response.byteStream().use { input ->
            fileCachedZIPTemp.outputStream().use { output ->
                val buffer = ByteArray(8 * 1024)
                var bytes = input.read(buffer)
                while (bytes >= 0) {
                    output.write(buffer, 0, bytes)
                    bytesCopied += bytes
                    bytes = input.read(buffer)
                    if (totalLen > 0) _progress.value = (100 * bytesCopied / totalLen).toInt()
                }
            }
        }
        if (!fileCachedZIPTemp.renameTo(fileCachedZIP)) {
            throw IOException("Cannot move ugoira ZIP into cache")
        }
    }

    private fun showIllust(illust: Illust) {
        val canonical = IllustCacheRepo.update(illust.id, illust)
        _illustDetail.value = canonical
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

// data class ProgressInfo(var now: Long, var all: Long)
