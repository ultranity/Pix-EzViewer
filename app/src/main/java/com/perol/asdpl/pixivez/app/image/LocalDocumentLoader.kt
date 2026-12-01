package com.perol.asdpl.pixivez.app.image

import android.net.Uri
import com.bumptech.glide.load.Options
import com.bumptech.glide.load.model.ModelLoader
import com.bumptech.glide.load.model.ModelLoaderFactory
import com.bumptech.glide.load.model.MultiModelLoaderFactory
import com.perol.asdpl.pixivez.data.storage.Storage
import java.io.File
import java.io.InputStream

/**
 * Loads saved pictures that direct file access serves from their files. A download folder chosen in the app has no SAF
 * grant, so its document URIs cannot be read through the provider; other URIs go to Glide's own loaders.
 */
internal class LocalDocumentLoader(
    private val files: ModelLoader<File, InputStream>,
) : ModelLoader<Uri, InputStream> {
    override fun handles(model: Uri) = Storage.localFile(model) != null

    override fun buildLoadData(
        model: Uri,
        width: Int,
        height: Int,
        options: Options,
    ): ModelLoader.LoadData<InputStream>? = Storage.localFile(model)?.let { files.buildLoadData(it, width, height, options) }

    class Factory : ModelLoaderFactory<Uri, InputStream> {
        override fun build(multiFactory: MultiModelLoaderFactory) =
            LocalDocumentLoader(multiFactory.build(File::class.java, InputStream::class.java))

        override fun teardown() = Unit
    }
}
