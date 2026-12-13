package com.perol.asdpl.pixivez.feature.illust

import com.perol.asdpl.pixivez.feature.download.Works
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ZoomSaveRegressionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val pngHeader = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
    private val jpegHeader = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0)
    private val webpHeader =
        byteArrayOf(0x52, 0x49, 0x46, 0x46, 0x24, 0, 0, 0, 0x57, 0x45, 0x42, 0x50)
    private val gifHeader = byteArrayOf(0x47, 0x49, 0x46, 0x38, 0x39, 0x61)

    @Test
    fun compatibleImageFileRejectsJpegPreviewForPngTarget() {
        val previewJpeg = File(temp.root, "medium.jpg").apply { writeBytes(jpegHeader) }
        val originalPng = File(temp.root, "origin.png").apply { writeBytes(pngHeader) }

        assertFalse(Works.isCompatibleImageFile(previewJpeg, "1.png"))
        assertTrue(Works.isCompatibleImageFile(previewJpeg, "1.jpg"))
        assertTrue(Works.isCompatibleImageFile(previewJpeg, "1.jpeg"))
        assertTrue(Works.isCompatibleImageFile(originalPng, "1.png"))
        assertFalse(Works.isCompatibleImageFile(originalPng, "1.jpg"))
    }

    @Test
    fun compatibleImageFileHandlesWebpGifAndInvalidFiles() {
        val webp = File(temp.root, "img.webp").apply { writeBytes(webpHeader) }
        val gif = File(temp.root, "img.gif").apply { writeBytes(gifHeader) }
        val truncated = File(temp.root, "tiny.png").apply { writeBytes(byteArrayOf(0x89.toByte(), 0x50)) }
        val missing = File(temp.root, "missing.png")

        assertTrue(Works.isCompatibleImageFile(webp, "1.webp"))
        assertFalse(Works.isCompatibleImageFile(webp, "1.png"))
        assertTrue(Works.isCompatibleImageFile(gif, "1.gif"))
        assertFalse(Works.isCompatibleImageFile(truncated, "1.png"))
        assertFalse(Works.isCompatibleImageFile(missing, "1.png"))
        assertFalse(Works.isCompatibleImageFile(webp, "1.bin"))
    }
}
