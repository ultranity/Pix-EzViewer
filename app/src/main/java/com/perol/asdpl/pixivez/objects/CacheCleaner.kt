package com.perol.asdpl.pixivez.objects

import android.content.Context
import android.os.Environment
import com.bumptech.glide.Glide
import timber.log.Timber
import java.io.File

internal object CacheCleaner {
    fun clear(context: Context) {
        Glide.get(context).clearDiskCache()
        clearContents(context.cacheDir)
        context.externalCacheDir
            ?.takeIf { Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }
            ?.let(::clearContents)
    }

    private fun clearContents(directory: File) {
        directory.listFiles()?.forEach { entry ->
            if (!entry.deleteRecursively()) Timber.w("Could not clear cache entry %s", entry.name)
        }
    }
}
