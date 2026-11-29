package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.storage.SavedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadIndexTest {
    private fun file(
        path: String,
        document: String?,
        picture: PictureName?,
    ) = SavedFile(path.split('/'), document, picture)

    @Test
    fun lookupsStartAfterTheScanIsPublished() {
        val index = DownloadIndex()
        val generation = index.reset("tree")

        assertTrue(index.hasRoot("tree"))
        assertFalse(index.ready)
        assertTrue(index.publish(generation, listOf(file("artist/a.jpg", "doc:a", PictureName(12345678, 2)))))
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

        assertFalse(index.publish(old, listOf(file("a.jpg", "doc:a", PictureName(1234567, null)))))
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
                file("old.jpg", "doc:old", PictureName(12345678, 0)),
                file("other.png", "doc:other", PictureName(34567890, null)),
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
                file("single.PNG", "doc:single", PictureName(7654321, null)),
                file("ugoira.zip", "doc:zip", PictureName(1234567, null)),
                file("ugoira.GIF", "doc:gif", PictureName(1234567, null)),
                file("guessed.zip", "doc:guessed", PictureName(2345678, null, guessed = true)),
                file("stem/1234567_ugoira0.jpg", "doc:frame", PictureName(1234567, null, guessed = true)),
            ),
        )

        assertEquals("doc:single", index.document(7654321, null))
        assertNull(index.document(7654321, 0))
        assertNull(index.document(1234567, null))
        assertEquals("doc:zip", index.archive(1234567, "zip"))
        assertEquals("doc:gif", index.archive(1234567, "gif"))
        assertNull(index.archive(7654321, "zip"))
        assertNull(index.archive(2345678, "zip"))
        assertEquals("doc:frame", index.document("stem/1234567_ugoira0.jpg"))

        index.rename("doc:zip", "renamed.zip", "doc:renamed")
        assertEquals("doc:renamed", index.archive(1234567, "zip"))
        assertEquals("renamed.zip", index.archivePath(1234567, "zip"))
        // Old one-by-one frames are found by work for the folder they are in.
        assertEquals(setOf("stem"), index.ugoiraFrameFolders(1234567))
        assertEquals(emptySet<String>(), index.ugoiraFrameFolders(7654321))
    }

    @Test
    fun ugoiraLookupsFollowSavesAndMovesWithDerivedIds() {
        val index = DownloadIndex()
        index.publish(
            index.reset("tree", "primary:PxEz/"),
            listOf(
                file("old/1234567_ugoira0.jpg", null, null),
                file("old/1234567_ugoira1.jpg", null, null),
                file("R-18/1234567_ugoira0.png", null, null),
            ),
        )
        index.record("1234567_ugoira0.jpg", "primary:PxEz/1234567_ugoira0.jpg", null)
        index.move("old/1234567_ugoira1.jpg", "moved/1234567_ugoira1.jpg", "primary:PxEz/moved/1234567_ugoira1.jpg")
        index.record("1234567.zip", "primary:PxEz/1234567.zip", PictureName(1234567, null))

        assertEquals(setOf("", "old", "moved", "R-18"), index.ugoiraFrameFolders(1234567))
        assertEquals("primary:PxEz/1234567.zip", index.archive(1234567, "ZIP"))

        index.move("1234567.zip", "12000000/1234567.zip", "primary:PxEz/12000000/1234567.zip")
        assertEquals("12000000/1234567.zip", index.archivePath(1234567, "zip"))
        assertNull(index.archive(1234567, "gif"))
    }

    @Test
    fun renameKeepsTheParsedWork() {
        val index = DownloadIndex()
        index.publish(index.reset("tree"), listOf(file("folder/a.jpg", "doc:a", PictureName(12345678, 1))))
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

    @Test
    fun localStorageIdsAreDerivedFromPaths() {
        val index = DownloadIndex()
        val generation = index.reset("tree", "primary:PxEz/")
        index.record("R-18/new.jpg", "primary:PxEz/R-18/new.jpg", PictureName(23456789, 0))
        index.publish(
            generation,
            listOf(
                file("a.jpg", null, PictureName(12345678, null)),
                file("R-18/b.png", null, PictureName(34567890, 3)),
                // A document whose ID does not follow its path keeps its own ID.
                file("odd.jpg", "primary:Elsewhere/odd.jpg", null),
            ),
        )

        assertEquals("primary:PxEz/a.jpg", index.document(12345678, null))
        assertEquals("primary:PxEz/R-18/b.png", index.document("R-18/b.png"))
        assertEquals("primary:PxEz/R-18/new.jpg", index.document(23456789, 0))
        assertEquals("primary:Elsewhere/odd.jpg", index.document("odd.jpg"))

        index.move("a.jpg", "12000000/a.jpg", "primary:PxEz/12000000/a.jpg")
        assertEquals("primary:PxEz/12000000/a.jpg", index.document(12345678, null))
        assertEquals(
            listOf(IndexRecord("12000000/a.jpg", "primary:PxEz/12000000/a.jpg", PictureName(12345678, null))),
            index.filesIn("12000000"),
        )
    }

    @Test
    fun folderRangesCoverAFolderAndItsSubfoldersOnly() {
        val index = DownloadIndex()
        index.publish(
            index.reset("tree", "primary:PxEz/"),
            listOf(
                file("root.jpg", null, null),
                file("R-18/a.jpg", null, null),
                file("R-18/deep/b.jpg", null, null),
                file("R-18 old/c.jpg", null, null),
                file("R-180/d.jpg", null, null),
                file("R-17/e.jpg", null, null),
            ),
        )
        index.record("R-18/saved.jpg", "primary:PxEz/R-18/saved.jpg", null)
        index.record("R-180/saved.jpg", "primary:PxEz/R-180/saved.jpg", null)

        assertEquals(listOf("R-18/a.jpg", "R-18/deep/b.jpg", "R-18/saved.jpg"), index.filesIn("R-18")!!.map { it.path }.sorted())
        assertEquals(listOf("R-18/deep/b.jpg"), index.filesIn("R-18/deep")!!.map { it.path })
        assertEquals(8, index.filesIn("")!!.size)
        assertEquals(listOf("root.jpg"), index.rootFiles().map { it.path })
        assertEquals(emptyList<IndexRecord>(), index.filesIn("missing"))
    }

    @Test
    fun foldingChangesIntoTheTableKeepsEveryLookup() {
        val index = DownloadIndex()
        index.publish(
            index.reset("tree", "primary:PxEz/"),
            (0 until 100).map { file("${10_000_000 + it}_p0.jpg", null, PictureName(10_000_000 + it, 0)) },
        )
        val moves = DownloadIndex.OVERLAY_LIMIT * 2 + 7
        for (i in 0 until moves) {
            val pid = 20_000_000 + i
            index.record("$pid.jpg", "primary:PxEz/$pid.jpg", PictureName(pid, null))
            index.move("$pid.jpg", "folder/$pid.jpg", "primary:PxEz/folder/$pid.jpg")
        }
        index.move("10000000_p0.jpg", "folder/10000000_p0.jpg", "primary:PxEz/folder/10000000_p0.jpg")

        assertEquals("primary:PxEz/folder/20000000.jpg", index.document(20_000_000, null))
        assertEquals("primary:PxEz/folder/${20_000_000 + moves - 1}.jpg", index.document(20_000_000 + moves - 1, null))
        assertNull(index.document("20000000.jpg"))
        assertEquals("primary:PxEz/folder/10000000_p0.jpg", index.document(10_000_000, 0))
        assertEquals("primary:PxEz/10000099_p0.jpg", index.document(10_000_099, 0))
        assertEquals(99, index.rootFiles().size)
        assertEquals(moves + 1, index.filesIn("folder")!!.size)
    }

    @Test
    fun theLatestSaveOfAPageWins() {
        val index = DownloadIndex()
        index.publish(
            index.reset("tree"),
            listOf(
                file("a/12345678_p0.jpg", "doc:a", PictureName(12345678, 0)),
                file("b/12345678_p0.jpg", "doc:b", PictureName(12345678, 0)),
            ),
        )
        index.record("c/12345678_p0.jpg", "doc:c", PictureName(12345678, 0))
        assertEquals("doc:c", index.document(12345678, 0))

        index.move("c/12345678_p0.jpg", "d/12345678_p0.png", "doc:d")
        assertEquals("doc:d", index.document(12345678, 0))
        assertEquals(PictureName(12345678, 0), index.filesIn("d")!!.single().picture)
    }
}
