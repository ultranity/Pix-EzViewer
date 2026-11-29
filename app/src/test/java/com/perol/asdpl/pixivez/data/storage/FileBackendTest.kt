package com.perol.asdpl.pixivez.data.storage

import android.provider.DocumentsContract
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FileBackendTest {
    @get:Rule val temp = TemporaryFolder()

    private val shared get() = temp.root
    private val backend by lazy { FileBackend(mapOf("primary" to shared)) }
    private val tree by lazy { DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:PxEz") }
    private val root by lazy { DocumentsContract.buildDocumentUriUsingTree(tree, "primary:PxEz") }

    private fun folder(path: String) = File(shared, path).apply { mkdirs() }

    @Test
    fun scanListsNamesAndDerivesFolderIds() {
        folder("PxEz/R-18")
        File(shared, "PxEz/a.jpg").writeText("a")
        File(shared, "PxEz/.nomedia").writeText("")
        File(shared, "PxEz/notes.txt").writeText("")
        val files = ArrayList<Pair<String, String?>>()

        val scan = runBlocking { backend.scanFolder(root, "primary:PxEz", { 0L }) { name, document -> files += name to document } }

        assertEquals(listOf("a.jpg" to null, "notes.txt" to null), files.sortedBy { it.first })
        assertEquals(listOf("primary:PxEz/R-18" to "R-18"), scan.subfolders)
    }

    @Test
    fun writesRenamesAndMovesAsFiles() {
        folder("PxEz")
        val created = backend.createFile(root, "1_p0.jpg")
        backend.openOutput(created).use { it.write(byteArrayOf(1, 2, 3)) }
        assertEquals("primary:PxEz/1_p0.jpg", DocumentsContract.getDocumentId(created))
        assertEquals(3L, backend.stat(created)!!.size)

        val renamed = backend.rename(created, "2_p0.jpg")!!
        assertEquals("primary:PxEz/2_p0.jpg", DocumentsContract.getDocumentId(renamed))
        File(shared, "PxEz/3_p0.jpg").writeText("x")
        assertNull("an existing name is not replaced", backend.rename(renamed, "3_p0.jpg"))

        val target = backend.createDirectory(root, "1000000")
        val moved = backend.move(renamed, root, target)!!
        assertEquals("primary:PxEz/1000000/2_p0.jpg", DocumentsContract.getDocumentId(moved))
        assertTrue(File(shared, "PxEz/1000000/2_p0.jpg").isFile)
        assertFalse(File(shared, "PxEz/2_p0.jpg").exists())
        assertEquals(listOf("1000000", "3_p0.jpg"), backend.list(root).map { it.name }.sorted())
        assertNull(backend.child(root, "missing.jpg"))
    }

    @Test
    fun replaceSwapsTheFinishedFileInAtOnce() {
        folder("PxEz")
        File(shared, "PxEz/1.zip").writeText("old")
        val target = backend.child(root, "1.zip")!!.uri
        val written = backend.createFile(root, ".pending-1.zip")
        backend.openOutput(written).use { it.write("new".toByteArray()) }

        assertEquals(target, backend.replace(written, target, "1.zip"))
        assertEquals("new", File(shared, "PxEz/1.zip").readText())
        assertFalse(File(shared, "PxEz/.pending-1.zip").exists())
    }

    @Test
    fun otherProvidersDoNotMap() {
        val other = DocumentsContract.buildDocumentUri("com.android.providers.downloads.documents", "msf:12")
        assertNull(backend.file(other))
        assertEquals(File(shared, "PxEz"), backend.file(root))
    }
}
