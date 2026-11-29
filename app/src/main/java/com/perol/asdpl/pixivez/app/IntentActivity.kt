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

package com.perol.asdpl.pixivez.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.model.ErrorResponse
import com.perol.asdpl.pixivez.feature.account.observeAccount
import com.perol.asdpl.pixivez.feature.account.showAccountLoading
import com.perol.asdpl.pixivez.feature.home.MainActivity
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import com.perol.asdpl.pixivez.networks.Pkce
import com.perol.asdpl.pixivez.networks.RestClient
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.networks.api.OAuthSecureService
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException

class IntentActivity : RinkActivity() {
    companion object {
        fun start(
            context: Context,
            string: String,
        ) {
            val intent = Intent(context, IntentActivity::class.java).setAction("intent.action")
            intent.data = string.toUri()
            context.startActivity(intent)
        }

        fun start(
            context: Context,
            uri: Uri,
        ) {
            val intent = Intent(context, IntentActivity::class.java).setAction("intent.action")
            intent.data = uri
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri =
            intent.data ?: run {
                finish()
                return
            }
        showAccountLoading()
        if (uri.scheme == "pixiv" && uri.host == "account" && uri.path == "/login") {
            val code = uri.getQueryParameter("code")
            if (code.isNullOrBlank()) {
                Toasty.show(R.string.error_unknown, Toast.LENGTH_LONG, context = this)
                finish()
                return
            }
            lifecycleScope.launch {
                tryLogin(code)
                finish()
            }
        } else {
            observeAccount {
                route(uri)
                finish()
            }
        }
    }

    private fun route(uri: Uri) {
        val segment = uri.pathSegments
        if (uri.scheme == "pixiv") {
            when (uri.host) {
                "users" -> {
                    openId(segment.firstOrNull()) { UserMActivity.start(this, it) }
                    return
                }
                "illusts" -> {
                    openId(segment.firstOrNull()) { PictureActivity.start(this, it) }
                    return
                }
            }
        }
        if (uri.host == "pixiv.me") {
            startActivity(
                Intent(this, WebViewActivity::class.java)
                    .setAction("view.pixiv.me")
                    .putExtra("url", uri.toString()),
            )
            return
        }
        val artworkPath = segment.indexOf("artworks")
        if (artworkPath >= 0) {
            openId(segment.getOrNull(artworkPath + 1)) { PictureActivity.start(this, it) }
            return
        }
        if (segment.size == 2 || segment.size == 3) {
            when (segment[segment.size - 2]) {
                "users", "u" -> {
                    openId(segment.last()) { UserMActivity.start(this, it) }
                    return
                }
                "i" -> {
                    openId(segment.last()) { PictureActivity.start(this, it) }
                    return
                }
            }
        }
        uri.getQueryParameter("illust_id")?.let {
            openId(it) { id -> PictureActivity.start(this, id) }
            return
        }
        uri.getQueryParameter("id")?.let {
            openId(it) { id -> UserMActivity.start(this, id) }
            return
        }
        if (uri.encodedSchemeSpecificPart.contains("/fanbox/creator/")) {
            openId(segment.getOrNull(segment.indexOf("creator") + 1)) { UserMActivity.start(this, it) }
        }
    }

    private inline fun openId(
        value: String?,
        open: (Int) -> Unit,
    ) {
        val id = value?.toIntOrNull()
        if (id == null) Toasty.show(R.string.wrong_id, Toast.LENGTH_LONG, context = this) else open(id)
    }

    private suspend fun tryLogin(code: String) {
        val oAuthSecureService =
            RestClient.retrofitOauthSecure.create(OAuthSecureService::class.java)
        Toasty.show(R.string.try_to_login, Toast.LENGTH_LONG)
        try {
            val result = oAuthSecureService.postAuthTokenX(code, Pkce.getPkce().verify)
            AppDataRepo.insertUser(result.user.toUserEntity(result.refresh_token, result.access_token))
            Toasty.show(R.string.login_success)
            val intent =
                Intent(this@IntentActivity, MainActivity::class.java)
                    .setAction("login.success")
                    .apply {
                        // 避免循环添加账号导致相同页面嵌套。或者在添加账号（登录）成功时回到账号列表页面而不是导航至新的主页
                        flags =
                            Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK
                        // Or launchMode = "singleTop|singleTask"
                    }
            startActivity(intent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is HttpException) {
                try {
                    val errorBody =
                        e
                            .response()
                            ?.errorBody()
                            ?.string()
                            .orEmpty()
                    val errorResponse = gson.decodeFromString<ErrorResponse>(errorBody)
                    var errMsg = "${e.message}\n${errorResponse.errors.system.message}"
                    Timber.tag(className).e(errMsg)
                    errMsg =
                        if (errorResponse.has_error &&
                            errorResponse.errors.system.message.contains(
                                Regex(""".*103:.*"""),
                            )
                        ) {
                            getString(R.string.error_invalid_account_password)
                        } else {
                            getString(R.string.error_unknown) + "\n" + errMsg
                        }
                    Toasty.show(errMsg, Toast.LENGTH_LONG)
                } catch (e1: IOException) {
                    Toasty.show(e.message.toString(), Toast.LENGTH_LONG)
                }
            } else {
                Toasty.show("${e.message}", Toast.LENGTH_LONG, context = applicationContext)
            }
        }
    }
}
