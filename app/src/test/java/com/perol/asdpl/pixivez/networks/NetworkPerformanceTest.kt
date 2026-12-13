package com.perol.asdpl.pixivez.networks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap

class NetworkPerformanceTest {
    @Test
    fun httpClientRaisesPerHostConcurrencyForSingleCdnHost() {
        assertEquals(NetworkHttpClient.MAX_REQUESTS, NetworkHttpClient.root.dispatcher.maxRequests)
        assertEquals(NetworkHttpClient.MAX_REQUESTS_PER_HOST, NetworkHttpClient.root.dispatcher.maxRequestsPerHost)
        assertTrue(NetworkHttpClient.root.retryOnConnectionFailure)
    }

    @Test
    fun progressInterceptorUsesConcurrentMap() {
        assertTrue(ProgressInterceptor.LISTENER_MAP is ConcurrentHashMap)
    }

    @Test
    fun computeProgressHandlesUnknownLengthAndLargeFilesSafely() {
        assertNull(ProgressInterceptor.computeProgress(1024L, -1L))
        assertNull(ProgressInterceptor.computeProgress(0L, 0L))
        assertEquals(0, ProgressInterceptor.computeProgress(0L, 1000L))
        assertEquals(50, ProgressInterceptor.computeProgress(500L, 1000L))
        assertEquals(100, ProgressInterceptor.computeProgress(1200L, 1000L))
        // >2GB file size should not overflow 32-bit integer arithmetic.
        assertEquals(50, ProgressInterceptor.computeProgress(1_500_000_000L, 3_000_000_000L))
    }
}
