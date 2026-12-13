package com.perol.asdpl.pixivez.data.storage

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.forgetLegacyDownloadPath
import com.perol.asdpl.pixivez.data.legacyDownloadPath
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
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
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

/**
 * The download folder and everything saved into it. Documents are named by SAF URIs of a folder tree. The folder is
 * either picked with `OpenDocumentTree`, which grants it, or chosen in the app while direct file access is in effect
 * ([setLocalRoot]); such a local folder has no grant and stays valid only as long as direct file access does. With
 * direct file access in effect ([directAccess]), local storage documents are served by [FileBackend] instead of
 * [SafBackend].
 */
object Storage {
    private val PERMISSION_FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    private val context: Context get() = PxEZApp.instance
    private val resolver: ContentResolver get() = context.contentResolver
    private val ioMutex = Mutex()
    private val mutableRoot = MutableStateFlow<Uri?>(null)
    val root: StateFlow<Uri?> = mutableRoot.asStateFlow()

    @Volatile private var cachedDisplayPath: String? = null

    @Volatile private var scanJob: Job? = null

    /** Serves local storage documents while direct file access is in effect; null means everything goes through SAF. */
    @Volatile private var files: FileBackend? = null
    private val mutableDirectAccess = MutableStateFlow(DirectAccess.OFF)

    /** Whether direct file access is in effect, or why not when chosen. */
    internal val directAccess: StateFlow<DirectAccess> = mutableDirectAccess.asStateFlow()

    /** Whether this build can offer direct file access (it declares all-files access). */
    internal val directAccessAvailable: Boolean by lazy { AllFilesAccess.isDeclared(context) }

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

    /** The download folder of 2.3.0 and earlier when the user kept the default, on shared storage. */
    private const val LEGACY_DEFAULT_FOLDER = "PxEz"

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

