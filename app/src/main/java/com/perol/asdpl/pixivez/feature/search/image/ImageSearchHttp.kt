package com.perol.asdpl.pixivez.feature.search.image

import com.perol.asdpl.pixivez.networks.NetworkHttpClient
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal data class SearchResponse(
    val url: HttpUrl,
    val body: String,
    val code: Int,
    val cloudflareChallenge: Boolean,
)

private val imageSearchClient =
    NetworkHttpClient.root
        .newBuilder()
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val response = chain.proceed(chain.request())
            // OkHttp otherwise repeats a 503 once if Retry-After is zero.
            if (response.code == 503) response.newBuilder().removeHeader("Retry-After").build() else response
        }.build()

internal suspend fun fetchImageSearch(
    request: Request,
    acceptedErrorCodes: Set<Int> = emptySet(),
    readBody: Boolean = true,
): SearchResponse =
    suspendCancellableCoroutine { continuation ->
        val call = imageSearchClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(
                    call: Call,
                    e: IOException,
                ) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(
                    call: Call,
                    response: Response,
                ) {
                    val result =
                        try {
                            response.use {
                                val challenge = it.header("cf-mitigated") == "challenge"
                                if (!challenge && !it.isSuccessful && it.code !in acceptedErrorCodes) {
                                    throw ImageSearchFailure(
                                        if (it.code == 429) SearchProblem.RATE_LIMIT else SearchProblem.NETWORK,
                                    )
                                }
                                SearchResponse(it.request.url, if (readBody) it.body?.string().orEmpty() else "", it.code, challenge)
                            }
                        } catch (e: IOException) {
                            continuation.resumeWithException(e)
                            return
                        }
                    continuation.resume(result)
                }
            },
        )
    }

// Browser upload requests use PicImageSearch's desktop user agent.
internal const val IMAGE_SEARCH_BROWSER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/139.0.0.0 Safari/537.36"
