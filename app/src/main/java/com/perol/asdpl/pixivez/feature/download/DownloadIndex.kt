package com.perol.asdpl.pixivez.feature.download

import java.io.DataOutput
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

internal data class IndexRecord(
    val path: String,
    val uri: String,
    val picture: PictureName?,
)

/**
 * Saved files under the current download root, for finding a local copy of a page. Download state comes from
 * [DownloadHistory], not from this index.
 */
internal class DownloadIndex(
    private val file: File,
) {
    private val writerLock = Any()
    private val memoryLock = Any()
    private var state = IndexState(null)

    fun uri(path: String): String? = synchronized(memoryLock) { state.targets[path]?.uri }

    /** A still image saved for [pid]; [part] null is a single-page name without a page number. */
    fun uri(
        pid: Int,
        part: Int?,
    ): String? =
        synchronized(memoryLock) {
            state.pictures[pictureKey(pid, part)]?.lastOrNull()?.let { state.targets[it]?.uri }
        }

    fun hasRoot(root: String): Boolean = synchronized(memoryLock) { state.root == root }

    fun record(
        path: String,
        uri: String,
        picture: PictureName?,
    ) = synchronized(writerLock) {
        val record = IndexRecord(path, uri, picture ?: state.targets[path]?.picture)
        if (record != state.targets[path]) append(null, record)
    }

    fun rename(
        oldUri: String,
        name: String,
        newUri: String,
    ) = synchronized(writerLock) {
        val old = state.targets.values.firstOrNull { it.uri == oldUri } ?: return@synchronized
        val parent = old.path.substringBeforeLast('/', "")
        val newPath = if (parent.isEmpty()) name else "$parent/$name"
        append(old.path, old.copy(path = newPath, uri = newUri))
    }

    fun renameByPath(
        oldPath: String,
        newPath: String,
        newUri: String,
    ) = synchronized(writerLock) {
        val old = state.targets[oldPath] ?: return@synchronized
        append(oldPath, old.copy(path = newPath, uri = newUri))
    }

    /** Reads the index for [currentRoot]; another root or an older file format leaves it empty, which triggers a rescan. */
    fun load(currentRoot: String?) =
        synchronized(writerLock) {
            var loaded = IndexState(null)
            if (file.exists() && currentRoot != null) {
                RandomAccessFile(file, "rw").use { input ->
                    val matches =
                        try {
                            input.readUTF() == FORMAT && input.readUTF() == currentRoot
                        } catch (_: EOFException) {
                            false
                        }
                    if (matches) {
                        loaded = IndexState(currentRoot)
                        while (input.filePointer < input.length()) {
                            val start = input.filePointer
                            try {
                                val oldPath = input.readUTF().ifEmpty { null }
                                val path = input.readUTF()
                                val uri = input.readUTF()
                                val pid = input.readInt()
                                val part = input.readInt()
                                val picture = if (pid > 0) PictureName(pid, part.takeIf { it >= 0 }) else null
                                loaded.applyChange(oldPath, IndexRecord(path, uri, picture))
                            } catch (_: EOFException) {
                                // A process can stop while appending the final record.
                                input.setLength(start)
                            }
                        }
                    }
                }
            }
            synchronized(memoryLock) { state = loaded }
        }

    fun clearMemory() =
        synchronized(writerLock) {
            synchronized(memoryLock) { state = IndexState(null) }
        }

    /** Replaces the index with [scanned] and returns the written records, which keep names parsed when saved. */
    fun rebuild(
        scanned: List<IndexRecord>,
        currentRoot: String,
    ): List<IndexRecord> =
        synchronized(writerLock) {
            val previous = if (state.root == currentRoot) state.targets else emptyMap()
            val rebuilt = IndexState(currentRoot)
            val records = ArrayList<IndexRecord>(scanned.size)
            val temporary = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(temporary.outputStream().buffered()).use { output ->
                output.writeUTF(FORMAT)
                output.writeUTF(currentRoot)
                for (item in scanned) {
                    val record = item.copy(picture = item.picture ?: previous[item.path]?.picture)
                    output.writeChange(null, record)
                    rebuilt.applyChange(null, record)
                    records += record
                }
            }
            if (!temporary.renameTo(file)) throw IOException("Cannot replace download index")
            synchronized(memoryLock) { state = rebuilt }
            records
        }

    private fun append(
        oldPath: String?,
        record: IndexRecord,
    ) {
        RandomAccessFile(file, "rw").use { output ->
            val start = output.length()
            output.seek(start)
            try {
                output.writeChange(oldPath, record)
            } catch (e: IOException) {
                output.setLength(start)
                throw e
            }
        }
        synchronized(memoryLock) { state.applyChange(oldPath, record) }
    }

    private fun DataOutput.writeChange(
        oldPath: String?,
        record: IndexRecord,
    ) {
        writeUTF(oldPath.orEmpty())
        writeUTF(record.path)
        writeUTF(record.uri)
        writeInt(record.picture?.pid ?: 0)
        writeInt(record.picture?.part ?: -1)
    }

    private class IndexState(
        val root: String?,
    ) {
        val targets = mutableMapOf<String, IndexRecord>()

        /** Paths of still images by work ID and page. */
        val pictures = mutableMapOf<Long, MutableList<String>>()

        fun applyChange(
            oldPath: String?,
            record: IndexRecord,
        ) {
            if (oldPath != null) targets.remove(oldPath)?.let(::removePicture)
            targets.put(record.path, record)?.let(::removePicture)
            val key = record.pictureKey() ?: return
            pictures.getOrPut(key, ::ArrayList) += record.path
        }

        private fun removePicture(record: IndexRecord) {
            val key = record.pictureKey() ?: return
            val paths = pictures[key] ?: return
            paths.remove(record.path)
            if (paths.isEmpty()) pictures.remove(key)
        }
    }

    private companion object {
        /** Written before the root; another value, or a root string in older files, makes [load] start empty. */
        const val FORMAT = "download-index-2"
        val stillImages = setOf("jpg", "jpeg", "png")

        fun pictureKey(
            pid: Int,
            part: Int?,
        ): Long = (pid.toLong() shl 32) or ((part ?: -1) + 1).toLong()

        fun IndexRecord.pictureKey(): Long? {
            val picture = picture ?: return null
            if (path.substringAfterLast('.', "").lowercase() !in stillImages) return null
            return pictureKey(picture.pid, picture.part)
        }
    }
}
