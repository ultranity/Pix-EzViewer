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

package com.perol.asdpl.pixivez.feature.user

import android.net.Uri
import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.data.model.UserDetail
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.illust.list.Restrict
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody

class UserMViewModel : BaseViewModel() {
    private val _userDetail = MutableStateFlow<UserDetail?>(null)
    val userDetail = _userDetail.asStateFlow()
    private val _userDetailLoading = MutableStateFlow(false)
    val userDetailLoading = _userDetailLoading.asStateFlow()
    private val _follow = MutableStateFlow(false)
    val follow = _follow.asStateFlow()
    private val _privateFollowed = MutableStateFlow(false)
    val privateFollowed = _privateFollowed.asStateFlow()
    val currentTab = MutableStateFlow<Int?>(null)
    private var userId: Int? = null

    init {
        viewModelScope.launch {
            UserCacheRepo.changes.collect { change ->
                if (change.id == userId) {
                    _follow.value = change.followed
                    if (!change.followed) _privateFollowed.value = false
                }
            }
        }
    }

    fun showUser(user: User) {
        userId = user.id
        _follow.value = UserCacheRepo.get(user.id)?.is_followed ?: user.is_followed
    }

    fun getData(userid: Int) {
        if (_userDetailLoading.value) return
        _userDetailLoading.value = true
        viewModelScope.launch {
            try {
                retrofit.api.getUserDetail(userid).let {
                    showUser(it.user)
                    _userDetail.value = it
                    if (_follow.value) {
                        retrofit.api.getFollowDetail(userid).let {
                            _privateFollowed.value = _follow.value &&
                                it.follow_detail.restrict == Restrict.Private.apiValue
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _userDetailLoading.value = false
            }
        }
    }

    fun onFabClick() {
        val user = userDetail.value?.user ?: return
        if (follow.value) {
            InteractionUtil.unfollow(user)
        } else {
            InteractionUtil.follow(user) { _privateFollowed.value = false }
        }
    }

    fun onFabLongClick() {
        val user = userDetail.value?.user ?: return
        val privateFollow = !privateFollowed.value
        InteractionUtil.follow(user, privateFollow) { _privateFollowed.value = privateFollow }
    }

    fun tryToChangeProfile(uri: Uri) {
        viewModelScope.launch {
            try {
                val (name, bytes) =
                    withContext(Dispatchers.IO) {
                        Storage.displayName(uri) to Storage.openInput(uri).use { it.readBytes() }
                    }
                val builder = MultipartBody.Builder()
                builder.setType(MultipartBody.FORM)
                val body = bytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                builder.addFormDataPart("profile_image", name, body)
                retrofit.api
                    .postUserProfileEdit(builder.build().part(0))
                    .let {
                        Toasty.show(R.string.upload_success)
                    }
            } catch (e: Exception) {
                Toasty.show(R.string.update_failed)
            }
        }
    }

    fun insertHistory(user: User) {
        val historyDatabase = HistoryDatabase.getInstance(PxEZApp.instance)
        CoroutineScope(Dispatchers.IO).launch {
            val ee = historyDatabase.viewHistoryDao().getEntity(user.id, true)
            if (ee != null) {
                // ee.thumb = user.profile_image_urls.medium
                // ee.title = user.name
                historyDatabase.viewHistoryDao().increment(ee)
            } else {
                historyDatabase.viewHistoryDao().insert(
                    HistoryEntity(user.id, user.name, user.profile_image_urls.medium, true),
                )
            }
        }
    }
}
