package com.perol.asdpl.pixivez.feature.illust

import android.graphics.BitmapFactory
import com.bumptech.glide.gifencoder.AnimatedGifEncoder
import com.perol.asdpl.pixivez.data.model.FramesBean
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile

internal suspend fun encodeUgoiraGif(
    archive: File,
    output: File,
    frames: List<FramesBean>,
) {
    if (frames.isEmpty()) throw IOException("Ugoira has no frames")
    ZipFile(archive).use { zip ->
        output.outputStream().buffered().use { stream ->
            val encoder = AnimatedGifEncoder().apply { setRepeat(0) }
            if (!encoder.start(stream)) throw IOException("Cannot start GIF encoding")
            for (frame in frames) {
                currentCoroutineContext().ensureActive()
                val entry =
                    zip.getEntry(frame.file)
                        ?: throw IOException("Missing Ugoira frame: ${frame.file}")
                val bitmap =
                    zip.getInputStream(entry).use { BitmapFactory.decodeStream(it) }
                        ?: throw IOException("Cannot decode Ugoira frame: ${frame.file}")
                try {
                    encoder.setDelay(frame.delay)
                    if (!encoder.addFrame(bitmap)) {
                        throw IOException("Cannot encode Ugoira frame: ${frame.file}")
                    }
                } finally {
                    bitmap.recycle()
                }
            }
            if (!encoder.finish()) throw IOException("Cannot finish GIF encoding")
        }
    }
}
