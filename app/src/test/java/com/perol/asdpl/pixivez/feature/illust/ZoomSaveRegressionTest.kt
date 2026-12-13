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

    // Minimal valid 1x1 PNG (67 bytes: 8-byte signature + IHDR + IDAT + IEND).
    private val validPng =
        byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
            0x00,
            0x00,
            0x00,
            0x0D,
            0x49,
            0x48,
            0x44,
            0x52,
            0x00,
            0x00,
            0x00,
            0x01,
            0x00,
            0x00,
            0x00,
            0x01,
            0x08,
            0x06,
            0x00,
            0x00,
            0x00,
            0x1F,
            0x15,
            0xC4.toByte(),
            0x89.toByte(),
            0x00,
            0x00,
            0x00,
            0x0A,
            0x49,
            0x44,
            0x41,
            0x54,
            0x78,
            0x9C.toByte(),
            0x63,
            0x00,
            0x01,
            0x00,
            0x00,
            0x05,
            0x00,
            0x01,
            0x0D,
            0x0A,
            0x2D,
            0xB4.toByte(),
            0x00,
            0x00,
            0x00,
            0x00,
            0x49,
            0x45,
            0x4E,
            0x44,
            0xAE.toByte(),
            0x42,
            0x60,
            0x82.toByte(),
        )

    // Minimal JPEG with SOI, APP0 marker and EOI trailer.
    private val validJpeg =
        byteArrayOf(
            0xFF.toByte(),
            0xD8.toByte(),
            0xFF.toByte(),
            0xE0.toByte(),
            0x00,
            0x10,
            0x4A,
            0x46,
            0x49,
            0x46,
            0x00,
            0x01,
            0x01,
            0x00,
            0xFF.toByte(),
            0xD9.toByte(),
        )

    // Minimal WebP container (RIFF + size 12 + WEBP + 8-byte VP8 header).
    private val validWebp =
        byteArrayOf(
            0x52,
            0x49,
            0x46,
            0x46,
            0x0C,
            0x00,
            0x00,
            0x00,
            0x57,
            0x45,
            0x42,
            0x50,
            0x56,
            0x50,
            0x38,
            0x20,
            0x00,
            0x00,
            0x00,
            0x00,
        )

    // Minimal GIF89a header + logical screen descriptor + trailer 0x3B.
    private val validGif =
        byteArrayOf(
            0x47,
            0x49,
            0x46,
            0x38,
            0x39,
            0x61,
            0x01,
            0x00,
            0x01,
            0x00,
            0x00,
            0x00,
            0x00,
            0x3B,
        )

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
                writeBytes(validWebp.copyOf().also { it[4] = 0x40 })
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
