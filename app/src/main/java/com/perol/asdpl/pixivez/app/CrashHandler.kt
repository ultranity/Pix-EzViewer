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
package com.perol.asdpl.pixivez.app

import android.util.Log
import com.perol.asdpl.pixivez.BuildConfig
import timber.log.Timber
import java.io.File
import java.io.IOException

class CrashHandler(
    private val directory: File,
    private val defaultHandler: Thread.UncaughtExceptionHandler,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(
        thread: Thread,
        error: Throwable,
    ) {
        try {
            File
                .createTempFile("crash-${System.currentTimeMillis()}-", ".$REPORT_EXTENSION", directory)
                .bufferedWriter()
                .use { writer ->
                    writer.appendLine("Thread: ${thread.name}")
                    writer.write(error.stackTraceToString())
                }
        } catch (writeError: IOException) {
            Log.e("CrashHandler", "Could not write crash report", writeError)
        } finally {
            defaultHandler.uncaughtException(thread, error)
        }
    }

    companion object {
        internal const val REPORT_EXTENSION = "cr"

        fun install(directory: File) {
            val defaultHandler = checkNotNull(Thread.getDefaultUncaughtExceptionHandler())
            Thread.setDefaultUncaughtExceptionHandler(CrashHandler(directory, defaultHandler))
        }

        fun reportFiles(directory: File): List<File> =
            directory
                .listFiles { file -> file.isFile && file.extension == REPORT_EXTENSION }
                .orEmpty()
                .sortedByDescending(File::lastModified)
    }
}

internal object AppLogs {
    private const val MAX_ENTRY_CHARS = 8_192
    private const val MAX_DEBUG_ENTRIES = 200
    private const val MAX_RELEASE_LOG_BYTES = 256 * 1024
    private val debugLogs = ArrayDeque<String>()

    fun plant(directory: File) {
        val tree =
            if (BuildConfig.DEBUG) {
                object : Timber.DebugTree() {
                    override fun log(
                        priority: Int,
                        tag: String?,
                        message: String,
                        t: Throwable?,
                    ) {
                        super.log(priority, tag, message, t)
                        synchronized(debugLogs) {
                            if (debugLogs.size == MAX_DEBUG_ENTRIES) debugLogs.removeFirst()
                            debugLogs.addLast("$tag: ${message.take(MAX_ENTRY_CHARS)}")
                        }
                    }
                }
            } else {
                WarningLogTree(File(directory, "warnings.${CrashHandler.REPORT_EXTENSION}"))
            }
        Timber.plant(tree)
    }

    fun snapshot(): List<String> = synchronized(debugLogs) { debugLogs.toList() }

    fun clear() = synchronized(debugLogs) { debugLogs.clear() }

    private class WarningLogTree(
        private val file: File,
    ) : Timber.Tree() {
        override fun isLoggable(
            tag: String?,
            priority: Int,
        ): Boolean = priority == Log.WARN || priority == Log.ERROR

        @Synchronized
        override fun log(
            priority: Int,
            tag: String?,
            message: String,
            t: Throwable?,
        ) {
            val level = if (priority == Log.WARN) "WARN" else "ERROR"
            val entry =
                "${System.currentTimeMillis()} $level $tag: ${message.take(MAX_ENTRY_CHARS)}\n"
                    .toByteArray()
            try {
                if (file.length() + entry.size > MAX_RELEASE_LOG_BYTES) {
                    file.writeBytes(entry)
                } else {
                    file.appendBytes(entry)
                }
            } catch (error: IOException) {
                Log.e("AppLogs", "Could not write warning log", error)
            }
        }
    }
}
