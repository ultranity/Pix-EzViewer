package com.perol.asdpl.pixivez.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.download.FileUtil
import com.perol.asdpl.pixivez.feature.download.LEGACY_DOWNLOAD_LOG
import com.perol.asdpl.pixivez.feature.download.PictureName
import com.perol.asdpl.pixivez.feature.download.PictureNames
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

data class Entry(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long,
)

/** Pure authorization state rule, kept separate so root validity can be unit tested. */
internal fun hasUsableRoot(
    preferenceExists: Boolean,
    readGrantExists: Boolean,
    writeGrantExists: Boolean,
    documentExists: Boolean,
) = preferenceExists && readGrantExists && writeGrantExists && documentExists

internal fun isSafeStoragePath(rel: List<String>) = rel.all { it.isNotEmpty() && it != "." && it != ".." && '/' !in it && '\\' !in it }

private val savedPictureExtensions = setOf("jpg", "jpeg", "png", "gif", "zip")

/** Files the app saves for a work: pages, ugoira GIFs and ugoira ZIPs. */
internal fun isSavedPicture(name: String) = name.substringAfterLast('.', "").lowercase() in savedPictureExtensions

object Storage {
    private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    private const val OCTET_STREAM = "application/octet-stream"
    private val PROJECTION =
        arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
        )
    private val PERMISSION_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val context: Context get() = PxEZApp.instance
    private val resolver: ContentResolver get() = context.contentResolver
    private val ioMutex = Mutex()
    private val mutableRoot = MutableStateFlow<Uri?>(null)
    val root: StateFlow<Uri?> = mutableRoot.asStateFlow()

    @Volatile private var cachedDisplayPath: String? = null
    val stagingRoot: File by lazy { File(context.noBackupFilesDir, "downloads") }
    val displayPath: String? get() = cachedDisplayPath

    suspend fun init() =
        ioMutex.withLock {
            val entry = validatedRoot()
            FileUtil.loadIndex(entry?.uri)
            publishRoot(entry)
        }

    /** A missing grant or unavailable document is treated as an unset download folder. */
    suspend fun revalidate(): Uri? =
        ioMutex.withLock {
            val entry = validatedRoot()
            publishRoot(entry)
            entry?.uri
        }

    private fun validatedRoot(): Entry? {
        val entry = grantedEntry(appSettings.storageRoot)
        if (entry == null && appSettings.storageRoot != null) {
            Timber.tag("Storage").w("download folder dropped, grant or document missing: %s", appSettings.storageRoot)
            appSettings.saveStorageFolder(downloadRoot = true, uri = null)
        }
        return entry
    }

    private fun publishRoot(
        entry: Entry?,
        refresh: Boolean = false,
    ) {
        if (entry == null) {
            FileUtil.clearMemory()
        } else if (refresh || !FileUtil.hasIndexedRoot(entry.uri)) {
            scanRootLocked(entry.uri)
        }
        cachedDisplayPath = entry?.name
        mutableRoot.value = entry?.uri
    }

    suspend fun setRoot(treeUri: Uri) =
        ioMutex.withLock {
            val entry =
                stat(treeRoot(treeUri))?.takeIf { it.isDirectory }
                    ?: throw IOException("Selected storage folder is unavailable")
            grantLocked(treeUri, downloadRoot = true)
            Timber.tag("Storage").i("download folder set: %s", entry.uri)
            val changed = mutableRoot.value != entry.uri
            if (changed) FileUtil.loadIndex(entry.uri)
            publishRoot(entry, refresh = changed)
        }

    suspend fun setImageManagerDirectory(treeUri: Uri) =
        ioMutex.withLock {
            grantLocked(treeUri, downloadRoot = false)
        }

    private fun grantLocked(
        treeUri: Uri,
        downloadRoot: Boolean,
    ) {
        resolver.takePersistableUriPermission(treeUri, PERMISSION_FLAGS)
        val oldUri = if (downloadRoot) appSettings.storageRoot else appSettings.imageManagerDirectory
        appSettings.saveStorageFolder(downloadRoot, treeUri.toString())
        val kept = listOf(appSettings.storageRoot, appSettings.imageManagerDirectory)
        if (oldUri != null && oldUri !in kept) {
            resolver.persistedUriPermissions.firstOrNull { it.uri.toString() == oldUri }?.let { permission ->
                var flags = 0
                if (permission.isReadPermission) flags = flags or Intent.FLAG_GRANT_READ_URI_PERMISSION
                if (permission.isWritePermission) flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                if (flags != 0) resolver.releasePersistableUriPermission(permission.uri, flags)
            }
        }
    }

    fun imageManagerDirectory(): Uri? = grantedEntry(appSettings.imageManagerDirectory)?.uri

    private fun grantedEntry(folder: String?): Entry? {
        val uri = folder?.let(Uri::parse) ?: return null
        val permission = resolver.persistedUriPermissions.firstOrNull { it.uri == uri }
        val entry =
            if (permission?.isReadPermission == true && permission.isWritePermission) {
                try {
                    stat(treeRoot(uri))
                } catch (_: IllegalArgumentException) {
                    null
                }
            } else {
                null
            }
        return entry.takeIf {
            hasUsableRoot(
                true,
                permission?.isReadPermission == true,
                permission?.isWritePermission == true,
                entry?.isDirectory == true,
            )
        }
    }

    fun relPath(vararg parts: String): List<String> = parts.flatMap { it.split('/') }.filter { it.isNotEmpty() }

    fun stat(uri: Uri): Entry? =
        try {
            query(uri)?.firstOrNull()
        } catch (_: FileNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }

    fun list(dir: Uri): List<Entry> {
        val children =
            DocumentsContract.buildChildDocumentsUriUsingTree(
                dir,
                DocumentsContract.getDocumentId(dir),
            )
        return query(children, parent = dir) ?: throw IOException("Cannot list $dir")
    }

    fun child(
        dir: Uri,
        name: String,
    ): Entry? {
        if (dir.authority == EXTERNAL_STORAGE_AUTHORITY) {
            val docId = DocumentsContract.getDocumentId(dir)
            val childId = if (docId.endsWith(':')) docId + name else "$docId/$name"
            return stat(DocumentsContract.buildDocumentUriUsingTree(dir, childId))
        }
        val children = list(dir)
        return children.firstOrNull { it.name == name }
            ?: children.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    fun find(
        rel: List<String>,
        from: Uri? = mutableRoot.value,
    ): Entry? {
        validatePath(rel)
        from ?: return null
        var node = stat(from) ?: return null
        for (name in rel) {
            if (!node.isDirectory) return null
            node = child(node.uri, name) ?: return null
        }
        return node
    }

    private fun requireRoot(): Uri = mutableRoot.value ?: throw IOException("No storage directory selected")

    private fun validatePath(rel: List<String>) {
        require(isSafeStoragePath(rel)) {
            "Invalid storage path: $rel"
        }
    }

    private fun mkdirsLocked(
        rel: List<String>,
        from: Uri,
    ): Uri =
        rel.fold(from) { dir, name ->
            val existing = child(dir, name)
            when {
                existing?.isDirectory == true -> existing.uri
                existing != null -> throw IOException("not a directory: ${existing.uri}")
                else ->
                    DocumentsContract.createDocument(resolver, dir, Document.MIME_TYPE_DIR, name)
                        ?: throw IOException("createDirectory failed: $name in $dir")
            }
        }

    internal suspend fun copyIn(
        src: File,
        rel: List<String>,
        picture: PictureName? = null,
        restrictedDir: List<String>? = null,
    ): Uri =
        ioMutex.withLock {
            val root = requireRoot()
            validatePath(rel)
            if (restrictedDir != null) {
                validatePath(restrictedDir)
                val restricted = mkdirsLocked(restrictedDir, root)
                if (child(restricted, ".nomedia") == null) writeLocked(listOf(".nomedia"), restricted) {}
            }
            val uri = writeLocked(rel, root) { out -> src.inputStream().use { it.copyTo(out) } }
            if (picture != null) FileUtil.recordSavedFile(relativePath(uri, root) ?: rel, uri, picture)
            uri
        }

    private fun writeLocked(
        rel: List<String>,
        from: Uri,
        writer: (OutputStream) -> Unit,
    ): Uri {
        require(rel.isNotEmpty())
        val dir = mkdirsLocked(rel.dropLast(1), from)
        val name = rel.last()
        child(dir, name)?.let {
            if (it.isDirectory) throw IOException("cannot replace a directory: ${it.uri}")
            if (!delete(it.uri)) throw IOException("delete existing file failed: ${it.uri}")
        }
        val target =
            DocumentsContract.createDocument(resolver, dir, mimeOf(name), name)
                ?: throw IOException("createFile failed: $name in $dir")
        try {
            openOutput(target).use(writer)
        } catch (e: Exception) {
            try {
                delete(target)
            } catch (cleanupError: Exception) {
                e.addSuppressed(cleanupError)
            }
            throw e
        }
        return target
    }

    fun openInput(uri: Uri): InputStream =
        resolver.openInputStream(uri)
            ?: throw FileNotFoundException(uri.toString())

    fun displayName(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

    private fun openOutput(uri: Uri): OutputStream = resolver.openOutputStream(uri, "w") ?: throw FileNotFoundException(uri.toString())

    suspend fun rename(
        uri: Uri,
        name: String,
    ): Entry? =
        ioMutex.withLock {
            validatePath(listOf(name))
            val renamed = DocumentsContract.renameDocument(resolver, uri, name) ?: return@withLock null
            val entry = stat(renamed) ?: throw IOException("Cannot read renamed document $renamed")
            val root = mutableRoot.value
            val oldPath = relativePath(uri, root)
            if (oldPath == null) {
                FileUtil.renameSavedUri(uri, entry.name, renamed)
            } else {
                val rootDocument =
                    DocumentsContract.buildDocumentUriUsingTree(
                        requireNotNull(root),
                        DocumentsContract.getDocumentId(renamed),
                    )
                FileUtil.renameSavedFile(oldPath, oldPath.dropLast(1) + entry.name, rootDocument)
            }
            entry
        }

    private fun delete(uri: Uri): Boolean = DocumentsContract.deleteDocument(resolver, uri)

    fun mimeOf(name: String): String =
        MimeTypeMap
            .getSingleton()
            .getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: OCTET_STREAM

    private fun treeRoot(treeUri: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(
            treeUri,
            DocumentsContract.getTreeDocumentId(treeUri),
        )

    private fun relativePath(
        uri: Uri,
        root: Uri?,
    ): List<String>? {
        if (root?.authority != EXTERNAL_STORAGE_AUTHORITY || uri.authority != root.authority) return null
        val rootId = DocumentsContract.getDocumentId(root)
        val id = DocumentsContract.getDocumentId(uri)
        val prefix = if (rootId.endsWith(':')) rootId else "$rootId/"
        if (!id.startsWith(prefix) || id == rootId) return null
        return id.removePrefix(prefix).split('/')
    }

    suspend fun refreshIndex() =
        ioMutex.withLock {
            publishRoot(validatedRoot(), refresh = true)
        }

    private fun scanRootLocked(root: Uri) {
        val saved = mutableListOf<SavedFile>()
        var legacyLog: Uri? = null
        walk(root) { rel, entry ->
            if (rel == listOf(LEGACY_DOWNLOAD_LOG)) legacyLog = entry.uri
            if (isSavedPicture(entry.name)) saved += SavedFile(rel, entry.uri, PictureNames.parse(entry.name))
        }
        FileUtil.rebuildIndex(saved, root, legacyLog)
    }

    /** Visits every file below the folder [treeUri] picked with `OpenDocumentTree`. */
    fun walkTree(
        treeUri: Uri,
        visit: (List<String>, Entry) -> Unit,
    ) = walk(treeRoot(treeUri), visit = visit)

    /** Visits every file below [dir] with its path relative to [dir]; hidden entries are skipped. */
    private fun walk(
        dir: Uri,
        prefix: List<String> = emptyList(),
        visit: (List<String>, Entry) -> Unit,
    ) {
        for (entry in list(dir)) {
            if (entry.name.startsWith('.')) continue
            val rel = prefix + entry.name
            if (entry.isDirectory) walk(entry.uri, rel, visit) else visit(rel, entry)
        }
    }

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

internal data class SavedFile(
    val path: List<String>,
    val uri: Uri,
    val picture: PictureName?,
)
