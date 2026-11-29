package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.data.storage.SavedFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Arrays

/** A saved file: its path below the download root, its document ID and the work it shows, if parsed. */
internal data class IndexRecord(
    val path: String,
    val document: String,
    val picture: PictureName?,
)

/**
 * Saved files under the current download root, kept in memory only: files get moved off the device, so paths written
 * to disk would go stale. A background scan fills it after every start; until it is [ready], callers fall back to the
 * exact save path. Download state comes from [DownloadHistory], not from this index.
 *
 * Reads take no lock: they see an immutable [IndexSnapshot] published through a volatile field. Writers (the app's own
 * saves, renames and moves) serialize on a lock and publish a new snapshot. A change goes into the snapshot's small
 * overlay instead of rebuilding the sorted file table, which would copy every file per save; the overlay is folded into
 * a new table once it holds [OVERLAY_LIMIT] paths.
 */
internal class DownloadIndex {
    @Volatile private var snapshot = IndexSnapshot(null, null, ready = false, FileTable.EMPTY, emptyMap())

    private val lock = Any()
    private var generation = 0

    /** Changes the app made while a scan runs, replayed onto the scan result so none is lost. */
    private var journal: MutableList<(IndexSnapshot) -> IndexSnapshot>? = null

    private val _version = MutableStateFlow(0L)

    /** Changes with every reset, published scan and change, so views of the files can follow them. */
    val version: StateFlow<Long> = _version.asStateFlow()

    val ready: Boolean get() = snapshot.ready

    fun hasRoot(root: String): Boolean = snapshot.root == root

    fun document(path: String): String? = snapshot.document(path)

    /** A still image saved for [pid]; [part] null is a single-page name without a page number. */
    fun document(
        pid: Int,
        part: Int?,
    ): String? = snapshot.document(pid, part)

    /** An ugoira ZIP or GIF saved for [pid], by [extension] (`zip` or `gif`); it is the whole work, like a page. */
    fun archive(
        pid: Int,
        extension: String,
    ): String? = snapshot.let { state -> state.archivePath(pid, extension)?.let(state::document) }

    /** The path below the root of [archive]. */
    fun archivePath(
        pid: Int,
        extension: String,
    ): String? = snapshot.archivePath(pid, extension)

    /** Folders holding `<pid>_ugoira<n>` frame files, which old versions saved one by one. */
    fun ugoiraFrameFolders(pid: Int): Set<String> = snapshot.ugoiraFrameFolders(pid)

    /** Files directly in the root, for organizing them into folders. */
    fun rootFiles(): List<IndexRecord> = snapshot.records("", directOnly = true)

    /** Files at or below [folder] ("" for the root), or null until a scan has been published. */
    fun filesIn(folder: String): List<IndexRecord>? = snapshot.takeIf { it.ready }?.records(folder, directOnly = false)

    /**
     * Starts over for [root] (null: no download folder) and returns the generation a scan must publish with. With a
     * [documentPrefix], document IDs are that prefix plus the path (local storage), and only IDs that differ are kept.
     */
    fun reset(
        root: String?,
        documentPrefix: String? = null,
    ): Int =
        synchronized(lock) {
            snapshot = IndexSnapshot(root, documentPrefix, ready = false, FileTable.EMPTY, emptyMap())
            journal = if (root == null) null else mutableListOf()
            _version.value++
            ++generation
        }

    /** Replaces the contents with [scanned] unless another reset happened since [scanGeneration]. */
    fun publish(
        scanGeneration: Int,
        scanned: List<SavedFile>,
    ): Boolean {
        // Sorting thousands of files happens outside the lock, so saves meanwhile do not wait for it.
        val prefix = snapshot.prefix
        val table =
            FileTable.build(
                scanned.map { file ->
                    val folder = file.path.subList(0, file.path.size - 1).joinToString("/")
                    val name = file.path.last()
                    val document = file.document?.let { storedDocument(prefix, joinPath(folder, name), it) }
                    TableFile(folder, name, document, file.picture)
                },
            )
        return synchronized(lock) {
            if (scanGeneration != generation) return false
            val current = snapshot
            var rebuilt = IndexSnapshot(current.root, current.prefix, ready = true, table, emptyMap())
            journal?.forEach { rebuilt = it(rebuilt) }
            journal = null
            snapshot = rebuilt.compacted()
            _version.value++
            true
        }
    }

    fun record(
        path: String,
        document: String,
        picture: PictureName?,
    ) = change { it.withFile(path, document, picture ?: it.file(path)?.picture) }

    fun rename(
        oldDocument: String,
        name: String,
        newDocument: String,
    ) = change { state ->
        val oldPath = state.pathOf(oldDocument) ?: return@change state
        state.moved(oldPath, joinPath(oldPath.substringBeforeLast('/', ""), name), newDocument)
    }

