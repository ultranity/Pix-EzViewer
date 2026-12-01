package com.perol.asdpl.pixivez.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class LocalPathsTest {
    private val shared = File("/storage/emulated/0")
    private val card = File("/storage/1A2B-3C4D")
    private val volumes = mapOf("primary" to shared, "home" to File(shared, "Documents"), "1A2B-3C4D" to card)

    @Test
    fun mapsSharedStorageDocuments() {
        assertEquals(File(shared, "Pictures/PxEz"), localFile("primary:Pictures/PxEz", volumes))
        assertEquals(File(shared, "Pictures/PxEz/R-18/1_p0.jpg"), localFile("primary:Pictures/PxEz/R-18/1_p0.jpg", volumes))
        assertEquals(shared, localFile("primary:", volumes))
        assertEquals(File(shared, "Documents/PxEz"), localFile("home:PxEz", volumes))
    }

    @Test
    fun mapsRemovableVolumesByUuid() {
        assertEquals(File(card, "PxEz"), localFile("1A2B-3C4D:PxEz", volumes))
    }

    @Test
    fun leavesUnknownRootsAndUnsafePathsUnmapped() {
        // A removable volume this process cannot reach as files (API 29 and lower), another provider's ID, traversal.
        assertNull(localFile("9F8E-7D6C:PxEz", volumes))
        assertNull(localFile("msf:1234", volumes))
        assertNull(localFile("raw:/storage/emulated/0/Download", volumes))
        assertNull(localFile("1234", volumes))
        assertNull(localFile("primary:PxEz/../../data", volumes))
    }

    @Test
    fun mapsLocalPathsToDocumentIds() {
        assertEquals("primary:PxEz", localDocumentId(File(shared, "PxEz"), volumes))
        assertEquals("primary:Documents/PxEz", localDocumentId(File(shared, "Documents/PxEz"), volumes))
        assertEquals("primary:Pictures/PxEz", localDocumentId(File("/storage/emulated/0/Download/../Pictures/PxEz/"), volumes))
        assertEquals("primary:", localDocumentId(shared, volumes))
        assertEquals("1A2B-3C4D:PxEz", localDocumentId(File(card, "PxEz"), volumes))
        assertNull(localDocumentId(File("/storage/emulated/01/PxEz"), volumes))
        assertNull(localDocumentId(File("/data/data/app"), volumes))
    }

    @Test
    fun derivesLocalStorageDocumentIds() {
        assertEquals("primary:a.jpg", childDocumentId("primary:", "a.jpg"))
        assertEquals("primary:PxEz/R-18/a.jpg", childDocumentId("primary:PxEz", "R-18/a.jpg"))
        assertEquals("primary:", parentDocumentId("primary:a.jpg"))
        assertEquals("primary:PxEz/R-18", parentDocumentId("primary:PxEz/R-18/a.jpg"))
        assertEquals(listOf("R-18", "a.jpg"), relativeDocumentPath("primary:PxEz", "primary:PxEz/R-18/a.jpg"))
        assertEquals(listOf("a.jpg"), relativeDocumentPath("primary:", "primary:a.jpg"))
        assertNull(relativeDocumentPath("primary:PxEz", "primary:PxEz"))
        assertNull(relativeDocumentPath("primary:PxEz", "primary:PxEz2/a.jpg"))
    }

    @Test
    fun scanSkipsTheIdColumnOnlyWhereIdsAreDerivable() {
        assertEquals(listOf("_display_name", "mime_type"), scanColumns(EXTERNAL_STORAGE_AUTHORITY).toList())
        assertEquals(
            listOf("_display_name", "mime_type", "document_id"),
            scanColumns("com.android.providers.downloads.documents").toList(),
        )
        assertEquals(3, scanColumns(null).size)
    }
}
