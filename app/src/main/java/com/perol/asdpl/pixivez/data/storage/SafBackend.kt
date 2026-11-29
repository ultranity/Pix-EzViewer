package com.perol.asdpl.pixivez.data.storage

import android.content.ContentResolver
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.perol.asdpl.pixivez.app.PxEZApp
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Columns a scan queries for children of a folder of [authority]. Local storage document IDs are the folder's ID plus
 * the name, so the ID column is left out there: every row crosses the binder, and on a 15k-file folder reading the rows
 * took as long as building the listing. Other providers' IDs are opaque and must be read.
 */
internal fun scanColumns(authority: String?): Array<String> =
    if (authority == EXTERNAL_STORAGE_AUTHORITY) {
        arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
    } else {
        arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_DOCUMENT_ID)
    }

/** Documents reached through their provider with `DocumentsContract`. */
internal object SafBackend : StorageBackend {
    private val PROJECTION =
        arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    private val resolver: ContentResolver get() = PxEZApp.instance.contentResolver

    override val name = "SAF"

    override fun stat(uri: Uri): Entry? =
        try {
            query(uri)?.firstOrNull()
        } catch (_: FileNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }

    override fun list(dir: Uri): List<Entry> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(dir, DocumentsContract.getDocumentId(dir))
        return query(children, parent = dir) ?: throw IOException("Cannot list $dir")
    }

    override fun child(
        dir: Uri,
        name: String,
    ): Entry? {
        if (dir.authority == EXTERNAL_STORAGE_AUTHORITY) {
            return stat(DocumentsContract.buildDocumentUriUsingTree(dir, childDocumentId(DocumentsContract.getDocumentId(dir), name)))
        }
        val children = list(dir)
        return children.firstOrNull { it.name == name } ?: children.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    override fun createDirectory(
        dir: Uri,
        name: String,
    ): Uri =
        DocumentsContract.createDocument(resolver, dir, Document.MIME_TYPE_DIR, name)
            ?: throw IOException("createDirectory failed: $name in $dir")

    override fun createFile(
        dir: Uri,
        name: String,
    ): Uri =
        DocumentsContract.createDocument(resolver, dir, mimeOf(name), name)
            ?: throw IOException("createFile failed: $name in $dir")

    override fun openInput(uri: Uri): InputStream = resolver.openInputStream(uri) ?: throw FileNotFoundException(uri.toString())

    override fun openOutput(uri: Uri): OutputStream = resolver.openOutputStream(uri, "w") ?: throw FileNotFoundException(uri.toString())

    override fun delete(uri: Uri): Boolean = DocumentsContract.deleteDocument(resolver, uri)

    override fun rename(
        uri: Uri,
        name: String,
    ): Uri? = DocumentsContract.renameDocument(resolver, uri, name)

    /** Providers cannot rename over a document, so the old one is deleted first. */
    override fun replace(
        written: Uri,
        target: Uri,
        name: String,
    ): Uri {
        if (!delete(target)) {
            delete(written)
            throw IOException("delete existing file failed: $target")
        }
        return rename(written, name) ?: throw IOException("Cannot rename $written to $name")
    }

    @RequiresApi(Build.VERSION_CODES.N)
    override fun move(
        document: Uri,
        from: Uri,
        to: Uri,
    ): Uri? = DocumentsContract.moveDocument(resolver, document, from, to)

    override fun canMove(root: Uri): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        return try {
            resolver.query(root, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use {
                it.moveToFirst() && it.getInt(0) and Document.FLAG_SUPPORTS_MOVE != 0
            } == true
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun scanFolder(
        base: Uri,
        document: String,
        pause: suspend () -> Long,
        file: (name: String, document: String?) -> Unit,
    ): FolderScan {
        val columns = scanColumns(base.authority)
        val derived = columns.size == 2
        val folders = ArrayList<Pair<String, String>>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(base, document)
        // The provider builds the whole listing inside the query call (paging arguments are ignored), so that part
        // cannot pause; reading the rows fetches them window by window, and the cursor simply stays open while paused.
        val queryStart = SystemClock.elapsedRealtime()
        val cursor = resolver.query(children, columns, null, null, null) ?: throw IOException("Cannot list $document")
        val readStart = SystemClock.elapsedRealtime()
        var paused = 0L
        var rows = 0
        cursor.use { c ->
            while (c.moveToNext()) {
                if (++rows % ENTRIES_PER_PAUSE == 0) paused += pause()
                val name = c.getString(0) ?: continue
                if (name.startsWith('.')) continue
                if (c.getString(1) == Document.MIME_TYPE_DIR) {
                    folders += (if (derived) childDocumentId(document, name) else c.getString(2)) to name
                } else {
                    file(name, if (derived) null else c.getString(2))
                }
            }
        }
        return FolderScan(folders, readStart - queryStart, SystemClock.elapsedRealtime() - readStart - paused, paused)
    }

    private fun mimeOf(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"

    /** The provider tells the media store itself. */
    override fun mediaChanged(vararg uris: Uri) = Unit

    private fun query(
        uri: Uri,
        parent: Uri? = null,
    ): List<Entry>? =
        resolver.query(uri, PROJECTION, null, null, null)?.use { c ->
            buildList(c.count) {
                while (c.moveToNext()) add(c.toEntry(parent ?: uri, parent != null))
            }
        }

    private fun Cursor.toEntry(
        base: Uri,
        isChild: Boolean,
    ) = Entry(
        uri = if (isChild) DocumentsContract.buildDocumentUriUsingTree(base, getString(0)) else base,
        name = getString(1) ?: "",
        isDirectory = getString(2) == Document.MIME_TYPE_DIR,
        size = if (isNull(3)) 0 else getLong(3),
        lastModified = if (isNull(4)) 0 else getLong(4),
    )
}
