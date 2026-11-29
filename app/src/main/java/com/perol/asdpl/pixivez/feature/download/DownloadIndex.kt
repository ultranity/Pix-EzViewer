package com.perol.asdpl.pixivez.feature.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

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
 */
internal class DownloadIndex {
    private val lock = Any()
    private var state = IndexState(null, ready = false)
    private var generation = 0

    /** Changes the app made while a scan runs, replayed onto the scan result so none is lost. */
    private var journal: MutableList<(IndexState) -> Unit>? = null

    private val _version = MutableStateFlow(0L)

    /** Changes with every reset, published scan and change, so views of the files can follow them. */
    val version: StateFlow<Long> = _version.asStateFlow()

    val ready: Boolean get() = synchronized(lock) { state.ready }

    fun hasRoot(root: String): Boolean = synchronized(lock) { state.root == root }

    fun document(path: String): String? = synchronized(lock) { state.targets[path]?.document }

    /** A still image saved for [pid]; [part] null is a single-page name without a page number. */
    fun document(
        pid: Int,
        part: Int?,
    ): String? =
        synchronized(lock) {
            state.pictures[pictureKey(pid, part)]?.lastOrNull()?.let { state.targets[it]?.document }
        }

    /** An ugoira ZIP or GIF saved for [pid], by [extension] (`zip` or `gif`); it is the whole work, like a page. */
    fun archive(
        pid: Int,
        extension: String,
    ): String? = synchronized(lock) { archivePath(pid, extension)?.let { state.targets[it]?.document } }

    /** The path below the root of [archive]. */
    fun archivePath(
        pid: Int,
        extension: String,
    ): String? = synchronized(lock) { state.archives[pid]?.lastOrNull { it.endsWith(".$extension", ignoreCase = true) } }

    /** Folders holding `<pid>_ugoira<n>` frame files, which old versions saved one by one. */
    fun ugoiraFrameFolders(pid: Int): Set<String> =
        synchronized(lock) { state.ugoiraFrames[pid]?.mapTo(mutableSetOf()) { it.substringBeforeLast('/', "") }.orEmpty() }

    /** Files directly in the root, for organizing them into folders. */
    fun rootFiles(): List<IndexRecord> = synchronized(lock) { state.targets.values.filter { '/' !in it.path } }

    /** Files at or below [folder] ("" for the root), or null until a scan has been published. */
    fun filesIn(folder: String): List<IndexRecord>? =
        synchronized(lock) {
            if (!state.ready) return null
            val prefix = if (folder.isEmpty()) "" else "$folder/"
            state.targets.values.filter { it.path.startsWith(prefix) }
        }

    /** Starts over for [root] (null: no download folder) and returns the generation a scan must publish with. */
    fun reset(root: String?): Int =
        synchronized(lock) {
            state = IndexState(root, ready = false)
            journal = if (root == null) null else mutableListOf()
            _version.value++
            ++generation
        }

    /** Replaces the contents with [scanned] unless another reset happened since [scanGeneration]. */
    fun publish(
        scanGeneration: Int,
        scanned: List<IndexRecord>,
    ): Boolean =
        synchronized(lock) {
            if (scanGeneration != generation) return false
            val rebuilt = IndexState(state.root, ready = true)
            for (record in scanned) rebuilt.applyChange(null, record)
            journal?.forEach { it(rebuilt) }
            journal = null
            state = rebuilt
            _version.value++
            true
        }

    fun record(
        path: String,
        document: String,
        picture: PictureName?,
    ) = change { it.applyChange(null, IndexRecord(path, document, picture ?: it.targets[path]?.picture)) }

    fun rename(
        oldDocument: String,
        name: String,
        newDocument: String,
    ) = change { state ->
        val old = state.targets.values.firstOrNull { it.document == oldDocument } ?: return@change
        val parent = old.path.substringBeforeLast('/', "")
        val newPath = if (parent.isEmpty()) name else "$parent/$name"
        state.applyChange(old.path, old.copy(path = newPath, document = newDocument))
    }