    fun move(
        oldPath: String,
        newPath: String,
        newDocument: String,
    ) = change { it.moved(oldPath, newPath, newDocument) }

    private fun change(apply: (IndexSnapshot) -> IndexSnapshot) =
        synchronized(lock) {
            snapshot = apply(snapshot).compacted()
            journal?.add(apply)
            _version.value++
        }

    internal companion object {
        /** Overlay size at which changes are folded into a new file table. */
        const val OVERLAY_LIMIT = 512
    }
}

private fun joinPath(
    folder: String,
    name: String,
) = if (folder.isEmpty()) name else "$folder/$name"

/** [document], or null when it is just [prefix] plus [path]. */
private fun storedDocument(
    prefix: String?,
    path: String,
    document: String?,
): String? {
    if (document == null || prefix == null) return document
    val derived = document.length == prefix.length + path.length && document.startsWith(prefix) && document.endsWith(path)
    return document.takeUnless { derived }
}

/** A file as the overlay keeps it; [document] is null when derivable from the path, [key] is its lookup key or -1. */
private class OverlayFile(
    val document: String?,
    val picture: PictureName?,
    val key: Long,
)

/** One state of the index: a sorted file table plus the paths changed since it was built (null: removed). */
private class IndexSnapshot(
    val root: String?,
    val prefix: String?,
    val ready: Boolean,
    val table: FileTable,
    val overlay: Map<String, OverlayFile?>,
) {
    private fun resolve(
        path: String,
        stored: String?,
    ) = stored ?: prefix?.plus(path)

    fun file(path: String): OverlayFile? {
        if (overlay.containsKey(path)) return overlay[path]
        val index = table.indexOf(path)
        if (index < 0) return null
        val name = table.names[index]
        val picture = table.picture(index)
        return OverlayFile(table.documents?.get(index), picture, lookupKey(name, picture))
    }

    fun document(path: String): String? {
        if (overlay.containsKey(path)) return overlay[path]?.let { resolve(path, it.document) }
        val index = table.indexOf(path)
        return if (index < 0) null else resolve(path, table.documents?.get(index))
    }

    fun document(
        pid: Int,
        part: Int?,
    ): String? = latestPath(lookupKey(pid, pageSlot(part)))?.let(::document)

    fun archivePath(
        pid: Int,
        extension: String,
    ): String? = archiveSlot(extension)?.let { latestPath(lookupKey(pid, it)) }

    fun ugoiraFrameFolders(pid: Int): Set<String> {
        val key = lookupKey(pid, FRAME_SLOT)
        val folders = HashSet<String>()
        for ((path, file) in overlay) if (file != null && file.key == key) folders += path.substringBeforeLast('/', "")
        table.forEachWithKey(key) { index -> if (!overlay.containsKey(table.path(index))) folders += table.folderOf(index) }
        return folders
    }

    /** The path of the file with lookup key [key] saved last: the latest change wins over the table. */
    private fun latestPath(key: Long): String? {
        var latest: String? = null
        for ((path, file) in overlay) if (file != null && file.key == key) latest = path
        if (latest != null) return latest
        return table.lastWithKey(key) { index -> table.path(index).takeUnless(overlay::containsKey) }
    }

    fun records(
        folder: String,
        directOnly: Boolean,
    ): List<IndexRecord> {
        val result = ArrayList<IndexRecord>()
        for (range in table.ranges(folder, directOnly)) {
            for (index in range) {
                val path = table.path(index)
                if (overlay.containsKey(path)) continue
                resolve(path, table.documents?.get(index))?.let { result += IndexRecord(path, it, table.picture(index)) }
            }
        }
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        for ((path, file) in overlay) {
            if (file == null || !path.startsWith(prefix) || (directOnly && path.indexOf('/', prefix.length) >= 0)) continue
            resolve(path, file.document)?.let { result += IndexRecord(path, it, file.picture) }
        }
        return result
    }

    fun pathOf(document: String): String? {
        var latest: String? = null
        for ((path, file) in overlay) if (file != null && resolve(path, file.document) == document) latest = path
        if (latest != null) return latest
        for (index in 0 until table.size) {
            val path = table.path(index)
            if (!overlay.containsKey(path) && resolve(path, table.documents?.get(index)) == document) return path
        }
        return null
    }

    fun withFile(
        path: String,
        document: String,
        picture: PictureName?,
    ) = withChanges(path to OverlayFile(storedDocument(prefix, path, document), picture, lookupKey(path.substringAfterLast('/'), picture)))

    fun moved(
        oldPath: String,
        newPath: String,
        newDocument: String,
    ): IndexSnapshot {
        val old = file(oldPath) ?: return this
        val moved =
            OverlayFile(storedDocument(prefix, newPath, newDocument), old.picture, lookupKey(newPath.substringAfterLast('/'), old.picture))
        return withChanges(oldPath to null, newPath to moved)
    }

    private fun withChanges(vararg changes: Pair<String, OverlayFile?>): IndexSnapshot {
        val changed = LinkedHashMap(overlay)
        for ((path, file) in changes) {
            // Re-inserting keeps the map in change order, which lookups rely on for "latest wins".
            changed.remove(path)
            changed[path] = file
        }
        return IndexSnapshot(root, prefix, ready, table, changed)
    }

    /** This snapshot with the overlay folded into the table once it is large. */
    fun compacted(): IndexSnapshot {
        if (overlay.size < DownloadIndex.OVERLAY_LIMIT) return this
        val files = ArrayList<TableFile>(table.size + overlay.size)
        for (index in 0 until table.size) {
            val path = table.path(index)
            if (!overlay.containsKey(path)) {
                files += TableFile(table.folderOf(index), table.names[index], table.documents?.get(index), table.picture(index))
            }
        }
        for ((path, file) in overlay) {
            if (file !=
                null
            ) {
                files += TableFile(path.substringBeforeLast('/', ""), path.substringAfterLast('/'), file.document, file.picture)
            }
        }
        return IndexSnapshot(root, prefix, ready, FileTable.build(files), emptyMap())
    }
}

