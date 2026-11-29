package com.perol.asdpl.pixivez.data.storage

import android.net.Uri
import java.io.InputStream
import java.io.OutputStream

/**
 * How documents below a granted SAF tree are reached: through the provider ([SafBackend]) or as local files
 * ([FileBackend]). Documents are named by their SAF tree document URIs either way, so callers, the file index and the
 * grant do not depend on the backend. [Storage] composes these primitives (writes, renames, moves, scans) and keeps the
 * locking, the foreground counter and the file index.
 */
internal interface StorageBackend {
    /** Name for log lines. */
    val name: String

    /** The document, or null if it does not exist or cannot be reached. */
    fun stat(uri: Uri): Entry?

    /** Children of the folder [dir], with sizes and modification times. */
    fun list(dir: Uri): List<Entry>

    /** The child [name] of the folder [dir], or null. */
    fun child(
        dir: Uri,
        name: String,
    ): Entry?

    fun createDirectory(
        dir: Uri,
        name: String,
    ): Uri

    /** Creates the empty file [name] in [dir]; the caller makes sure no file of that name exists. */
    fun createFile(
        dir: Uri,
        name: String,
    ): Uri

    fun openInput(uri: Uri): InputStream

    fun openOutput(uri: Uri): OutputStream

    fun delete(uri: Uri): Boolean

    /** Renames [uri] within its folder; returns the renamed document, or null if the backend refused. */
    fun rename(
        uri: Uri,
        name: String,
    ): Uri?

    /**
     * Replaces the file [target] named [name] with the complete file [written] from the same folder and returns the
     * document now named [name]. If it fails before [target] is gone, [written] is deleted and [target] stays.
     */
    fun replace(
        written: Uri,
        target: Uri,
        name: String,
    ): Uri

    /** Moves [document] from the folder [from] into the folder [to]; returns the moved document, or null on failure. */
    fun move(
        document: Uri,
        from: Uri,
        to: Uri,
    ): Uri?

    /** Whether [move] works below [root]. */
    fun canMove(root: Uri): Boolean

    /**
     * Lists the folder [document] below [base] once for a scan. Hidden entries are skipped; [file] receives each other
     * file's name and document ID, null when it is derivable from the folder's (local storage). [pause] runs between
     * batches of entries and returns how long it waited.
     */
    suspend fun scanFolder(
        base: Uri,
        document: String,
        pause: suspend () -> Long,
        file: (name: String, document: String?) -> Unit,
    ): FolderScan

    /** Tells the system that pictures at [uris] appeared, changed or went away, so galleries follow. */
    fun mediaChanged(vararg uris: Uri)
}

/** Subfolders of a scanned folder as (document ID, name), and how long listing and reading took. */
internal class FolderScan(
    val subfolders: List<Pair<String, String>>,
    val listMillis: Long,
    val readMillis: Long,
    val pausedMillis: Long,
)

/** Entries a scan handles between two pauses. */
internal const val ENTRIES_PER_PAUSE = 256
