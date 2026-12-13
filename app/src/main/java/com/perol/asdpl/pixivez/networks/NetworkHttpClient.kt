package com.perol.asdpl.pixivez.networks

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp foundation for API, image, and download clients.
 *
 * Pixiv serves virtually all thumbnails and full-resolution images from a single CDN host
 * (`i.pximg.net`), so OkHttp's default `maxRequestsPerHost = 5` serializes a 12-20 card grid
 * into slow waves. Raising the per-host cap and warm connection pool eliminates head-of-line
 * stalls during scrolling and prefetching while keeping memory bounded.
 */
internal object NetworkHttpClient {
    internal const val MAX_REQUESTS = 64
    internal const val MAX_REQUESTS_PER_HOST = 16
    internal const val MAX_IDLE_CONNECTIONS = 16
    internal const val KEEP_ALIVE_MINUTES = 5L

    val root: OkHttpClient =
        OkHttpClient
            .Builder()
            .dispatcher(
                Dispatcher().apply {
                    maxRequests = MAX_REQUESTS
                    maxRequestsPerHost = MAX_REQUESTS_PER_HOST
                },
            ).connectionPool(ConnectionPool(MAX_IDLE_CONNECTIONS, KEEP_ALIVE_MINUTES, TimeUnit.MINUTES))
            .retryOnConnectionFailure(true)
            .build()
}
