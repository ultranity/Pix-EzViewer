package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.ui.common.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.DataOutput
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

internal data class IndexRecord(
    val path: String,
    val uri: String,
    val pid: Int?,
)

internal class DownloadIndex(
    private val file: File,
) {
    private val writerLock = Any()
    private val memoryLock = Any()
    private var state = IndexState(null)
    private val _downloadedIds = MutableStateFlow(emptySet<Int>())
    val downloadedIds: StateFlow<Set<Int>> = _downloadedIds

    val pidCount: Int get() = synchronized(memoryLock) { state.pidCounts.size }

    fun contains(pid: Int): Boolean = synchronized(memoryLock) { pid in state.pidCounts }

    fun uri(path: String): String? = synchronized(memoryLock) { state.targets[path]?.uri }

    fun hasRoot(root: String): Boolean = synchronized(memoryLock) { state.root == root }

    fun record(
        path: String,
        uri: String,
        pid: Int?,
    ) = synchronized(writerLock) {
        val record = IndexRecord(path, uri, pid ?: state.targets[path]?.pid)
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

    fun load(currentRoot: String?) =
        synchronized(writerLock) {
            var loaded = IndexState(null)
            if (file.exists() && currentRoot != null) {
                RandomAccessFile(file, "rw").use { input ->
                    if (input.readUTF() == currentRoot) {
                        loaded = IndexState(currentRoot)
                        while (input.filePointer < input.length()) {
                            val start = input.filePointer
                            try {
                                val oldPath = input.readUTF().ifEmpty { null }
                                val path = input.readUTF()
                                val uri = input.readUTF()
                                val pid = input.readInt().takeIf { it != 0 }
                                loaded.applyChange(oldPath, IndexRecord(path, uri, pid))
                            } catch (_: EOFException) {
                                // A process can stop while appending the final record.
                                input.setLength(start)
                            }
                        }
                    }
                }
            }
            synchronized(memoryLock) { state = loaded }
            publishPids()
        }

    fun clearMemory() =
        synchronized(writerLock) {
            synchronized(memoryLock) { state = IndexState(null) }
            publishPids()
        }

    fun rebuild(
        scanned: List<IndexRecord>,
        currentRoot: String,
    ) = synchronized(writerLock) {
        val previous = if (state.root == currentRoot) state.targets else emptyMap()
        val rebuilt = IndexState(currentRoot)
        val temporary = File(file.parentFile, "${file.name}.tmp")
        DataOutputStream(temporary.outputStream().buffered()).use { output ->
            output.writeUTF(currentRoot)
            for (item in scanned) {
                val old = previous[item.path]
                val record = item.copy(pid = item.pid ?: old?.pid)
                output.writeChange(null, record)
                rebuilt.applyChange(null, record)
            }
        }
        if (!temporary.renameTo(file)) throw IOException("Cannot replace download index")
        synchronized(memoryLock) { state = rebuilt }
        publishPids()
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
        publishPids()
    }

    private fun publishPids() {
        _downloadedIds.value = synchronized(memoryLock) { state.pidCounts.keys.toSet() }
    }

    private fun DataOutput.writeChange(
        oldPath: String?,
        record: IndexRecord,
    ) {
        writeUTF(oldPath.orEmpty())
        writeUTF(record.path)
        writeUTF(record.uri)
        writeInt(record.pid ?: 0)
    }

    private class IndexState(
        val root: String?,
    ) {
        val targets = mutableMapOf<String, IndexRecord>()
        val pidCounts = mutableMapOf<Int, Int>()

        fun applyChange(
            oldPath: String?,
            record: IndexRecord,
        ) {
            if (oldPath != null) targets.remove(oldPath)?.pid?.let(::removePid)
            targets.put(record.path, record)?.pid?.let(::removePid)
            record.pid?.let { pidCounts[it] = (pidCounts[it] ?: 0) + 1 }
        }

        private fun removePid(pid: Int) {
            val count = pidCounts.getValue(pid)
            if (count == 1) pidCounts.remove(pid) else pidCounts[pid] = count - 1
        }
    }
}
