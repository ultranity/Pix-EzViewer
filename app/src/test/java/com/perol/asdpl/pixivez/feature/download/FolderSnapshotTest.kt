package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class FolderSnapshotTest {
    private val records =
        listOf(
            IndexRecord("a.jpg", "primary:PxEz/a.jpg", PictureName(1234567, null)),
            IndexRecord("R-18/b.png", "primary:PxEz/R-18/b.png", PictureName(2345678, null)),
            IndexRecord("R-18/c.png", "primary:PxEz/R-18/c.png", PictureName(3456789, null)),
            IndexRecord("Artist_1/deep/d.jpg", "primary:PxEz/Artist_1/deep/d.jpg", null),
            IndexRecord("other/e.jpg", "remote:42", null),
        )

    @Test
    fun rootShowsItsFilesAndOneEntryPerSubfolder() {
        assertEquals(
            listOf(
                FolderItem("primary:PxEz/a.jpg", "a.jpg", false),
                FolderItem("primary:PxEz/R-18", "R-18", true),
                FolderItem("primary:PxEz/Artist_1", "Artist_1", true),
            ),
            folderItems(records, ""),
        )
    }

    @Test
    fun subfolderShowsOnlyItsOwnContents() {
        assertEquals(
            listOf(FolderItem("primary:PxEz/R-18/b.png", "b.png", false), FolderItem("primary:PxEz/R-18/c.png", "c.png", false)),
            folderItems(records, "R-18"),
        )
        assertEquals(listOf(FolderItem("primary:PxEz/Artist_1/deep", "deep", true)), folderItems(records, "Artist_1"))
    }

    @Test
    fun indexChangesRemoveAndAddRowsOnly() {
        val rows = listOf("dir", "a", "b", "listed-only")
        val after = mapOf("dir" to "dir", "a" to "a", "c" to "c")

        assertEquals(listOf("dir", "a", "listed-only", "c"), applyFolderChanges(rows, { it }, setOf("dir", "a", "b"), after) { it })
    }

    @Test
    fun unchangedIndexKeepsTheSameRows() {
        val rows = listOf("a", "b")

        assertSame(rows, applyFolderChanges(rows, { it }, setOf("a", "b"), mapOf("a" to "a", "b" to "b")) { it })
    }

    @Test
    fun withoutAnEarlierIndexViewOnlyAdditionsApply() {
        val rows = listOf("a", "listed-only")

        assertEquals(listOf("a", "listed-only", "new"), applyFolderChanges(rows, { it }, null, mapOf("a" to "a", "new" to "new")) { it })
    }

    @Test
    fun foldersComeFirstThenNamesIgnoringCase() {
        val items =
            listOf(FolderItem("1", "b.jpg", false), FolderItem("2", "Z", true), FolderItem("3", "A.jpg", false), FolderItem("4", "a", true))

        assertEquals(listOf("a", "Z", "A.jpg", "b.jpg"), items.sortedWith(folderOrder({ it.name }, { it.isDirectory })).map { it.name })
    }
}
