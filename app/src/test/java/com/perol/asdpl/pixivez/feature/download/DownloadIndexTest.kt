package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.Executors

class DownloadIndexTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun persistsPidAndExactTargetAndLoadsOnlyForMatchingRoot() {
        val file = File(temporaryFolder.root, "index.bin")
        DownloadIndex(file).also {
            it.load("tree:one")
            it.rebuild(listOf(IndexRecord("artist/a.jpg", "content://doc/a", 12345678)), "tree:one")
        }

        val restored = DownloadIndex(file)
        restored.load("tree:one")
        assertTrue(restored.contains(12345678))
        assertEquals("content://doc/a", restored.uri("artist/a.jpg"))
        assertFalse(restored.hasRoot("tree:two"))

        restored.load("tree:two")
        assertFalse(restored.contains(12345678))
        assertNull(restored.uri("artist/a.jpg"))
    }

    @Test
    fun rebuildDropsDeletedEntriesAndKeepsExplicitIdsForExistingCustomNames() {
        val index = DownloadIndex(File(temporaryFolder.root, "index.bin"))
        index.load("tree")
        index.rebuild(
            listOf(IndexRecord("custom/file.jpg", "content://doc/1", 7654321)),
            "tree",
        )
        index.rebuild(listOf(IndexRecord("custom/file.jpg", "content://doc/1", null)), "tree")

        assertTrue(index.contains(7654321))
        assertEquals("content://doc/1", index.uri("custom/file.jpg"))
        index.rebuild(emptyList(), "tree")
        assertFalse(index.contains(7654321))
        assertNull(index.uri("custom/file.jpg"))
    }

    @Test
    fun incrementalWritesAndRenameSurviveRestart() {
        val file = File(temporaryFolder.root, "index.bin")
        val index = DownloadIndex(file)
        index.rebuild(emptyList(), "tree")
        val executor = Executors.newFixedThreadPool(2)
        try {
            val first = executor.submit { index.record("one.jpg", "content://doc/one", 12345678) }
            val second = executor.submit { index.record("two.jpg", "content://doc/two", 12345678) }
            first.get()
            second.get()
        } finally {
            executor.shutdown()
        }
        index.renameByPath("one.jpg", "renamed.jpg", "content://doc/renamed")
        index.record("two.jpg", "content://doc/two2", 23456789)

        val restored = DownloadIndex(file).apply { load("tree") }
        assertNull(restored.uri("one.jpg"))
        assertEquals("content://doc/renamed", restored.uri("renamed.jpg"))
        assertEquals("content://doc/two2", restored.uri("two.jpg"))
        assertEquals(2, restored.pidCount)
        restored.record("renamed.jpg", "content://doc/renamed2", 23456789)
        assertFalse(restored.contains(12345678))
    }

    @Test
    fun repairsInterruptedFinalIndexRecordBeforeAppendingAgain() {
        val file = File(temporaryFolder.root, "index.bin")
        DownloadIndex(file).apply {
            rebuild(emptyList(), "tree")
            record("one.jpg", "content://doc/one", 12345678)
        }
        RandomAccessFile(file, "rw").use {
            it.seek(it.length())
            it.writeUTF("")
            it.writeUTF("unfinished.jpg")
        }

        DownloadIndex(file).apply {
            load("tree")
            assertNull(uri("unfinished.jpg"))
            record("two.jpg", "content://doc/two", 23456789)
        }

        val restored = DownloadIndex(file).apply { load("tree") }
        assertEquals("content://doc/one", restored.uri("one.jpg"))
        assertEquals("content://doc/two", restored.uri("two.jpg"))
    }
}
