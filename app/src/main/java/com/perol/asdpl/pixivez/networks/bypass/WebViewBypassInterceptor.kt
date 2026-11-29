/*
 * ┌──────────────────────────────────────────────────────────────────────┐
 * │ WebViewBypassInterceptor —— shouldInterceptRequest 的统一分发:        │
 * │   追踪器→空;*.pximg.net→imageHttpClient;命中规则的 GET→按 endpoint   │
 * │   重发;其余/非 GET/失败→null(交还原生栈)。仅处理 GET。               │
 * └──────────────────────────────────────────────────────────────────────┘
 */
package com.perol.asdpl.pixivez.networks.bypass

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import com.perol.asdpl.pixivez.networks.ImageDnsHosts
import com.perol.asdpl.pixivez.networks.NetworkHttpClient
import com.perol.asdpl.pixivez.networks.PixivApiHosts
import com.perol.asdpl.pixivez.networks.RestClient
import com.perol.asdpl.pixivez.networks.applyApiNetwork
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class WebViewBypassInterceptor(
    private val ua: String,
) {
    private val blocked =
        setOf(
            "d.pixiv.org",
            "connect.facebook.net",
            "platform.twitter.com",
            "www.google-analytics.com",
        )
    private val clientCache = ConcurrentHashMap<Pair<String, Endpoint>, OkHttpClient>()
    private val pixivClient by lazy {
        NetworkHttpClient.root
            .newBuilder()
            .applyApiNetwork()
            .build()
    }

    fun intercept(request: WebResourceRequest): WebResourceResponse? {
        val host = request.url.host ?: return null
        if (host in blocked) {
            return WebResourceResponse(
                "application/javascript",
                "UTF-8",
                ByteArrayInputStream(ByteArray(0)),
            )
        }
        if (!request.method.equals("GET", true)) return null // 非 GET:放行(无 body)
        if (ImageDnsHosts.contains(host)) return reissue(request, RestClient.imageHttpClient)
        if (host in PixivApiHosts.HOSTS) return reissue(request, pixivClient)

        val rule = BypassRuleStore.match(host) ?: return null
        val ep = BypassResolver.resolve(host, rule) ?: return null
        return reissue(request, clientFor(host, ep))
    }

    private fun clientFor(
        host: String,
        ep: Endpoint,
    ): OkHttpClient =
        clientCache.getOrPut(host to ep) {
            NetworkHttpClient.root
                .newBuilder()
                .applyEndpoint(host, ep)
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }

    private fun reissue(
        request: WebResourceRequest,
        client: OkHttpClient,
    ): WebResourceResponse? =
        try {
            val rb =
                Request
                    .Builder()
                    .url(request.url.toString())
                    .get()
                    .header("User-Agent", ua)
            val skipHeaders = setOf("user-agent", "host", "accept-encoding")
            request.requestHeaders.forEach { (k, v) -> if (k.lowercase() !in skipHeaders) rb.header(k, v) }
            val resp = client.newCall(rb.build()).execute()
            // Set-Cookie 多值头无法在 Map<String,String> 里保留,提前注入 CookieManager
            val cookieManager = CookieManager.getInstance()
            resp.headers("Set-Cookie").forEach { cookieManager.setCookie(request.url.toString(), it) }

            val type = resp.headers["content-type"]?.substringBefore(";")?.trim() ?: "text/html"
            WebResourceResponse(type, "UTF-8", resp.body?.byteStream()).also {
                it.responseHeaders =
                    resp.headers.toMap().toMutableMap().apply {
                        // 去掉已由 CookieManager 处理的 set-cookie,避免多值折叠丢失
                        keys.removeIf { k -> k.lowercase() == "set-cookie" }
                        remove("access-control-allow-origin")
                        put("Access-Control-Allow-Origin", "*")
                    }
            }
        } catch (e: Exception) {
            null
        } // 失败放行原生栈
}
