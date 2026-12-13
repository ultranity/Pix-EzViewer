package com.perol.asdpl.pixivez.data.storage

import android.net.Uri
import android.provider.DocumentsContract
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = android.app.Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class StorageCopyInIfAbsentTest {
    @get:Rule val temp = TemporaryFolder()

    private val shared get() = temp.root
    private val fileBackend by lazy { FileBackend(mapOf("primary" to shared)) }
    private val tree by lazy { DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, "primary:PxEz") }
    private val root by lazy { DocumentsContract.buildDocumentUriUsingTree(tree, "primary:PxEz") }

    @Test
    fun localFileBackendRefusesSilentOverwriteWhenReplaceExistingIsFalse() {
        val folder = File(shared, "PxEz").apply { mkdirs() }
        val existingBytes = byteArrayOf(1, 2, 3, 4, 5)
        val newBytes = byteArrayOf(9, 8, 7)
        val targetFile = File(folder, "1.png").apply { writeBytes(existingBytes) }

        val skipped =
            Storage.run {
                fileBackend.writeLocked(listOf("1.png"), root, replaceExisting = false) { out ->
                    out.write(newBytes)
                }
            }

        assertNull(skipped)
        assertArrayEquals(existingBytes, targetFile.readBytes())
        assertFalse(File(folder, ".pending-1.png").exists())

        val created =
            Storage.run {
                fileBackend.writeLocked(listOf("2.png"), root, replaceExisting = false) { out ->
                    out.write(newBytes)
                }
            }

        assertNotNull(created)
        assertArrayEquals(newBytes, File(folder, "2.png").readBytes())
    }

    @Test
    fun localFileBackendAllowsAuthorizedReplacementWhenReplaceExistingIsTrue() {
        val folder = File(shared, "PxEz").apply { mkdirs() }
        val targetFile = File(folder, "1.zip").apply { writeBytes("small-zip".toByteArray()) }
        val upgraded = "large-zip-payload".toByteArray()

        val replaced =
            Storage.run {
                fileBackend.writeLocked(listOf("1.zip"), root, replaceExisting = true) { out ->
                    out.write(upgraded)
                }
            }

        assertNotNull(replaced)
        assertArrayEquals(upgraded, targetFile.readBytes())
        assertFalse(File(folder, ".pending-1.zip").exists())
    }

    @Test
    fun safLikeBackendRefusesSilentOverwriteAndAllowsAuthorizedReplacement() {
        val fakeSaf = FakeSafBackend()
        val safRoot = fakeSaf.rootUri
        val existingBytes = "external-user-file".toByteArray()
        val newBytes = "cached-original".toByteArray()
        fakeSaf.seedFile("1_p1.png", existingBytes)

        val skipped =
            Storage.run {
                fakeSaf.writeLocked(listOf("1_p1.png"), safRoot, replaceExisting = false) { out ->
                    out.write(newBytes)
                }
            }

        assertNull(skipped)
        assertArrayEquals(existingBytes, fakeSaf.readFile("1_p1.png"))
        assertEquals(0, fakeSaf.replaceCalls)
        assertEquals(0, fakeSaf.createFileCalls)

        val replaced =
            Storage.run {
                fakeSaf.writeLocked(listOf("1_p1.png"), safRoot, replaceExisting = true) { out ->
                    out.write(newBytes)
                }
            }

        assertNotNull(replaced)
        assertArrayEquals(newBytes, fakeSaf.readFile("1_p1.png"))
        assertEquals(1, fakeSaf.replaceCalls)
    }

    private class FakeSafBackend : StorageBackend {
        override val name: String = "fake-saf"
        val rootUri: Uri = Uri.parse("content://fake.saf/tree/root")
        private val files = LinkedHashMap<String, ByteArray>()
        var createFileCalls = 0
        var replaceCalls = 0

        fun seedFile(
            name: String,
            bytes: ByteArray,
        ) {
            files[name] = bytes.copyOf()
        }

        fun readFile(name: String): ByteArray? = files[name]?.copyOf()

        private fun fileUri(name: String): Uri = Uri.parse("content://fake.saf/doc/$name")

        private fun nameOf(uri: Uri): String = requireNotNull(uri.lastPathSegment)

        override fun stat(uri: Uri): Entry? {
            if (uri == rootUri) return Entry(rootUri, "root", isDirectory = true, size = 0L, lastModified = 0L)
            val name = nameOf(uri)
            val bytes = files[name] ?: return null
            return Entry(uri, name, isDirectory = false, size = bytes.size.toLong(), lastModified = 0L)
        }

        override fun list(dir: Uri): List<Entry> =
            files.map { (name, bytes) -> Entry(fileUri(name), name, isDirectory = false, size = bytes.size.toLong(), lastModified = 0L) }

        override fun child(
            dir: Uri,
            name: String,
        ): Entry? = files[name]?.let { Entry(fileUri(name), name, isDirectory = false, size = it.size.toLong(), lastModified = 0L) }

        override fun createDirectory(
            dir: Uri,
            name: String,
        ): Uri = rootUri

        override fun createFile(
            dir: Uri,
            name: String,
        ): Uri {
            createFileCalls++
            files[name] = ByteArray(0)
            return fileUri(name)
        }

        override fun openInput(uri: Uri): InputStream = ByteArrayInputStream(files[nameOf(uri)] ?: ByteArray(0))

        override fun openOutput(uri: Uri): OutputStream {
            val name = nameOf(uri)
            return object : ByteArrayOutputStream() {
                override fun close() {
                    super.close()
                    files[name] = toByteArray()
                }
            }
        }

        override fun delete(uri: Uri): Boolean = files.remove(nameOf(uri)) != null

        override fun rename(
            uri: Uri,
            name: String,
        ): Uri? {
            val old = nameOf(uri)
            val bytes = files.remove(old) ?: return null
            files[name] = bytes
            return fileUri(name)
        }

        override fun replace(
            written: Uri,
            target: Uri,
            name: String,
        ): Uri {
            replaceCalls++
            val bytes = files.remove(nameOf(written)) ?: ByteArray(0)
            files[name] = bytes
            return target
        }

        override fun move(
            document: Uri,
            from: Uri,
            to: Uri,
        ): Uri? = null

        override fun canMove(root: Uri): Boolean = false

        override suspend fun scanFolder(
            base: Uri,
            document: String,
            pause: suspend () -> Long,
            file: (name: String, document: String?) -> Unit,
        ): FolderScan = FolderScan(emptyList(), 0L, 0L, 0L)

        override fun mediaChanged(vararg uris: Uri) = Unit
    }
}
