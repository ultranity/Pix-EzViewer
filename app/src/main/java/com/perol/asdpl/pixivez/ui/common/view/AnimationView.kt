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
import android.graphics.Paint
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
import java.io.InputStream
import java.util.zip.ZipFile

// Pixiv动图的帧动画解决方案，如果需要拿去用把Copyright带上或者提一下我的id吧，研究了挺久的

/**
 * Plays ugoira frames from a ZIP on a surface, each for its own delay, scaled to fit. Frames are read from the open ZIP
 * one at a time and decoded downsampled to the view size, so only one frame is in memory. A new ZIP of the same frames
 * can continue after the frame shown now, so a better version replaces a smaller one without a jump.
 */
class AnimationView
    @JvmOverloads
    constructor(
        context: Context,
        attrs: AttributeSet? = null,
    ) : SurfaceView(context, attrs),
        SurfaceHolder.Callback {
        private class Source(
            val zip: File,
            val frames: List<FramesBean>,
        )

        /** One run of the frame loop on its own thread; a new run replaces it rather than sharing its ZIP or bitmap. */
        private inner class Loop(
            private val source: Source,
            private var index: Int,
        ) : Runnable {
            private val thread = HandlerThread("UgoiraView").apply { start() }
            private val handler = Handler(thread.looper)
            private val decodeOptions = BitmapFactory.Options().apply { inMutable = true }
            private val fitMatrix = Matrix()
            private val srcRect = RectF()
            private val dstRect = RectF()
            private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            private var archive: ZipFile? = null
            private var bitmap: Bitmap? = null
            private var sampleSize = 0
            private var lastSrcW = 0
            private var lastSrcH = 0
            private var lastDstW = 0
            private var lastDstH = 0

            @Volatile
            private var running = true

            /** The frame shown last, for a later loop to continue after. */
            @Volatile
            var position = index - 1
                private set

            fun start() {
                handler.post(this)
            }

            fun stop() {
                running = false
                handler.removeCallbacksAndMessages(null)
                // Closed on the loop thread, after any frame it is reading.
                handler.post {
                    archive?.close()
                    archive = null
                    bitmap?.recycle()
                    bitmap = null
                }
                thread.quitSafely()
            }

            override fun run() {
                if (!running) return
                val zip =
                    archive ?: try {
                        ZipFile(source.zip).also { archive = it }
                    } catch (e: IOException) {
                        fail(e)
                        return
                    }
                if (!running) return
                val started = SystemClock.uptimeMillis()
                index %= source.frames.size
                val frame = source.frames[index]
                try {
                    draw(zip, frame)
                } catch (e: IOException) {
                    fail(e)
                    return
                }
                position = index
                index++
                handler.postAtTime(this, started + frame.delay.toLong().coerceAtLeast(MIN_DELAY))
            }

            private fun fail(error: IOException) {
                Timber.tag("Ugoira").w(error, "Cannot read %s", source.zip.name)
                running = false
                post { if (loop === this@Loop) onFailure?.invoke() }
            }

            private fun draw(
                zip: ZipFile,
                frame: FramesBean,
            ) {
                if (!surfaceReady) return
                val entry = zip.getEntry(frame.file) ?: throw IOException("Missing ugoira frame ${frame.file}")
                if (sampleSize == 0) sampleSize = zip.getInputStream(entry).use(::sampleSize)
                decodeOptions.inSampleSize = sampleSize
                decodeOptions.inBitmap = bitmap
                val decoded =
                    try {
                        zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, decodeOptions) }
                    } catch (_: IllegalArgumentException) {
                        // The previous bitmap cannot hold this frame.
                        decodeOptions.inBitmap = null
                        zip.getInputStream(entry).use { BitmapFactory.decodeStream(it, null, decodeOptions) }
                    } ?: return
                bitmap = decoded
                val canvas = holder.lockCanvas() ?: return
                try {
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                    if (decoded.width != lastSrcW ||
                        decoded.height != lastSrcH ||
                        canvas.width != lastDstW ||
                        canvas.height != lastDstH
                    ) {
                        lastSrcW = decoded.width
                        lastSrcH = decoded.height
                        lastDstW = canvas.width
                        lastDstH = canvas.height
                        srcRect.set(0f, 0f, decoded.width.toFloat(), decoded.height.toFloat())
                        dstRect.set(0f, 0f, canvas.width.toFloat(), canvas.height.toFloat())
                        fitMatrix.setRectToRect(srcRect, dstRect, Matrix.ScaleToFit.CENTER)
                    }
                    canvas.drawBitmap(decoded, fitMatrix, drawPaint)
                } finally {
                    holder.unlockCanvasAndPost(canvas)
                }
            }

            /** The largest power of two that keeps the frame at least as large as the view. */
            private fun sampleSize(stream: InputStream): Int {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(stream, null, bounds)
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
        private var userPaused = false

        @Volatile
        private var surfaceReady = false

        /** Whether playback is currently active (not paused by the user or lifecycle). */
        val isPlaying: Boolean get() = playing && !userPaused

        /** Whether the user explicitly paused playback via [togglePlay]. */
        val isUserPaused: Boolean get() = userPaused

        /** Called on the main thread when the ZIP cannot be read, such as after the cache was cleared. */
        var onFailure: (() -> Unit)? = null

        init {
            holder.addCallback(this)
            holder.setFormat(PixelFormat.TRANSLUCENT)
        }

        /** Plays [frames] of [zip]; with [continueFrame], from the frame after the one shown now. */
        fun play(
            zip: File,
            frames: List<FramesBean>,
            continueFrame: Boolean = false,
        ) {
            stopLoop()
            if (!continueFrame) {
                position = 0
                userPaused = false
            }
            source = Source(zip, frames)
            playing = !userPaused
            startLoop()
        }

        fun startPlay() {
            if (source == null || userPaused) return
            playing = true
            if (loop == null) startLoop()
        }

        fun pausePlay() {
            playing = false
            stopLoop()
        }

        /** Toggles user-initiated pause/resume; returns the new [isPlaying] state. */
        fun togglePlay(): Boolean {
            if (source == null) return false
            if (isPlaying) {
                userPaused = true
                playing = false
                stopLoop()
            } else {
                userPaused = false
                playing = true
                if (loop == null) startLoop()
            }
            return isPlaying
        }

        private fun startLoop() {
            val current = source ?: return
            if (!playing || userPaused || !surfaceReady || current.frames.isEmpty()) return
            loop = Loop(current, position).also { it.start() }
        }

        /** Stops the loop; the next one starts after the frame it showed last. */
        private fun stopLoop() {
            val current = loop ?: return
            position = current.position + 1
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
