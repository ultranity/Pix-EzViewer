package com.perol.asdpl.pixivez.networks

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.ForwardingSource
import okio.Source
import okio.buffer
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

fun interface ProgressListener {
    fun onProgress(progress: Int)
}

class ProgressInterceptor : Interceptor {
    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        val url = request.url.toString()
        if (!listeners.containsKey(url)) return response
        val body = response.body ?: return response
        // Resolve subscribers on each update. A response must not keep a destroyed viewer alive.
        val progress = ProgressListener { percent -> listeners[url]?.forEach { it.onProgress(percent) } }
        return response.newBuilder().body(ProgressResponseBody(progress, body)).build()
    }

    companion object {
        private val listeners = ConcurrentHashMap<String, Set<ProgressListener>>()

        fun addListener(
            url: String,
            listener: ProgressListener,
        ): Closeable {
            // Different bound references can compare equal. Each registration owns a separate subscription.
            val subscription = ProgressListener { listener.onProgress(it) }
            synchronized(listeners) {
                listeners[url] = listeners[url].orEmpty() + subscription
            }
            return Closeable {
                synchronized(listeners) {
                    val remaining = listeners[url].orEmpty() - subscription
                    if (remaining.isEmpty()) listeners.remove(url) else listeners[url] = remaining
                }
            }
        }

        internal fun computeProgress(
            totalBytesRead: Long,
            fullLength: Long,
        ): Int? {
            if (fullLength <= 0L) return null
            return (100.0 * totalBytesRead / fullLength).toInt().coerceIn(0, 100)
        }
    }
}

class ProgressResponseBody(
    private var listener: ProgressListener?,
    private val responseBody: ResponseBody,
) : ResponseBody() {
    private var bufferedSource: BufferedSource? = null

    override fun contentType(): MediaType? = responseBody.contentType()

    override fun contentLength(): Long = responseBody.contentLength()

    override fun source(): BufferedSource {
        if (bufferedSource == null) {
            bufferedSource = ProgressSource(responseBody.source()).buffer()
        }
        return bufferedSource as BufferedSource
    }

    private inner class ProgressSource(
        source: Source,
    ) : ForwardingSource(source) {
        private var totalBytesRead: Long = 0L
        private var currentProgress: Int = -1

        override fun read(
            sink: Buffer,
            byteCount: Long,
        ): Long {
            val bytesRead = super.read(sink, byteCount)
            val fullLength = responseBody.contentLength()
            if (bytesRead == -1L) {
                if (fullLength > 0L) totalBytesRead = fullLength
            } else {
                totalBytesRead += bytesRead
            }
            val activeListener = listener ?: return bytesRead
            val progress = ProgressInterceptor.computeProgress(totalBytesRead, fullLength) ?: return bytesRead
            if (progress != currentProgress) {
                currentProgress = progress
                activeListener.onProgress(progress)
            }
            if (bytesRead == -1L || totalBytesRead >= fullLength) {
                listener = null
            }
            return bytesRead
        }
    }
}
