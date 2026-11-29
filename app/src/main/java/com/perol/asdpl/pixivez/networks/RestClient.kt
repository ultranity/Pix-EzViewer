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

package com.perol.asdpl.pixivez.networks

import androidx.core.app.LocaleManagerCompat
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.networks.ServiceFactory.build
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object RestClient {
    private const val APP_OS = "Android"
    private val App_OS_Version = android.os.Build.VERSION.RELEASE
    private const val APP_VER = "7.13.3"
    val UA =
        "Pixiv${APP_OS}App/$APP_VER (${APP_OS} ${App_OS_Version}; ${android.os.Build.MODEL})"
    private const val HASH_SALT =
        "28c1fdd170a5204386cb1313c7077b34f83e4aaf4aa829ce78c231e05b0bae2c"
    private val acceptLanguage: String
        get() =
            (
                LocaleManagerCompat.getApplicationLocales(PxEZApp.instance)[0]
                    ?: Locale.getDefault()
            ).toLanguageTag()

    val downloadHttpClient: OkHttpClient by lazy {
        NetworkHttpClient.root
            .newBuilder()
            .addInterceptor { chain ->
                val request =
                    chain
                        .request()
                        .newBuilder()
                        .header("User-Agent", UA)
                        .header("Referer", "https://www.pixiv.net/")
                        .build()
                chain.proceed(request)
            }.applyImageNetwork()
            .build()
    }

    val imageHttpClient: OkHttpClient by lazy {
        NetworkHttpClient.root
            .newBuilder()
            .addInterceptor { chain ->
                val original = chain.request()
                val request =
                    original
                        .newBuilder()
                        .apply { if (appSettings.imageMirrorEnabled) url(Works.mirrorLink(original.url.toString())) }
                        .header("User-Agent", UA)
                        .header("Accept-Language", acceptLanguage)
                        .header("Referer", "https://app-api.pixiv.net/")
                        .build()
                chain.proceed(request)
            }.applyImageNetwork()
            .addInterceptor(ProgressInterceptor())
            .build()
    }

    val retrofitAppApi: Retrofit by lazy {
        build("https://app-api.pixiv.net", okHttpClient("app-api.pixiv.net", needAuth = true))
    }
    val gifAppApi = build("https://oauth.secure.pixiv.net", imageHttpClient)

    val retrofitOauthSecure by lazy {
        build("https://oauth.secure.pixiv.net", okHttpClient("oauth.secure.pixiv.net"))
    }

    private fun encode(text: String) =
        MessageDigest
            .getInstance("MD5")
            .digest(text.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private fun clientHeaderRequest(original: Request): Request.Builder {
        val isoDate = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZZZZZ", Locale.US).format(Date())
        return original
            .newBuilder()
            .header("User-Agent", UA)
            .header("App-OS", APP_OS)
            .header("App-OS-Version", App_OS_Version)
            .header("App-Version", APP_VER)
            .header("Accept-Language", acceptLanguage)
            .header("X-Client-Time", isoDate)
            .header("X-Client-Hash", encode("$isoDate$HASH_SALT"))
    }

    private fun okHttpClient(
        host: String,
        needAuth: Boolean = false,
    ): OkHttpClient {
        val builder = NetworkHttpClient.root.newBuilder()
        builder.apply {
            if (needAuth) {
                addInterceptor(
                    AuthUpdateInterceptor(
                        addAuthHeaders = { request ->
                            if (request.url.host == host) {
                                val user = (AppDataRepo.accountState.value as? AccountState.Ready)?.user
                                clientHeaderRequest(request)
                                    .apply {
                                        if (user != null) {
                                            header("Authorization", user.Authorization)
                                        } else {
                                            removeHeader("Authorization")
                                        }
                                    }.build()
                            } else {
                                request
                            }
                        },
                        currentAuthorization = {
                            (AppDataRepo.accountState.value as? AccountState.Ready)
                                ?.user
                                ?.Authorization
                                .orEmpty()
                        },
                        currentAccountId = {
                            (AppDataRepo.accountState.value as? AccountState.Ready)?.user?.Id
                        },
                        refreshIfCurrent = { failedAuthorization ->
                            runBlocking {
                                RefreshToken
                                    .getInstance()
                                    .refreshIfCurrentAccessToken(failedAuthorization)
                            }
                        },
                        onRefreshTokenRejected = { accountId, authorization ->
                            RefreshToken.getInstance().requireLogin(accountId, authorization)
                        },
                    ),
                )
            } else {
                addInterceptor { chain -> chain.proceed(clientHeaderRequest(chain.request()).build()) }
            }
            applyApiNetwork()
            connectTimeout(10, TimeUnit.SECONDS)
            readTimeout(10, TimeUnit.SECONDS)
            writeTimeout(20, TimeUnit.SECONDS)
        }
        return builder.build()
    }
}
