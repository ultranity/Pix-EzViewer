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

package com.perol.asdpl.pixivez.ui.common.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.AttributeSet
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.perol.asdpl.pixivez.data.model.FramesBean
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

// Pixiv动图的帧动画解决方案，如果需要拿去用把Copyright带上或者提一下我的id吧，研究了挺久的

/**
 * Plays ugoira frames from a ZIP on a surface, each for its own delay, scaled to fit. Frames stay compressed in memory
 * and are decoded one at a time, downsampled to the view size. A new ZIP of the same frames can continue at the frame
 * shown now, so a better version replaces a smaller one without a jump.
 */
class AnimationView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : SurfaceView(context, attrs),
        SurfaceHolder.Callback {
        private class Frame(
            val bytes: ByteArray,
            val delay: Long,
        )

        private class Source(
            val zip: File,
            val frames: List<FramesBean>,
        )

        /** One run of the frame loop on its own thread; a new run replaces it rather than sharing its bitmap. */
        private inner class Loop(
            private val source: Source,
            private var index: Int,
        ) : Runnable {
            private val thread = HandlerThread("UgoiraView").apply { start() }
            private val handler = Handler(thread.looper)
            private var frames: List<Frame>? = null
            private var bitmap: Bitmap? = null
            private var sampleSize = 0

            @Volatile
            private var running = true

            /** The frame shown last, for a later loop to continue from. */
            @Volatile
            var position = index
                private set

            fun start() {
                handler.post(this)
            }

            fun stop() {
                running = false
                handler.removeCallbacksAndMessages(null)
                thread.quitSafely()
            }

            override fun run() {
                if (!running) return
                val frames = frames ?: load()?.also { frames = it } ?: return stop()
                val started = SystemClock.uptimeMillis()
                index %= frames.size
                draw(frames[index])
                position = index
                val delay = frames[index].delay.coerceAtLeast(MIN_DELAY)
                index++
                handler.postAtTime(this, started + delay)
            }

            private fun load(): List<Frame>? =
                try {
                    ZipFile(source.zip)
                        .use { zip ->
                            source.frames.map { frame ->
                                val entry = zip.getEntry(frame.file) ?: throw IOException("Missing ugoira frame ${frame.file}")
                                Frame(zip.getInputStream(entry).use { it.readBytes() }, frame.delay.toLong())
                            }
                        }.takeIf { it.isNotEmpty() }
                } catch (e: IOException) {
                    Timber.tag("Ugoira").w(e, "Cannot read %s", source.zip.name)
                    null
                }

            private fun draw(frame: Frame) {
                if (!surfaceReady) return
                if (sampleSize == 0) sampleSize = sampleSize(frame.bytes)
                val options =
                    BitmapFactory.Options().apply {
                        inMutable = true
                        inSampleSize = sampleSize
                        inBitmap = bitmap
                    }
                val decoded =
                    try {
                        BitmapFactory.decodeByteArray(frame.bytes, 0, frame.bytes.size, options)
                    } catch (_: IllegalArgumentException) {
                        // The previous bitmap cannot hold this frame.
                        options.inBitmap = null
                        BitmapFactory.decodeByteArray(frame.bytes, 0, frame.bytes.size, options)
                    } ?: return
                bitmap = decoded
                val canvas = holder.lockCanvas() ?: return
                try {
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    val fit = Matrix()
                    fit.setRectToRect(
                        RectF(0f, 0f, decoded.width.toFloat(), decoded.height.toFloat()),
                        RectF(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat()),
                        Matrix.ScaleToFit.CENTER,
                    )
                    canvas.drawBitmap(decoded, fit, null)
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
            }

            /** The largest power of two that keeps the frame at least as large as the view. */
            private fun sampleSize(bytes: ByteArray): Int {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var size = 1
                if (width <= 0 || height <= 0) return size
                while (bounds.outWidth / (size * 2) >= width && bounds.outHeight / (size * 2) >= height) size *= 2
                return size
            }
        }

        private var source: Source? = null
        private var loop: Loop? = null
        private var position = 0
        private var playing = false

        @Volatile
        private var surfaceReady = false

        init {
            holder.addCallback(this)
            holder.setFormat(PixelFormat.TRANSLUCENT)
        }

        /** Plays [frames] of [zip]; with [continueFrame], from the frame shown now instead of the first. */
        fun play(
            zip: File,
            frames: List<FramesBean>,
            continueFrame: Boolean = false,
        ) {
            stopLoop()
            if (!continueFrame) position = 0
            source = Source(zip, frames)
            playing = true
            startLoop()
        }

        fun startPlay() {
            if (source == null) return
            playing = true
            if (loop == null) startLoop()
        }

        fun pausePlay() {
            playing = false
            stopLoop()
        }

        private fun startLoop() {
            val current = source ?: return
            if (!playing || !surfaceReady) return
            loop = Loop(current, position).also { it.start() }
        }

        private fun stopLoop() {
            val current = loop ?: return
            position = current.position
            current.stop()
            loop = null
        }

        override fun surfaceCreated(holder: SurfaceHolder) {
            surfaceReady = true
            if (loop == null) startLoop()
        }

        override fun surfaceChanged(
            holder: SurfaceHolder,
            format: Int,
            width: Int,
            height: Int,
        ) = Unit

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            surfaceReady = false
            stopLoop()
        }

        override fun onDetachedFromWindow() {
            stopLoop()
            super.onDetachedFromWindow()
        }

        private companion object {
            /** A zero delay would redraw without a pause. */
            const val MIN_DELAY = 10L
        }
    }
