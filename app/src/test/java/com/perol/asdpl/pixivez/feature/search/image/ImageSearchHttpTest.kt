package com.perol.asdpl.pixivez.feature.search.image

import kotlinx.coroutines.runBlocking
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSearchHttpTest {
    @Test
    fun sauceNaoUploadsTheSameJpegAndOnlyRequestsJsonWithAKey() {
        val image = SearchImage(byteArrayOf(1, 2, 3))
        val anonymous = SauceNaoEngine(null).request(image)
        val blankKey = SauceNaoEngine("  ").request(image)
        val authenticated = SauceNaoEngine("test-key").request(image)

        assertEquals("https://saucenao.com/search.php", anonymous.url.toString())
        assertEquals(anonymous.url, blankKey.url)
        assertEquals("2", authenticated.url.queryParameter("output_type"))
        assertEquals("test-key", authenticated.url.queryParameter("api_key"))
        for (request in listOf(anonymous, blankKey, authenticated)) {
            assertEquals("POST", request.method)
            val file = (request.body as MultipartBody).parts.single()
            assertEquals("form-data; name=\"file\"; filename=\"image.jpg\"", file.headers?.get("Content-Disposition"))
            assertEquals("image/jpeg", file.body.contentType().toString())
            assertEquals(3L, file.body.contentLength())
        }
    }

    @Test
    fun uploadRedirectUsesGetAndReturnsFinalPageUrl() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "/result?cbir_id=test"))
            server.enqueue(MockResponse().setBody("browser content"))
            val request =
                Request
                    .Builder()
                    .url(server.url("/upload"))
                    .post(SearchImage(byteArrayOf(1)).multipart())
                    .build()

            val result = runBlocking { fetchImageSearch(request, readBody = false) }

            assertEquals(server.url("/result?cbir_id=test"), result.url)
            assertEquals("", result.body)
            assertEquals("POST", server.takeRequest().method)
            assertEquals("GET", server.takeRequest().method)
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun serviceUnavailableDoesNotReplayUploadEvenWithRetryAfterZero() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503).setHeader("Retry-After", "0"))
            server.enqueue(MockResponse())
            val request =
                Request
                    .Builder()
                    .url(server.url("/upload"))
                    .post(SearchImage(byteArrayOf(1)).multipart())
                    .build()

            val error =
                org.junit.Assert.assertThrows(ImageSearchFailure::class.java) {
                    runBlocking { fetchImageSearch(request) }
                }

            assertEquals(SearchProblem.NETWORK, error.problem)
            assertEquals(1, server.requestCount)
        }
    }
}
