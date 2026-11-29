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

package com.perol.asdpl.pixivez.ui.pic

import android.widget.Toast
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.base.KotlinUtil.launchCatching
import com.perol.asdpl.pixivez.core.paging.LoadState
import com.perol.asdpl.pixivez.core.paging.NextUrlPager
import com.perol.asdpl.pixivez.core.toPage
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.BookmarkDetailBean
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.UgoiraMetadataBean
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.IllustCacheRepo
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.services.Works
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.lingala.zip4j.ZipFile
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import timber.log.Timber

class PictureXViewModel : BaseViewModel() {
    val illustDetail = MutableLiveData<Illust?>()
    val ugoiraDetail = MutableLiveData<UgoiraMetadataBean>()
    private val relatedPager = NextUrlPager(
        firstPage = { retrofit.api.getIllustRelated(illust.id).toPage() },
        nextPage = { retrofit.getIllustNext(it).toPage() },
    )
    val related = relatedPager.state
    val likeIllust = MutableLiveData<Boolean>()
    val followUser = MutableLiveData<Boolean>()
    var tags = MutableLiveData<BookmarkDetailBean>()
    val progress = MutableLiveData<Int>()
    val downloadUgoiraZipSuccess = MutableLiveData<Boolean>()
    private val encoding = AtomicBoolean()
    private val zipMutex = Mutex()
    private val illust: Illust
        get() = illustDetail.value!!
    val duration: Int
        get() = ugoiraDetail.value!!.frames[0].delay

    suspend fun downloadUgoira() {
        val metadata = ugoiraDetail.value ?: loadUgoiraMetadata(illust.id)
        Works.ugoiraDownloadAll(illust.extendUgoira(metadata.frames.size))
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
        Toasty.show(
            "${PxEZApp.instance.getString(R.string.alreadysaved)}:${saved.name}"
        )
        return true
    }

    suspend fun saveZIP() {
        if (alreadySaved(zipTarget)) return
        prepareUgoiraZip()
        Works.save(illust, zipTarget, fileCachedZIP)
        Toasty.show(R.string.save_zip_success)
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
            Toasty.show(R.string.savegifsuccess)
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

    suspend fun loadUgoiraMetadata(id: Int) = withContext(Dispatchers.Main) {
        val resp = retrofit.api.getUgoiraMetadata(id)
        ugoiraDetail.value = resp.ugoira_metadata
        resp.ugoira_metadata
    }

    fun loadUgoiraZip() {
        progress.value = 0
        viewModelScope.launch(Dispatchers.IO) {
            val success = try {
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
            downloadUgoiraZipSuccess.postValue(success)
        }
    }

    private suspend fun prepareUgoiraZip() = zipMutex.withLock {
        val metadata = ugoiraDetail.value ?: loadUgoiraMetadata(illust.id)
        if (restoreCachedZip() && ZipFile(fileCachedZIP).isValidZipFile) return@withLock
        val medium = metadata.zip_urls.medium
        val quality = appSettings.imageQuality
        val mediaUrl = if (maxOf(quality, appSettings.downloadQuality) == 0) medium
            else medium.replace("600x600", "1920x1080")
        downloadUgoiraZip(mediaUrl)
    }

    private suspend fun downloadUgoiraZip(mediaURL: String) {
        Timber.tag("GIF").d(mediaURL)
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
                    if (totalLen > 0) progress.postValue((100 * bytesCopied / totalLen).toInt())
                }
            }
        }
        if (!fileCachedZIPTemp.renameTo(fileCachedZIP)) {
            throw IOException("Cannot move ugoira ZIP into cache")
        }
    }

    private fun showIllust(illust: Illust) {
        val canonical = IllustCacheRepo.update(illust.id, illust)
        illustDetail.value = canonical
        likeIllust.value = canonical.is_bookmarked
    }

    fun firstGet(pid: Int) {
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
            illustDetail.value = null
        })
    }

    fun getRelated() {
        val state = related.value
        if (state.loadState == LoadState.Idle && state.nextUrl == null) {
            viewModelScope.launch { relatedPager.refresh() }
        }
    }

    fun fabClick() {
        if (!illust.is_bookmarked) {
            InteractionUtil.like(illust, null) //{ likeIllust.value = true }
        } else {
            InteractionUtil.unlike(illust) //{ likeIllust.value = false }
        }
    }

    fun onLoadTags() {
        if (illustDetail.value != null) {
            viewModelScope.launch {
                retrofit.api.getIllustBookmarkDetail(illust.id)
                    .let { tags.value = it.bookmark_detail }
            }
        }
    }

    fun onDialogClick(private: Boolean) {
        val needActionLike = !illust.is_bookmarked or private
        if (needActionLike) {
            //TODO: default tag to add?
            val tagList =
                tags.value?.tags?.mapNotNull { if (it.is_registered) it.name else null }
            if (private) illust.x_restrict = 1 //TODO: add setting for mark private => x_restrict=1
            InteractionUtil.like(illust, tagList, private) //{ likeIllust.value = true }
        } else {
            InteractionUtil.unlike(illust) //{ likeIllust.value = false }
        }
    }

    fun likeUser() {
        val user = illust.user
        if (!user.is_followed)
            InteractionUtil.follow(user) {
                followUser.value = true
            }
        else
            InteractionUtil.unfollow(user) {
                followUser.value = false
            }
    }

    fun onLoadMoreRelated() {
        viewModelScope.launch {
            if (related.value.loadState is LoadState.Error) relatedPager.retry()
            else relatedPager.loadMore()
        }
    }
}

//data class ProgressInfo(var now: Long, var all: Long)
