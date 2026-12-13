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
        val listener = LISTENER_MAP[url] ?: return response
        val body = response.body ?: return response
        return response.newBuilder().body(ProgressResponseBody(listener, body)).build()
    }

    companion object {
        val LISTENER_MAP: MutableMap<String, ProgressListener> = ConcurrentHashMap()

        fun addListener(
            url: String,
            listener: ProgressListener,
        ) {
            LISTENER_MAP[url] = listener
        }

        fun removeListener(url: String?) {
            if (url != null) LISTENER_MAP.remove(url)
        }

        internal fun computeProgress(
            totalBytesRead: Long,
            fullLength: Long,
        ): Int? {
            if (fullLength <= 0L) return null
            return ((totalBytesRead * 100L) / fullLength).toInt().coerceIn(0, 100)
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