    private fun backend(uri: Uri): StorageBackend = files?.takeIf { it.file(uri) != null } ?: SafBackend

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
            adoptLegacyFolderLocked()
            publishRoot(validatedRoot())
        }

    /** A missing grant (or, for a local folder, no direct file access) or unavailable document is an unset download folder. */
    suspend fun revalidate(): Uri? =
        ioMutex.withLock {
            val entry = validatedRoot()
            publishRoot(entry)
            entry?.uri
        }

    private fun validatedRoot(): Entry? {
        val folder = appSettings.storageRoot
        val entry = grantedEntry(folder) ?: folder?.let { localEntry(Uri.parse(it)) }
        if (entry == null && folder != null) {
            Timber.tag("Storage").w("download folder dropped, access or document missing: %s", folder)
            appSettings.saveStorageFolder(downloadRoot = true, uri = null)
        }
        return entry
    }

    private fun publishRoot(
        entry: Entry?,
        refresh: Boolean = false,
    ) {
        chooseBackend(entry?.uri)
        cachedDisplayPath = entry?.name
        mutableRoot.value = entry?.uri
        if (entry == null) {
            scanJob?.cancel()
            FileUtil.resetIndex(null)
        } else if (refresh || !FileUtil.hasIndexedRoot(entry.uri)) {
            startScan(entry.uri)
        }
    }

    /**
     * Applies the [directAccess] rule to [root]. Document IDs are the same with either backend, so switching keeps the
     * file index. A change is logged once; a revoked permission or an unmappable folder silently means SAF.
     */
    private fun chooseBackend(root: Uri?) {
        val chosen = appSettings.directFileAccess
        val permitted = chosen && directAccessAvailable && AllFilesAccess.isGranted(context)
        val backend =
            root?.takeIf { permitted }?.let { folder ->
                FileBackend(localVolumes(context)).takeIf { it.file(folder)?.isDirectory == true }
            }
        val state = directAccess(chosen, permitted, backend != null)
        files = backend
        if (mutableDirectAccess.value != state) {
            Timber.tag("Storage").i("storage backend: %s, direct file access %s", (backend ?: SafBackend).name, state)
            mutableDirectAccess.value = state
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
            var legacyLog: Uri? = null
            val stats = ScanStats()
            val backend = backend(root)
            walk(backend, root, stats = stats) { rel, document, name ->
                if (rel.size == 1 && name == LEGACY_DOWNLOAD_LOG) legacyLog = documentUri(root, document ?: childDocument(root, name))
                if (isSavedPicture(name)) saved += SavedFile(rel, document, parser.parse(name))
            }
            FileUtil.publishScan(generation, saved, legacyLog?.let { backend.stat(it) })
            Timber.tag("Storage").i(
                "download folder scan (%s): %d files, %d ms total, %d ms paused, list+read per folder: %s",
                backend.name,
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
                SafBackend.stat(treeRoot(treeUri))?.takeIf { it.isDirectory }
                    ?: throw IOException("Selected storage folder is unavailable")
            grantLocked(treeUri, downloadRoot = true)
            appSettings.forgetLegacyDownloadPath()
            Timber.tag("Storage").i("download folder set: %s", entry.uri)
            publishRoot(entry, refresh = mutableRoot.value != entry.uri)
        }

    /** Where the download folder picker opens: the current folder, else the folder 2.3.0 and earlier saved into. */
    fun pickerStart(): Uri? =
        mutableRoot.value
            ?: legacyFolder()
                ?.let { localDocumentId(it, localVolumes(context)) }
                ?.let { DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, it) }

    /** Whether the download folder is chosen in the app instead of the system picker: direct file access is chosen and permitted. */
    fun canChooseLocally(): Boolean = appSettings.directFileAccess && localAccessPermitted()

    /** Where the in-app folder chooser opens: the current folder, the folder 2.3.0 and earlier saved into, else shared storage. */
    fun localPickerStart(): File? =
        mutableRoot.value?.let { files?.file(it) }
            ?: legacyFolder()?.takeIf { it.isDirectory }
            ?: localVolumes(context)[PRIMARY_ROOT]

    /** Sets the download folder to the local [folder] chosen in the app; it stays valid while direct file access does. */
    suspend fun setLocalRoot(folder: File) =
        ioMutex.withLock {
            val treeUri = localTreeUri(folder) ?: throw IOException("Not on local storage: $folder")
            val entry = localEntry(treeUri) ?: throw IOException("Selected storage folder is unavailable")
            saveFolderLocked(treeUri, downloadRoot = true)
            appSettings.forgetLegacyDownloadPath()
            Timber.tag("Storage").i("local download folder set: %s", folder)
            publishRoot(entry, refresh = mutableRoot.value != entry.uri)
        }

    /** Whether the download folder was granted through the system picker, so it stays valid without direct file access. */
    fun rootIsGranted(): Boolean {
        val folder = appSettings.storageRoot ?: return false
        return resolver.persistedUriPermissions.any { it.uri.toString() == folder && it.isReadPermission && it.isWritePermission }
    }

    private fun localAccessPermitted() = directAccessAvailable && AllFilesAccess.isGranted(context)

    private fun localTreeUri(folder: File): Uri? =
        localDocumentId(folder, localVolumes(context))?.let { DocumentsContract.buildTreeDocumentUri(EXTERNAL_STORAGE_AUTHORITY, it) }

    /** The root entry of the local folder [treeUri], while direct file access is chosen and permitted. */
    private fun localEntry(treeUri: Uri): Entry? {
        if (!canChooseLocally() || treeUri.authority != EXTERNAL_STORAGE_AUTHORITY) return null
        return try {
            FileBackend(localVolumes(context)).stat(treeRoot(treeUri))?.takeIf { it.isDirectory }
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    /** The folder 2.3.0 and earlier saved into: the path the user set there, else the default when it exists. */
    private fun legacyFolder(): File? =
        appSettings.legacyDownloadPath?.let { path ->
            // Resolves links such as /sdcard to the volume path.
            File(path).let { runCatching { it.canonicalFile }.getOrDefault(it) }
        } ?: localVolumes(context)[PRIMARY_ROOT]?.let { File(it, LEGACY_DEFAULT_FOLDER) }?.takeIf { it.isDirectory }

    /**
     * 2.3.0 and earlier saved into a file path with all-files access. While that access is still granted and no folder
     * has been chosen since, the old folder stays the download folder, with direct file access.
     */
    private fun adoptLegacyFolderLocked() {
        if (appSettings.storageRoot != null || !localAccessPermitted()) return
        val folder = legacyFolder()?.takeIf { it.isDirectory } ?: return
        val treeUri = localTreeUri(folder) ?: return
        appSettings.directFileAccess = true
        appSettings.saveStorageFolder(downloadRoot = true, uri = treeUri.toString())
        appSettings.forgetLegacyDownloadPath()
        Timber.tag("Storage").i("download folder of 2.3.0 kept with direct file access: %s", folder)
    }

    /** The local file of [uri] while direct file access serves it, for loading and sharing it as a file. */
    fun localFile(uri: Uri): File? = files?.file(uri)

    /** A URI other apps can open [uri] with: a file served by direct file access may have no SAF grant to pass on. */
    fun shareableUri(uri: Uri): Uri =
        localFile(uri)?.let { file ->
            try {
                FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            } catch (_: IllegalArgumentException) {
                null
            }
        } ?: uri

    suspend fun setImageManagerDirectory(treeUri: Uri) =
        ioMutex.withLock {
            grantLocked(treeUri, downloadRoot = false)
        }

    private fun grantLocked(
        treeUri: Uri,
        downloadRoot: Boolean,
    ) {
        resolver.takePersistableUriPermission(treeUri, PERMISSION_FLAGS)
        saveFolderLocked(treeUri, downloadRoot)
    }

    /** Saves the folder setting and releases the grant of the folder it replaces, unless still in use. */
    private fun saveFolderLocked(
        treeUri: Uri,
        downloadRoot: Boolean,
    ) {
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
            // Checked through the provider in both modes: the grant is what keeps the folder chosen.
            if (permission?.isReadPermission == true && permission.isWritePermission) {
                try {
                    SafBackend.stat(treeRoot(uri))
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

    fun stat(uri: Uri): Entry? = foreground { backend(uri).stat(uri) }

    fun list(dir: Uri): List<Entry> = foreground { backend(dir).list(dir) }

    fun find(
        rel: List<String>,
        from: Uri? = mutableRoot.value,
    ): Entry? =
        foreground {
            validatePath(rel)
            from ?: return null
            val backend = backend(from)
            var node = backend.stat(from) ?: return null
            for (name in rel) {
                if (!node.isDirectory) return null
                node = backend.child(node.uri, name) ?: return null
            }
            node
        }

    private fun requireRoot(): Uri = mutableRoot.value ?: throw IOException("No storage directory selected")

    private fun validatePath(rel: List<String>) {
        require(isSafeStoragePath(rel)) {
            "Invalid storage path: $rel"
        }
    }

    private fun StorageBackend.mkdirsLocked(
        rel: List<String>,
        from: Uri,
    ): Uri =
        rel.fold(from) { dir, name ->
            val existing = child(dir, name)
            when {
                existing?.isDirectory == true -> existing.uri
                existing != null -> throw IOException("not a directory: ${existing.uri}")
                else -> createDirectory(dir, name)
            }
        }

    /** Avatars and upgraded ugoira archives explicitly replace their previous versions. */
    internal suspend fun copyIn(
        src: File,
        rel: List<String>,
        picture: PictureName? = null,
        restrictedDir: List<String>? = null,
    ): Uri = requireNotNull(copyInLocked(src, rel, picture, restrictedDir, ExistingFile.Replace))

    /** A staged transfer may have been copied just before process death, before history was flushed. */
    internal suspend fun copyInIfAbsent(
        src: File,
        rel: List<String>,
        picture: PictureName?,
        restrictedDir: List<String>?,
        staged: Boolean = false,
    ): Uri? = copyInLocked(src, rel, picture, restrictedDir, if (staged) ExistingFile.Verify else ExistingFile.Skip)

    internal enum class ExistingFile { Replace, Skip, Verify }

    private suspend fun copyInLocked(
        src: File,
        rel: List<String>,
        picture: PictureName?,
        restrictedDir: List<String>?,
        existingFile: ExistingFile,
    ): Uri? =
        // Opened before waiting for the lock: the source stays readable even when its file is removed meanwhile.
        src.inputStream().use { input ->
            foreground {
                ioMutex.withLock {
                    val root = requireRoot()
                    val backend = backend(root)
                    validatePath(rel)
                    if (restrictedDir != null) {
                        validatePath(restrictedDir)
                        val restricted = backend.mkdirsLocked(restrictedDir, root)
                        backend.writeLocked(listOf(".nomedia"), restricted, ExistingFile.Skip, ByteArray(0).inputStream())
                    }
                    val uri = backend.writeLocked(rel, root, existingFile, input) ?: return@withLock null
                    backend.mediaChanged(uri)
                    if (picture != null) FileUtil.recordSavedFile(relativePath(uri, root) ?: rel, uri, picture)
                    uri
                }
            }
        }

    /** Only replace an existing file once the temporary copy has been written successfully. */
    internal fun StorageBackend.writeLocked(
        rel: List<String>,
        from: Uri,
        existingFile: ExistingFile,
        source: InputStream,
    ): Uri? {
        require(rel.isNotEmpty())
        val dir = mkdirsLocked(rel.dropLast(1), from)
        val name = rel.last()
        val existing = child(dir, name)
        if (existing?.isDirectory == true) throw IOException("cannot replace a directory: ${existing.uri}")
        if (existing != null) {
            when (existingFile) {
                ExistingFile.Skip -> return null
                ExistingFile.Verify -> {
                    val matches = openInput(existing.uri).use { sameBytes(source, it) }
                    return existing.uri.takeIf { matches }
                }
                ExistingFile.Replace -> Unit
            }
        }
        // Same extension as the final name, so providers do not append one for the MIME type.
        val pending = if (existing == null) name else ".pending-$name"
        // Left by a write the process did not live to finish.
        if (existing != null) child(dir, pending)?.let { delete(it.uri) }
        val written = createFile(dir, pending)
        try {
            openOutput(written).use { source.copyTo(it) }
        } catch (e: Exception) {
            try {
                delete(written)
            } catch (cleanupError: Exception) {
                e.addSuppressed(cleanupError)
            }
            throw e
        }
        return if (existing == null) written else replace(written, existing.uri, name)
    }

    private fun sameBytes(
        source: InputStream,
        existing: InputStream,
    ): Boolean {
        val other = DataInputStream(existing)
        val a = ByteArray(DEFAULT_BUFFER_SIZE)
        val b = ByteArray(a.size)
        while (true) {
            val count = source.read(a)
            if (count < 0) return other.read() == -1
            try {
                other.readFully(b, 0, count)
            } catch (_: java.io.EOFException) {
                return false
            }
            if (!a.contentEquals(b)) return false
        }
    }

    fun openInput(uri: Uri): InputStream = foreground { backend(uri).openInput(uri) }

    fun displayName(uri: Uri): String =
        localFile(uri)?.name ?: resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment ?: "file"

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
            val backend = backend(uri)
            val renamed = backend.rename(uri, name) ?: return@withLock null
            val entry = backend.stat(renamed) ?: throw IOException("Cannot read renamed document $renamed")
            backend.mediaChanged(uri, renamed)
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
        return relativeDocumentPath(DocumentsContract.getDocumentId(root), DocumentsContract.getDocumentId(uri))
    }

    /** What turns a path below the download folder [root] into a document ID, or null when the provider's IDs are opaque. */
    internal fun indexDocumentPrefix(root: Uri): String? =
        if (root.authority == EXTERNAL_STORAGE_AUTHORITY) documentPrefix(DocumentsContract.getDocumentId(root)) else null

    private fun childDocument(
        base: Uri,
        path: String,
    ) = childDocumentId(DocumentsContract.getDocumentId(base), path)

    /** Scans the download folder again and returns when the scan has finished. */
    suspend fun refreshIndex() {
        ioMutex.withLock { publishRoot(validatedRoot(), refresh = true) }
        scanJob?.join()
    }

    /** Visits every file below the folder [treeUri] picked with `OpenDocumentTree`. */
    suspend fun walkTree(
        treeUri: Uri,
        visit: (path: List<String>, document: String, name: String) -> Unit,
    ) = foreground {
        val base = treeRoot(treeUri)
        walk(backend(base), base) { path, document, name -> visit(path, document ?: childDocument(base, path.joinToString("/")), name) }
    }

    fun documentUri(
        base: Uri,
        document: String,
    ): Uri = DocumentsContract.buildDocumentUriUsingTree(base, document)

    /**
     * Visits every file below [base] (or its descendant [document]) with its path, document ID (null when derivable, see
     * [StorageBackend.scanFolder]) and name; hidden entries are skipped. A background scan ([stats] set) pauses for
     * foreground work before each folder and between batches of entries.
     */
    private suspend fun walk(
        backend: StorageBackend,
        base: Uri,
        document: String = DocumentsContract.getDocumentId(base),
        prefix: List<String> = emptyList(),
        stats: ScanStats? = null,
        visit: (path: List<String>, document: String?, name: String) -> Unit,
    ) {
        currentCoroutineContext().ensureActive()
        if (stats != null) stats.paused += yieldToForeground()
        val pause: suspend () -> Long = if (stats != null) ({ yieldToForeground() }) else ({ 0L })
        val scan = backend.scanFolder(base, document, pause) { name, id -> visit(prefix + name, id, name) }
        if (stats != null) {
            stats.paused += scan.pausedMillis
            stats.folders += "${prefix.joinToString("/").ifEmpty { "/" }} ${scan.listMillis}+${scan.readMillis} ms"
        }
        // Subfolders follow in listing order: the index is published once at the end, so the order changes neither the
        // total time nor when results appear, and folder sizes are unknown before listing them.
        for ((id, name) in scan.subfolders) walk(backend, base, id, prefix + name, stats, visit)
    }

    /** Whether the download folder's provider can move documents (needed to organize files into folders). */
    fun supportsMove(): Boolean {
        val root = mutableRoot.value ?: return false
        return backend(root).canMove(root)
    }

    /**
     * Moves the root file [name] into the root folder [folder], creating it if needed. A file the file system refuses
     * to rename is moved through the provider instead.
     */
    @RequiresApi(Build.VERSION_CODES.N)
    suspend fun moveIntoFolder(
        name: String,
        document: String,
        folder: String,
    ) = foreground {
        ioMutex.withLock {
            val root = requireRoot()
            val backend = backend(root)
            validatePath(listOf(name, folder))
            val target = backend.mkdirsLocked(listOf(folder), root)
            val source = documentUri(root, document)
            val moved =
                backend.move(source, root, target)
                    ?: SafBackend.takeIf { backend !== it }?.move(source, root, target)
                    ?: throw IOException("move failed: $name")
            backend.mediaChanged(source, moved)
            FileUtil.renameSavedFile(listOf(name), listOf(folder, name), moved)
        }
    }
}

/** A file a scan found: path below the scanned folder, document ID (null when derivable) and parsed name. */
internal data class SavedFile(
    val path: List<String>,
    val document: String?,
    val picture: PictureName?,
)
