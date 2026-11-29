package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadIndexTest {
    @Test
    fun lookupsStartAfterTheScanIsPublished() {
        val index = DownloadIndex()
        val generation = index.reset("tree")

        assertTrue(index.hasRoot("tree"))
        assertFalse(index.ready)
        assertTrue(index.publish(generation, listOf(IndexRecord("artist/a.jpg", "doc:a", PictureName(12345678, 2)))))
        assertTrue(index.ready)
        assertEquals("doc:a", index.document(12345678, 2))
        assertEquals("doc:a", index.document("artist/a.jpg"))
        assertNull(index.document(12345678, 1))
    }

    @Test
    fun aScanFromBeforeAnotherResetIsDropped() {
        val index = DownloadIndex()
        val old = index.reset("tree:one")
        val current = index.reset("tree:two")

        assertFalse(index.publish(old, listOf(IndexRecord("a.jpg", "doc:a", PictureName(1234567, null)))))
        assertFalse(index.ready)
        assertTrue(index.publish(current, emptyList()))
        assertNull(index.document("a.jpg"))
        assertFalse(index.hasRoot("tree:one"))
    }

    @Test
    fun savesAndMovesDuringAScanSurviveItsPublication() {
        val index = DownloadIndex()
        val generation = index.reset("tree")
        index.record("new.jpg", "doc:new", PictureName(23456789, null))
        index.move("old.jpg", "folder/old.jpg", "doc:moved")
        index.publish(
            generation,
            listOf(
                IndexRecord("old.jpg", "doc:old", PictureName(12345678, 0)),
                IndexRecord("other.png", "doc:other", PictureName(34567890, null)),
            ),
        )

        assertEquals("doc:new", index.document(23456789, null))
        assertNull(index.document("old.jpg"))
        assertEquals("doc:moved", index.document("folder/old.jpg"))
        assertEquals("doc:moved", index.document(12345678, 0))
        assertEquals(listOf("new.jpg", "other.png"), index.rootFiles().map { it.path }.sorted())
    }

    @Test
    fun findsUgoiraArchivesApartFromStillImagesAndIgnoresFrames() {
        val index = DownloadIndex()
        index.publish(
            index.reset("tree"),
            listOf(
                IndexRecord("single.PNG", "doc:single", PictureName(7654321, null)),
                IndexRecord("ugoira.zip", "doc:zip", PictureName(1234567, null)),
                IndexRecord("ugoira.GIF", "doc:gif", PictureName(1234567, null)),
                IndexRecord("stem/1234567_ugoira0.jpg", "doc:frame", PictureName(1234567, null, guessed = true)),
            ),
        )

        assertEquals("doc:single", index.document(7654321, null))
        assertNull(index.document(7654321, 0))
        assertNull(index.document(1234567, null))
        assertEquals("doc:zip", index.archive(1234567, "zip"))
        assertEquals("doc:gif", index.archive(1234567, "gif"))
        assertNull(index.archive(7654321, "zip"))
        assertEquals("doc:frame", index.document("stem/1234567_ugoira0.jpg"))

        index.rename("doc:zip", "renamed.zip", "doc:renamed")
        assertEquals("doc:renamed", index.archive(1234567, "zip"))
        assertEquals("renamed.zip", index.archivePath(1234567, "zip"))
        // Old one-by-one frames are found by work for the folder they are in.
        assertEquals(setOf("stem"), index.ugoiraFrameFolders(1234567))
        assertEquals(emptySet<String>(), index.ugoiraFrameFolders(7654321))
    }

    @Test
    fun renameKeepsTheParsedWork() {
        val index = DownloadIndex()
        index.publish(index.reset("tree"), listOf(IndexRecord("folder/a.jpg", "doc:a", PictureName(12345678, 1))))
        index.rename("doc:a", "b.jpg", "doc:b")

        assertNull(index.document("folder/a.jpg"))
        assertEquals("doc:b", index.document("folder/b.jpg"))
        assertEquals("doc:b", index.document(12345678, 1))
    }

    @Test
    fun noDownloadFolderMeansNothingIsIndexed() {
        val index = DownloadIndex()
        index.reset(null)
        index.record("a.jpg", "doc:a", PictureName(12345678, null))

        assertFalse(index.ready)
        assertFalse(index.hasRoot("tree"))
    }
}