private class TableFile(
    val folder: String,
    val name: String,
    val document: String?,
    val picture: PictureName?,
)

/**
 * Files sorted by folder, then name, in parallel arrays: [folders] is the sorted folder table and the files of folder
 * `f` are `folderStarts[f] until folderStarts[f + 1]`. [documents] is null when every ID is derivable. [keys] holds
 * `(lookup key shl FILE_BITS) or file index`, sorted, so a work's page, saved ugoira or old frames are found by binary
 * search.
 */
private class FileTable(
    val folders: Array<String>,
    val folderStarts: IntArray,
    val names: Array<String>,
    val documents: Array<String?>?,
    private val pictures: LongArray,
    private val keys: LongArray,
) {
    val size get() = names.size

    fun picture(index: Int): PictureName? = decodePicture(pictures[index])

    fun folderIndex(index: Int): Int {
        val found = Arrays.binarySearch(folderStarts, 0, folders.size, index)
        return if (found >= 0) found else -found - 2
    }

    fun folderOf(index: Int) = folders[folderIndex(index)]

    fun path(index: Int) = joinPath(folderOf(index), names[index])

    fun indexOf(path: String): Int {
        val slash = path.lastIndexOf('/')
        val folder = Arrays.binarySearch(folders, if (slash < 0) "" else path.substring(0, slash))
        if (folder < 0) return -1
        val name = if (slash < 0) path else path.substring(slash + 1)
        val found = Arrays.binarySearch(names, folderStarts[folder], folderStarts[folder + 1], name)
        return if (found >= 0) found else -1
    }

    /** File index ranges at [folder] and, unless [directOnly], below it. */
    fun ranges(
        folder: String,
        directOnly: Boolean,
    ): List<IntRange> {
        if (folder.isEmpty() && !directOnly) return listOf(0 until size)
        val ranges = ArrayList<IntRange>(2)
        val own = Arrays.binarySearch(folders, folder)
        if (own >= 0) ranges += folderStarts[own] until folderStarts[own + 1]
        if (!directOnly && folder.isNotEmpty()) {
            // Folders below "a" sort contiguously from "a/" up to "a0", '0' being the character after '/'.
            val from = insertionPoint(folders, "$folder/")
            val to = insertionPoint(folders, "${folder}0")
            if (from < to) ranges += folderStarts[from] until folderStarts[to]
        }
        return ranges
    }

    /** Calls [visit] with every file with lookup key [key]. */
    inline fun forEachWithKey(
        key: Long,
        visit: (Int) -> Unit,
    ) {
        var index = insertionPoint(keys, key shl FILE_BITS)
        while (index < keys.size && keys[index] ushr FILE_BITS == key) visit((keys[index++] and FILE_MASK).toInt())
    }

    /** The first non-null [pick] over files with lookup key [key], from the last in table order. */
    inline fun <T> lastWithKey(
        key: Long,
        pick: (Int) -> T?,
    ): T? {
        var index = insertionPoint(keys, (key + 1) shl FILE_BITS) - 1
        while (index >= 0 && keys[index] ushr FILE_BITS == key) {
            pick((keys[index] and FILE_MASK).toInt())?.let { return it }
            index--
        }
        return null
    }

    companion object {
        val EMPTY = build(emptyList())

        fun build(files: List<TableFile>): FileTable {
            val sorted = files.sortedWith(compareBy<TableFile> { it.folder }.thenBy { it.name })
            val folders = ArrayList<String>()
            val starts = ArrayList<Int>()
            val names = arrayOfNulls<String>(sorted.size)
            val pictures = LongArray(sorted.size)
            var documents: Array<String?>? = null
            val keys = LongArray(sorted.size)
            var keyCount = 0
            sorted.forEachIndexed { index, file ->
                if (folders.isEmpty() || folders.last() != file.folder) {
                    folders += file.folder
                    starts += index
                }
                names[index] = file.name
                pictures[index] = encodePicture(file.picture)
                if (file.document != null) {
                    if (documents == null) documents = arrayOfNulls(sorted.size)
                    documents[index] = file.document
                }
                val key = lookupKey(file.name, file.picture)
                if (key >= 0 && index <= FILE_MASK) keys[keyCount++] = (key shl FILE_BITS) or index.toLong()
            }
            starts += sorted.size
            val sortedKeys = keys.copyOf(keyCount).also { it.sort() }
            @Suppress("UNCHECKED_CAST")
            return FileTable(folders.toTypedArray(), starts.toIntArray(), names as Array<String>, documents, pictures, sortedKeys)
        }
    }
}

