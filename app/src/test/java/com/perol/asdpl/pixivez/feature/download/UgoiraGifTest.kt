package com.perol.asdpl.pixivez.feature.download

import android.graphics.Bitmap
import android.graphics.Color
import com.bumptech.glide.gifdecoder.GifDecoder
import com.bumptech.glide.gifdecoder.GifHeader
import com.bumptech.glide.gifdecoder.GifHeaderParser
import com.bumptech.glide.gifdecoder.StandardGifDecoder
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPoolAdapter
import com.bumptech.glide.load.resource.gif.GifBitmapProvider
import com.perol.asdpl.pixivez.data.model.FramesBean
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UgoiraGifTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun writesZipFramesInMetadataOrderWithDimensionsAndDelays() =
        runTest {
            val width = 16
            val height = 12
            val frames =
                listOf(
                    FramesBean("red.png", 40),
                    FramesBean("green.png", 50),
                    FramesBean("blue.png", 90),
                )
            val colors = listOf(Color.RED, Color.GREEN, Color.BLUE)
            val archive = temporaryFolder.newFile("frames.zip")
            ZipOutputStream(archive.outputStream()).use { zip ->
                for (index in frames.indices.reversed()) {
                    zip.putNextEntry(ZipEntry(frames[index].file))
                    val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    image.eraseColor(colors[index])
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, zip))
                    image.recycle()
                    zip.closeEntry()
                }
            }
            val output = temporaryFolder.newFile("animation.gif")
            encodeUgoiraGif(archive, output, frames)

            val data = ByteBuffer.wrap(output.readBytes())
            val header = GifHeaderParser().setData(data).parseHeader()
            assertEquals(GifDecoder.STATUS_OK, header.status)
            assertEquals(frames.size, header.numFrames)
            assertEquals(width, header.width)
            assertEquals(height, header.height)

            val decoder = StandardGifDecoder(GifBitmapProvider(BitmapPoolAdapter()), header, data)
            try {
                assertEquals(GifHeader.NETSCAPE_LOOP_COUNT_FOREVER, decoder.netscapeLoopCount)
                for (index in colors.indices) {
                    decoder.advance()
                    assertEquals(frames[index].delay, decoder.nextDelay)
                    val image = requireNotNull(decoder.nextFrame)
                    val decoded = image.getPixel(0, 0)
                    val expected = colors[index]
                    assertTrue(abs(Color.red(decoded) - Color.red(expected)) <= 8)
                    assertTrue(abs(Color.green(decoded) - Color.green(expected)) <= 8)
                    assertTrue(abs(Color.blue(decoded) - Color.blue(expected)) <= 8)
                    image.recycle()
                }
            } finally {
                decoder.clear()
            }
        }
}
