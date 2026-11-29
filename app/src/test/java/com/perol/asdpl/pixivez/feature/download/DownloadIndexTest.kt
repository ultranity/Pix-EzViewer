package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors

class DownloadIndexTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun persistsPictureAndExactTargetAndLoadsOnlyForMatchingRoot() {
        val file = File(temporaryFolder.root, "index.bin")
        DownloadIndex(file).also {
            it.load("tree:one")
            it.rebuild(listOf(IndexRecord("artist/a.jpg", "content://doc/a", PictureName(12345678, 2))), "tree:one")
        }

        val restored = DownloadIndex(file)
        restored.load("tree:one")
        assertTrue(restored.hasRoot("tree:one"))
        assertEquals("content://doc/a", restored.uri(12345678, 2))
        assertEquals("content://doc/a", restored.uri("artist/a.jpg"))
        assertFalse(restored.hasRoot("tree:two"))

        restored.load("tree:two")
        assertNull(restored.uri(12345678, 2))
        assertNull(restored.uri("artist/a.jpg"))
    }

    @Test
    fun findsStillImagesByWorkAndPageButNotUgoiraArchivesOrFrames() {
        val index = DownloadIndex(File(temporaryFolder.root, "index.bin"))
        index.rebuild(
            listOf(
                IndexRecord("single.png", "content://doc/single", PictureName(7654321, null)),
                IndexRecord("ugoira.zip", "content://doc/zip", PictureName(1234567, null)),
                IndexRecord("ugoira/1234567_ugoira0.jpg", "content://doc/frame", PictureName(1234567, null, guessed = true)),
            ),
            "tree",
        )

        assertEquals("content://doc/single", index.uri(7654321, null))
        assertNull(index.uri(7654321, 0))
        assertNull(index.uri(1234567, null))
    }

    @Test
    fun indexFromAnOlderFormatIsTreatedAsMissing() {
        val file = File(temporaryFolder.root, "index.bin")
        DataOutputStream(file.outputStream()).use {
            it.writeUTF("tree")
            it.writeUTF("")
            it.writeUTF("a.jpg")
            it.writeUTF("content://doc/a")
            it.writeInt(12345678)
        }

        val index = DownloadIndex(file).apply { load("tree") }
        assertFalse(index.hasRoot("tree"))
        assertNull(index.uri("a.jpg"))
    }

    @Test
    fun rebuildDropsDeletedEntriesAndKeepsNamesParsedWhenSaved() {
        val index = DownloadIndex(File(temporaryFolder.root, "index.bin"))
        index.load("tree")
        index.rebuild(
            listOf(IndexRecord("custom/file.jpg", "content://doc/1", PictureName(7654321, 1))),
            "tree",
        )
        index.rebuild(listOf(IndexRecord("custom/file.jpg", "content://doc/1", null)), "tree")

        assertEquals("content://doc/1", index.uri(7654321, 1))
        index.rebuild(emptyList(), "tree")
        assertNull(index.uri(7654321, 1))
        assertNull(index.uri("custom/file.jpg"))
    }

    @Test
    fun incrementalWritesAndRenameSurviveRestart() {
        val file = File(temporaryFolder.root, "index.bin")
        val index = DownloadIndex(file)
        index.rebuild(emptyList(), "tree")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit { index.record("one.jpg", "content://doc/one", PictureName(12345678, 0)) }
            val second = executor.submit { index.record("two.jpg", "content://doc/two", PictureName(12345678, 1)) }
            first.get()
            second.get()
        } finally {
            executor.shutdown()
        }
        index.renameByPath("one.jpg", "renamed.jpg", "content://doc/renamed")
        index.record("two.jpg", "content://doc/two2", PictureName(23456789, 0))

        val restored = DownloadIndex(file).apply { load("tree") }
        assertNull(restored.uri("one.jpg"))
        assertEquals("content://doc/renamed", restored.uri("renamed.jpg"))
        assertEquals("content://doc/renamed", restored.uri(12345678, 0))
        assertEquals("content://doc/two2", restored.uri("two.jpg"))
        assertEquals("content://doc/two2", restored.uri(23456789, 0))
        assertNull(restored.uri(12345678, 1))
    }

    @Test
    fun repairsInterruptedFinalIndexRecordBeforeAppendingAgain() {
        val file = File(temporaryFolder.root, "index.bin")
        DownloadIndex(file).apply {
            rebuild(emptyList(), "tree")
            record("one.jpg", "content://doc/one", PictureName(12345678, null))
        }
        RandomAccessFile(file, "rw").use {
            it.seek(it.length())
            it.writeUTF("")
            it.writeUTF("unfinished.jpg")
        }

        DownloadIndex(file).apply {
            load("tree")
            assertNull(uri("unfinished.jpg"))
            record("two.jpg", "content://doc/two", PictureName(23456789, null))
        }

        val restored = DownloadIndex(file).apply { load("tree") }
        assertEquals("content://doc/one", restored.uri("one.jpg"))
        assertEquals("content://doc/two", restored.uri("two.jpg"))
    }
}
