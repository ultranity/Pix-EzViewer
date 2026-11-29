package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.nio.file.Files

class DownloadStagingPathTest {
    @Test
    fun recognizesDownloadsWrittenDirectlyInStagingRoot() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(true, isInDownloadStaging(root, root.path, "image.jpg"))
    }

    @Test
    fun keepsExistingStagingSubdirectories() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(
            listOf("artist_10", "image.jpg"),
            downloadStagingSegments(root, File(root, "artist_10").path, "image.jpg", null),
        )
    }

    @Test
    fun restoresRelativePathFromPreviousDownloadsDirectory() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(
            listOf("R18", "image.jpg"),
            downloadStagingSegments(root, "/data/no_backup/downloads/R18", "image.jpg", null),
        )
    }

    @Test
    fun appliesRestrictedDirectoryToLegacyPath() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(
            listOf("restricted", "image.jpg"),
            downloadStagingSegments(root, "/sdcard/PxEz", "image.jpg", "restricted/"),
        )
    }

    @Test
    fun rejectsPathTraversalFromImportedFilename() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertThrows(IllegalArgumentException::class.java) {
            downloadStagingSegments(root, null, "../image.jpg", null)
        }
    }

    @Test
    fun doesNotKeepAnExternalPathWithoutDownloadsMarker() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(
            listOf("restricted", "image.jpg"),
            downloadStagingSegments(root, "/sdcard/Other", "image.jpg", "restricted"),
        )
    }

    @Test
    fun ignoresNestedDownloadsDirectoryOutsideNoBackup() {
        val root = Files.createTempDirectory("downloads").toFile()

        assertEquals(
            listOf("restricted", "image.jpg"),
            downloadStagingSegments(root, "/sdcard/Downloads", "image.jpg", "restricted"),
        )
    }

    @Test
    fun doesNotPreserveSymlinkedPathOutsideStagingRoot() {
        val root = Files.createTempDirectory("downloads").toFile()
        val outside = Files.createTempDirectory("outside")
        Files.createSymbolicLink(File(root, "linked").toPath(), outside)

        assertEquals(
            listOf("restricted", "image.jpg"),
            downloadStagingSegments(
                root,
                File(root, "linked").path,
                "image.jpg",
                "restricted",
            ),
        )
    }
}
