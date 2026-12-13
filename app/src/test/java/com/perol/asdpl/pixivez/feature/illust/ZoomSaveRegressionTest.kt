package com.perol.asdpl.pixivez.feature.illust

import android.app.Application
import android.graphics.Bitmap
import com.perol.asdpl.pixivez.feature.download.Works
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZoomSaveRegressionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private fun encode(format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.BLUE)
        return java.io.ByteArrayOutputStream().use {
            assertTrue(bitmap.compress(format, 90, it))
            bitmap.recycle()
            it.toByteArray()
        }
    }

    private val validPng by lazy { encode(Bitmap.CompressFormat.PNG) }
    private val validJpeg by lazy { encode(Bitmap.CompressFormat.JPEG) }
    private val validWebp by lazy { encode(Bitmap.CompressFormat.WEBP_LOSSLESS) }
    private val validGif = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==")

    @Test
    fun pngWithHeaderAndTrailerButNoPixelsIsNotReusable() {
        val png = temp.newFile("no-data.png")
        png.writeBytes(validPng.copyOf(33) + validPng.takeLast(12).toByteArray())
        assertFalse(Works.isCompatibleImageFile(png, "1.png"))
        png.writeBytes(validPng.copyOf().apply { fill(0x7F, 33, 37) })
        assertFalse(Works.isCompatibleImageFile(png, "1.png"))
    }

    @Test
    fun compatibleImageFileRejectsJpegPreviewForPngTarget() {
        val previewJpeg = File(temp.root, "medium.jpg").apply { writeBytes(validJpeg) }
        val originalPng = File(temp.root, "origin.png").apply { writeBytes(validPng) }

        assertFalse(Works.isCompatibleImageFile(previewJpeg, "1.png"))
        assertTrue(Works.isCompatibleImageFile(previewJpeg, "1.jpg"))
        assertTrue(Works.isCompatibleImageFile(previewJpeg, "1.jpeg"))
        assertTrue(Works.isCompatibleImageFile(originalPng, "1.png"))
        assertFalse(Works.isCompatibleImageFile(originalPng, "1.jpg"))
    }

    @Test
    fun compatibleImageFileRejectsTruncatedHeadersAndIncompleteFiles() {
        val fourBytePng = File(temp.root, "four.png").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47)) }
        val headerOnlyPng = File(temp.root, "no-iend.png").apply { writeBytes(validPng.copyOf(33)) }
        val truncatedJpeg = File(temp.root, "no-eoi.jpg").apply { writeBytes(validJpeg.copyOf(validJpeg.size - 2)) }
        val truncatedGif = File(temp.root, "no-trailer.gif").apply { writeBytes(validGif.copyOf(validGif.size - 1)) }
        val truncatedWebp =
            File(temp.root, "short.webp").apply {
                writeBytes(validWebp.copyOf(validWebp.size - 1))
            }
        val missing = File(temp.root, "missing.png")

        assertFalse(Works.isCompatibleImageFile(fourBytePng, "1.png"))
        assertFalse(Works.isCompatibleImageFile(headerOnlyPng, "1.png"))
        assertFalse(Works.isCompatibleImageFile(truncatedJpeg, "1.jpg"))
        assertFalse(Works.isCompatibleImageFile(truncatedGif, "1.gif"))
        assertFalse(Works.isCompatibleImageFile(truncatedWebp, "1.webp"))
        assertFalse(Works.isCompatibleImageFile(missing, "1.png"))
    }

    @Test
    fun compatibleImageFileHandlesCompleteWebpAndGif() {
        val webp = File(temp.root, "img.webp").apply { writeBytes(validWebp) }
        val gif = File(temp.root, "img.gif").apply { writeBytes(validGif) }

        assertTrue(Works.isCompatibleImageFile(webp, "1.webp"))
        assertFalse(Works.isCompatibleImageFile(webp, "1.png"))
        assertTrue(Works.isCompatibleImageFile(gif, "1.gif"))
        assertFalse(Works.isCompatibleImageFile(webp, "1.bin"))
    }
}