    fun move(
        oldPath: String,
        newPath: String,
        newDocument: String,
    ) = change { state ->
        val old = state.targets[oldPath] ?: return@change
        state.applyChange(oldPath, old.copy(path = newPath, document = newDocument))
    }

    private fun change(apply: (IndexState) -> Unit) =
        synchronized(lock) {
            apply(state)
            journal?.add(apply)
            _version.value++
        }

    private class IndexState(
        val root: String?,
        val ready: Boolean,
    ) {
        val targets = HashMap<String, IndexRecord>()

        /** Paths of still images by work ID and page. */
        val pictures = HashMap<Long, MutableList<String>>()

        /** Paths of ugoira ZIPs and GIFs by work ID. */
        val archives = HashMap<Int, MutableList<String>>()

        /** Paths of old one-by-one ugoira frame files by work ID. */
        val ugoiraFrames = HashMap<Int, MutableList<String>>()

        fun applyChange(
            oldPath: String?,
            record: IndexRecord,
        ) {
            if (oldPath != null) targets.remove(oldPath)?.let(::removePicture)
            targets.put(record.path, record)?.let(::removePicture)
            record.pictureKey()?.let { pictures.getOrPut(it, ::ArrayList) += record.path }
            record.archiveKey()?.let { archives.getOrPut(it, ::ArrayList) += record.path }
            ugoiraFrameWork(record.path)?.let { ugoiraFrames.getOrPut(it, ::ArrayList) += record.path }
        }

        private fun removePicture(record: IndexRecord) {
            record.pictureKey()?.let { key -> pictures.removePath(key, record.path) }
            record.archiveKey()?.let { key -> archives.removePath(key, record.path) }
            ugoiraFrameWork(record.path)?.let { key -> ugoiraFrames.removePath(key, record.path) }
        }

        private fun <K> HashMap<K, MutableList<String>>.removePath(
            key: K,
            path: String,
        ) {
            val paths = get(key) ?: return
            paths.remove(path)
            if (paths.isEmpty()) remove(key)
        }
    }

    private companion object {
        fun pictureKey(
            pid: Int,
            part: Int?,
        ): Long = (pid.toLong() shl 32) or ((part ?: -1) + 1).toLong()

        fun IndexRecord.pictureKey(): Long? {
            val picture = picture ?: return null
            if (!isStillImage(path) || isUgoiraFrame(path)) return null
            return pictureKey(picture.pid, picture.part)
        }

        fun IndexRecord.archiveKey(): Int? {
            val picture = picture?.takeUnless { it.guessed } ?: return null
            return picture.pid.takeIf { isUgoiraArchive(path) }
        }

        /** The work of a `…/<pid>_ugoira<n>.<ext>` frame file. */
        fun ugoiraFrameWork(path: String): Int? {
            if (!isUgoiraFrame(path)) return null
            val name = path.substringAfterLast('/')
            return name.substringBefore("_ugoira").toIntOrNull()
        }

        fun isUgoiraArchive(path: String): Boolean = path.endsWith(".zip", ignoreCase = true) || path.endsWith(".gif", ignoreCase = true)

        // Plain string checks: scans run these for every file, and regex matchers are costly on Android.
        fun isStillImage(path: String): Boolean {
            val extension = path.length - path.lastIndexOf('.') - 1
            if (extension != 3 && extension != 4) return false
            return path.endsWith(".jpg", ignoreCase = true) ||
                path.endsWith(".png", ignoreCase = true) ||
                path.endsWith(".jpeg", ignoreCase = true)
        }

        /** `…_ugoira<n>.<ext>`: an ugoira frame, which is not a page of the work. */
        fun isUgoiraFrame(path: String): Boolean {
            var index = path.lastIndexOf('.')
            if (index < 0) return false
            val digitsEnd = index
            while (index > 0 && path[index - 1] in '0'..'9') index--
            return index < digitsEnd && path.startsWith("_ugoira", index - 7)
        }
    }
}
