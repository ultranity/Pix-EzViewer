package com.perol.asdpl.pixivez.networks

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkPerformanceTest {
    @Test
    fun httpClientRaisesPerHostConcurrencyForSingleCdnHost() {
        assertEquals(NetworkHttpClient.MAX_REQUESTS, NetworkHttpClient.root.dispatcher.maxRequests)
        assertEquals(NetworkHttpClient.MAX_REQUESTS_PER_HOST, NetworkHttpClient.root.dispatcher.maxRequestsPerHost)
        assertTrue(NetworkHttpClient.root.retryOnConnectionFailure)
    }

    @Test
    fun closingOneViewerLeavesOtherProgressListenersAndDetachesFromOpenResponses() {
        MockWebServer().use { server ->
            val url = server.url("/original.png")
            val client = OkHttpClient.Builder().addInterceptor(ProgressInterceptor()).build()
            val closed = mutableListOf<Int>()
            val visible = mutableListOf<Int>()
            val first = ProgressInterceptor.addListener(url.toString(), closed::add)
            val second = ProgressInterceptor.addListener(url.toString(), visible::add)
            try {
                server.enqueue(MockResponse().setBody("image bytes"))
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    first.close()
                    response.body!!.bytes()
                }
                assertTrue(closed.isEmpty())
                assertEquals(listOf(100), visible)
            } finally {
                first.close()
                second.close()
            }
        }
    }

    @Test
    fun computeProgressHandlesUnknownLengthAndLargeFilesSafely() {
        assertNull(ProgressInterceptor.computeProgress(1024L, -1L))
        assertNull(ProgressInterceptor.computeProgress(0L, 0L))
        assertEquals(0, ProgressInterceptor.computeProgress(0L, 1000L))
        assertEquals(50, ProgressInterceptor.computeProgress(500L, 1000L))
        assertEquals(100, ProgressInterceptor.computeProgress(1200L, 1000L))
        assertEquals(100, ProgressInterceptor.computeProgress(Long.MAX_VALUE, Long.MAX_VALUE))
        // >2GB file size should not overflow 32-bit integer arithmetic.
        assertEquals(50, ProgressInterceptor.computeProgress(1_500_000_000L, 3_000_000_000L))
    }
}
