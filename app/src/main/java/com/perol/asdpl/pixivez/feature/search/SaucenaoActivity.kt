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

package com.perol.asdpl.pixivez.feature.search

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ActivitySaucenaoBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.networks.NetworkHttpClient
import com.perol.asdpl.pixivez.networks.RestClient
import com.perol.asdpl.pixivez.networks.api.SaucenaoService
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import org.jsoup.Jsoup
import retrofit2.Retrofit
import timber.log.Timber
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.util.Date

class SaucenaoActivity : RinkActivity() {
    private val pickImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri?.let(::search)
        }
    private lateinit var binding: ActivitySaucenaoBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySaucenaoBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.fab.setOnClickListener {
            pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        val httpLoggingInterceptor =
            HttpLoggingInterceptor { message ->
                Timber.tag("aaa").d("a:$message")
            }
        httpLoggingInterceptor.level = HttpLoggingInterceptor.Level.BODY
        setSupportActionBar(binding.toolbar)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        val builder1 = NetworkHttpClient.root.newBuilder()
        builder1
            .addInterceptor(
                Interceptor { chain ->
                    val original = chain.request()
                    val requestBuilder =
                        original
                            .newBuilder()
                            .header("User-Agent", RestClient.UA)
                            .addHeader("referer", "https://app-api.pixiv.net/")
                    val request = requestBuilder.build()
                    chain.proceed(request)
                },
            ).addInterceptor(httpLoggingInterceptor)
            .dns(
                object : Dns {
                    override fun lookup(hostname: String): List<InetAddress> {
                        val list = ArrayList<InetAddress>()
                        try {
                            list.addAll(Dns.SYSTEM.lookup(hostname))
                        } catch (e: Exception) {
                            if (list.isEmpty()) {
                                list.add(InetAddress.getByName("45.32.0.237"))
                            }
                        }

                        return list
                    }
                },
            )
        val client = builder1.build()
        val service: Retrofit =
            Retrofit
                .Builder()
                .baseUrl(
                    "https://saucenao.com",
                ).client(client)
                .build()
        binding.ssl.isChecked = false
        api = service.create(SaucenaoService::class.java)

        if (intent != null) {
            val action = intent.action
            val type = intent.type
            if (action != null && type != null) {
                if (action == Intent.ACTION_SEND && type.startsWith("image/")) {
                    intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let(::search)
                }
            }
        }
    }

    lateinit var api: SaucenaoService

    /** Re-encodes the picked/shared image as JPEG and uploads it. */
    private fun search(uri: Uri) {
        lifecycleScope.launchCatching({
            val jpeg =
                ByteArrayOutputStream()
                    .also { out ->
                        val image =
                            Storage.openInput(uri).use { BitmapFactory.decodeStream(it) }
                                ?: throw IOException("not an image: $uri")
                        image.compress(Bitmap.CompressFormat.JPEG, 100, out)
                    }.toByteArray()
            withContext(Dispatchers.Main) {
                Toasty.show(R.string.saucenao_compress_success, context = this@SaucenaoActivity)
            }
            val body =
                MultipartBody
                    .Builder()
                    .setType(MultipartBody.FORM)
                    .addFormDataPart("file", "${Date().time}.jpg", jpeg.toRequestBody("image/jpeg".toMediaTypeOrNull()))
                    .build()
            api.search(body.part(0))
        }, {
            Toasty.show(R.string.saucenao_upload_success, context = this)
            tryToParseHtml(it.string())
        }, {
            Toasty.show(getString(R.string.saucenao_upload_error) + it.message, Toast.LENGTH_LONG, context = this)
        })
    }

    private fun tryToParseHtml(string: String) {
        val arrayList = ArrayList<Int>()
        runBlocking {
            val doc = Jsoup.parse(string)
            val el = doc.select("a[href]")
            for (i in el.indices) {
                val url = el[i].attr("href")
                Timber.tag("w").d(url)
                if (url.startsWith("https://www.pixiv.net/member_illust.php")) {
                    url
                        .toUri()
                        .getQueryParameter("illust_id")
                        ?.toIntOrNull()
                        ?.let { arrayList.add(it) }
                } else if (url.startsWith("https://www.pixiv.net/artworks/")) {
                    url
                        .replace("https://www.pixiv.net/artworks/", "")
                        .toIntOrNull()
                        ?.let { arrayList.add(it) }
                }
            }
        }
        val bundle = Bundle()

        if (arrayList.isNotEmpty()) {
            val it = arrayList.toIntArray()
            Toasty.show("id: " + it[0].toString(), context = this)
            PictureActivity.start(this, it, 0)
        } else {
            Glide
                .with(this)
                .load(
                    ContextCompat.getDrawable(
                        this,
                        R.drawable.buzhisuocuo,
                    ),
                ).into(binding.imageview)
            // prevent CORS
            binding.webview.loadDataWithBaseURL(
                "https://saucenao.com",
                string,
                "text/html",
                "UTF-8",
                "",
            )
            binding.webview.settings.blockNetworkImage = false
            // webview.settings.javaScriptEnabled = true
            binding.webview.settings.userAgentString
            binding.webview.visibility = View.VISIBLE
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
        }
        return super.onOptionsItemSelected(item)
    }
}