/** Bits of a file index in a [FileTable] key: files past 4M are found by path only. */
private const val FILE_BITS = 22
private const val FILE_MASK = (1L shl FILE_BITS) - 1

/**
 * Lookup keys: work ID, then a 10-bit slot saying what the file is to the work. Slots 0..1000 are pages (page + 1, 0 for
 * a name without a page; pages stay below 1000), then a saved ugoira ZIP, a saved ugoira GIF, and a frame of an old
 * one-by-one ugoira folder. A file has at most one key.
 */
private fun lookupKey(
    pid: Int,
    slot: Int,
): Long = (pid.toLong() shl 10) or slot.toLong()

private fun pageSlot(part: Int?) = (part ?: -1) + 1

private const val ZIP_SLOT = 1021
private const val GIF_SLOT = 1022
private const val FRAME_SLOT = 1023

private fun archiveSlot(extension: String) =
    when {
        extension.equals("zip", ignoreCase = true) -> ZIP_SLOT
        extension.equals("gif", ignoreCase = true) -> GIF_SLOT
        else -> null
    }

/**
 * The lookup key of [name]: a still image of a work by page, an ugoira ZIP or GIF whose name the save format or pixiv's
 * form recognised, or an old `<pid>_ugoira<n>` frame by the ID in its name; -1 for anything else.
 */
private fun lookupKey(
    name: String,
    picture: PictureName?,
): Long {
    if (isUgoiraFrame(name)) {
        return name
            .substringBefore("_ugoira")
            .toIntOrNull()
            ?.takeIf { it > 0 }
            ?.let { lookupKey(it, FRAME_SLOT) }
            ?: -1
    }
    picture ?: return -1
    if (isStillImage(name)) return lookupKey(picture.pid, pageSlot(picture.part))
    if (picture.guessed) return -1
    return archiveSlot(name.substringAfterLast('.', ""))?.let { lookupKey(picture.pid, it) } ?: -1
}

private const val NO_PICTURE = 0L
private const val GUESSED_BIT = 1L shl 31

private fun encodePicture(picture: PictureName?): Long {
    picture ?: return NO_PICTURE
    return (picture.pid.toLong() shl 32) or (if (picture.guessed) GUESSED_BIT else 0) or ((picture.part ?: -1) + 1).toLong()
}

private fun decodePicture(code: Long): PictureName? {
    if (code == NO_PICTURE) return null
    val part = (code and 0x7fffffff).toInt() - 1
    return PictureName((code ushr 32).toInt(), part.takeIf { it >= 0 }, guessed = code and GUESSED_BIT != 0L)
}

private fun <T : Comparable<T>> insertionPoint(
    sorted: Array<T>,
    key: T,
): Int = Arrays.binarySearch(sorted, key).let { if (it >= 0) it else -it - 1 }

private fun insertionPoint(
    sorted: LongArray,
    key: Long,
): Int = Arrays.binarySearch(sorted, key).let { if (it >= 0) it else -it - 1 }

// Plain string checks: scans run these for every file, and regex matchers are costly on Android.
private fun isStillImage(name: String): Boolean {
    val extension = name.length - name.lastIndexOf('.') - 1
    if (extension != 3 && extension != 4) return false
    return name.endsWith(".jpg", ignoreCase = true) ||
        name.endsWith(".png", ignoreCase = true) ||
        name.endsWith(".jpeg", ignoreCase = true)
}

/** `…_ugoira<n>.<ext>`: an ugoira frame, which is not a page of the work. */
private fun isUgoiraFrame(name: String): Boolean {
    var index = name.lastIndexOf('.')
    if (index < 0) return false
    val digitsEnd = index
    while (index > 0 && name[index - 1] in '0'..'9') index--
    return index < digitsEnd && name.startsWith("_ugoira", index - 7)
}
