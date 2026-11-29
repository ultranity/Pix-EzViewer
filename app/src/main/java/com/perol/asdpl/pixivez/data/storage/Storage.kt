package com.perol.asdpl.pixivez.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.download.FileUtil
import com.perol.asdpl.pixivez.feature.download.LEGACY_DOWNLOAD_LOG
import com.perol.asdpl.pixivez.feature.download.PictureName
import com.perol.asdpl.pixivez.feature.download.PictureNames
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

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
    private val CHILD_PROJECTION =
        arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
    private val PERMISSION_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val context: Context get() = PxEZApp.instance
    private val resolver: ContentResolver get() = context.contentResolver
    private val ioMutex = Mutex()
    private val mutableRoot = MutableStateFlow<Uri?>(null)
    val root: StateFlow<Uri?> = mutableRoot.asStateFlow()

    @Volatile private var cachedDisplayPath: String? = null

    @Volatile private var scanJob: Job? = null

    /**
     * The launch scan runs on one background-priority thread and yields to foreground storage work: provider calls
     * queue in the same provider process, and a 15k-row listing next to them made downloads and browsing wait.
     */
    private val scanDispatcher =
        Executors
            .newSingleThreadExecutor { task ->
                Thread({
                    Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                    task.run()
                }, "download-scan")
            }.asCoroutineDispatcher()
    private const val QUIET_MILLIS = 1500L
    private const val ROWS_PER_YIELD = 256

    @PublishedApi internal val foregroundOperations = AtomicInteger()

    @PublishedApi @Volatile
    internal var lastForeground = 0L

    /** Runs [block] as foreground storage work, which the background scan pauses for. */
    inline fun <T> foreground(block: () -> T): T {
        foregroundOperations.incrementAndGet()
        try {
            return block()
        } finally {
            lastForeground = SystemClock.elapsedRealtime()
            foregroundOperations.decrementAndGet()
        }
    }

    /** Notes foreground use that does not go through this object, such as showing a saved picture. */
    fun noteForeground() {
        lastForeground = SystemClock.elapsedRealtime()
    }

    /** Waits until no foreground work has run for [QUIET_MILLIS]; returns how long it waited. */
    private suspend fun yieldToForeground(): Long {
        var waited = 0L
        while (true) {
            val wait =
                if (foregroundOperations.get() > 0) {
                    QUIET_MILLIS
                } else {
                    QUIET_MILLIS - (SystemClock.elapsedRealtime() - lastForeground)
                }
            if (wait <= 0) return waited
            delay(wait)
            waited += wait
        }
    }

    /** Timing of one scan, for its log line. */
    private class ScanStats {
        var paused = 0L
        val folders = ArrayList<String>()
    }

    val stagingRoot: File by lazy { File(context.noBackupFilesDir, "downloads") }
    val displayPath: String? get() = cachedDisplayPath

    suspend fun init() =
        ioMutex.withLock {
            // Left by versions that kept the file index on disk.
            File(context.noBackupFilesDir, "download-index.bin").delete()
            publishRoot(validatedRoot())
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
        cachedDisplayPath = entry?.name
        mutableRoot.value = entry?.uri
        if (entry == null) {
            scanJob?.cancel()
            FileUtil.resetIndex(null)
        } else if (refresh || !FileUtil.hasIndexedRoot(entry.uri)) {
            startScan(entry.uri)
        }
    }

    /** Scans the download folder in the background; saves and renames keep working meanwhile. */
    private fun startScan(root: Uri) {
        scanJob?.cancel()
        val generation = FileUtil.resetIndex(root)
        scanJob = PxEZApp.instance.applicationScope.launch(scanDispatcher) { scan(root, generation) }
    }

    private suspend fun scan(
        root: Uri,
        generation: Int,
    ) {
        val started = SystemClock.elapsedRealtime()
        try {
            val parser = PictureNames.current()
            val saved = ArrayList<SavedFile>()
            var legacyLog: String? = null
            val stats = ScanStats()
            walk(root, stats = stats) { rel, document, name ->
                if (rel.size == 1 && name == LEGACY_DOWNLOAD_LOG) legacyLog = document
                if (isSavedPicture(name)) saved += SavedFile(rel, document, parser.parse(name))
            }
            FileUtil.publishScan(generation, saved, legacyLog?.let { stat(documentUri(root, it)) })
            Timber.tag("Storage").i(
                "download folder scan: %d files, %d ms total, %d ms paused, query+read per folder: %s",
                saved.size,
                SystemClock.elapsedRealtime() - started,
                stats.paused,
                stats.folders.joinToString(", "),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("Storage").e(e, "download folder scan failed")
        }
    }

    suspend fun setRoot(treeUri: Uri) =
        ioMutex.withLock {
            val entry =
                stat(treeRoot(treeUri))?.takeIf { it.isDirectory }
                    ?: throw IOException("Selected storage folder is unavailable")
            grantLocked(treeUri, downloadRoot = true)
            Timber.tag("Storage").i("download folder set: %s", entry.uri)
            publishRoot(entry, refresh = mutableRoot.value != entry.uri)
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
            foreground { query(uri)?.firstOrNull() }
        } catch (_: FileNotFoundException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SecurityException) {
            null
        }

    fun list(dir: Uri): List<Entry> =
        foreground {
            val children =
                DocumentsContract.buildChildDocumentsUriUsingTree(
                    dir,
                    DocumentsContract.getDocumentId(dir),
                )
            query(children, parent = dir) ?: throw IOException("Cannot list $dir")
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
    ): Entry? =
        foreground {
            validatePath(rel)
            from ?: return null
            var node = stat(from) ?: return null
            for (name in rel) {
                if (!node.isDirectory) return null
                node = child(node.uri, name) ?: return null
            }
            node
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
        // Opened before waiting for the lock: the source stays readable even when its file is removed meanwhile.
        src.inputStream().use { input ->
            foreground {
                ioMutex.withLock {
                    val root = requireRoot()
                    validatePath(rel)
                    if (restrictedDir != null) {
                        validatePath(restrictedDir)
                        val restricted = mkdirsLocked(restrictedDir, root)
                        if (child(restricted, ".nomedia") == null) writeLocked(listOf(".nomedia"), restricted) {}
                    }
                    val uri = writeLocked(rel, root) { out -> input.copyTo(out) }
                    if (picture != null) FileUtil.recordSavedFile(relativePath(uri, root) ?: rel, uri, picture)
                    uri
                }
            }
        }

    /**
     * Writes a file at [rel] below [from]. It is written under a temporary name first and replaces an existing file
     * only once complete, so a failed write leaves the existing file as it was.
     */
    private fun writeLocked(
        rel: List<String>,
        from: Uri,
        writer: (OutputStream) -> Unit,
    ): Uri {
        require(rel.isNotEmpty())
        val dir = mkdirsLocked(rel.dropLast(1), from)
        val name = rel.last()
        val existing = child(dir, name)
        if (existing?.isDirectory == true) throw IOException("cannot replace a directory: ${existing.uri}")
        // Same extension as the final name, so providers do not append one for the MIME type.
        val pending = if (existing == null) name else ".pending-$name"
        val written =
            DocumentsContract.createDocument(resolver, dir, mimeOf(name), pending)
                ?: throw IOException("createFile failed: $pending in $dir")
        try {
            openOutput(written).use(writer)
        } catch (e: Exception) {
            try {
                delete(written)
            } catch (cleanupError: Exception) {
                e.addSuppressed(cleanupError)
            }
            throw e
        }
        if (existing == null) return written
        if (!delete(existing.uri)) {
            delete(written)
            throw IOException("delete existing file failed: ${existing.uri}")
        }
        return DocumentsContract.renameDocument(resolver, written, name)
            ?: throw IOException("Cannot rename $pending to $name in $dir")
    }

    fun openInput(uri: Uri): InputStream =
        foreground {
            resolver.openInputStream(uri)
                ?: throw FileNotFoundException(uri.toString())
        }

    fun displayName(uri: Uri): String =
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

    private fun openOutput(uri: Uri): OutputStream = resolver.openOutputStream(uri, "w") ?: throw FileNotFoundException(uri.toString())

    suspend fun rename(
        uri: Uri,
        name: String,
    ): Entry? = foreground { renameLocked(uri, name) }

    private suspend fun renameLocked(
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

    /** Path of the folder [uri] below the download root ([] for the root itself), or null if it is not inside it. */
    fun pathInRoot(uri: Uri): List<String>? {
        val root = mutableRoot.value ?: return null
        if (uri.authority != root.authority) return null
        if (DocumentsContract.getDocumentId(uri) == DocumentsContract.getDocumentId(root)) return emptyList()
        return relativePath(uri, root)
    }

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

    /** Scans the download folder again and returns when the scan has finished. */
    suspend fun refreshIndex() {
        ioMutex.withLock { publishRoot(validatedRoot(), refresh = true) }
        scanJob?.join()
    }

    /** Visits every file below the folder [treeUri] picked with `OpenDocumentTree`. */
    suspend fun walkTree(
        treeUri: Uri,
        visit: (path: List<String>, document: String, name: String) -> Unit,
    ) = foreground { walk(treeRoot(treeUri), visit = visit) }

    fun documentUri(
        base: Uri,
        document: String,
    ): Uri = DocumentsContract.buildDocumentUriUsingTree(base, document)

    /**
     * Visits every file below [base] (or its descendant [document]) with its path, document ID and name; hidden
     * entries are skipped. It queries only the columns a scan needs and builds no URIs, since folders hold thousands of
     * files.
     */
    private suspend fun walk(
        base: Uri,
        document: String = DocumentsContract.getDocumentId(base),
        prefix: List<String> = emptyList(),
        stats: ScanStats? = null,
        visit: (path: List<String>, document: String, name: String) -> Unit,
    ) {
        currentCoroutineContext().ensureActive()
        // A background scan pauses before each provider query and between batches of rows. The provider builds a
        // folder's whole listing inside the query call (paging arguments are ignored), so that part cannot pause;
        // reading the rows fetches them window by window, and the cursor simply stays open while paused.
        if (stats != null) stats.paused += yieldToForeground()
        val folders = ArrayList<Pair<String, String>>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(base, document)
        val queryStart = SystemClock.elapsedRealtime()
        val cursor = resolver.query(children, CHILD_PROJECTION, null, null, null) ?: throw IOException("Cannot list $document")
        val readStart = SystemClock.elapsedRealtime()
        var pausedReading = 0L
        var rows = 0
        cursor.use { c ->
            while (c.moveToNext()) {
                if (stats != null && ++rows % ROWS_PER_YIELD == 0) pausedReading += yieldToForeground()
                val name = c.getString(1) ?: continue
                if (name.startsWith('.')) continue
                if (c.getString(2) ==
                    Document.MIME_TYPE_DIR
                ) {
                    folders += c.getString(0) to name
                } else {
                    visit(prefix + name, c.getString(0), name)
                }
            }
        }
        if (stats != null) {
            stats.paused += pausedReading
            val read = SystemClock.elapsedRealtime() - readStart - pausedReading
            stats.folders += "${prefix.joinToString("/").ifEmpty { "/" }} ${readStart - queryStart}+$read ms"
        }
        // Subfolders follow in listing order: the index is published once at the end, so the order changes neither the
        // total time nor when results appear, and folder sizes are unknown before listing them.
        for ((id, name) in folders) walk(base, id, prefix + name, stats, visit)
    }

    /** Whether the download folder's provider can move documents (needed to organize files into folders). */
    fun supportsMove(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val root = mutableRoot.value ?: return false
        return try {
            resolver.query(root, arrayOf(Document.COLUMN_FLAGS), null, null, null)?.use {
                it.moveToFirst() && it.getInt(0) and Document.FLAG_SUPPORTS_MOVE != 0
            } == true
        } catch (_: Exception) {
            false
        }
    }

    /** Moves the root file [name] into the root folder [folder], creating it if needed. */
    @RequiresApi(Build.VERSION_CODES.N)
    suspend fun moveIntoFolder(
        name: String,
        document: String,
        folder: String,
    ) = foreground {
        ioMutex.withLock {
            val root = requireRoot()
            validatePath(listOf(name, folder))
            val target = mkdirsLocked(listOf(folder), root)
            val moved =
                DocumentsContract.moveDocument(resolver, documentUri(root, document), root, target)
                    ?: throw IOException("move failed: $name")
            FileUtil.renameSavedFile(listOf(name), listOf(folder, name), moved)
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
    val document: String,
    val picture: PictureName?,
)
