package com.perol.asdpl.pixivez.data.storage

import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.DocumentsContract
import com.perol.asdpl.pixivez.app.PxEZApp
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes

/**
 * Local storage documents reached as files with all-files access. Document URIs map to paths through their local
 * storage document IDs and the directories of the provider's roots ([volumes], see [localVolumes]); URIs of other
 * providers do not map and stay on SAF.
 */
internal class FileBackend(
    private val volumes: Map<String, File>,
) : StorageBackend {
    override val name = "file system"

    private val volumeDirectories = volumes.values.toSet()

    /** The local file of [uri], or null if it is not a local storage document on a reachable volume. */
    fun file(uri: Uri): File? =
        if (uri.authority == EXTERNAL_STORAGE_AUTHORITY) localFile(DocumentsContract.getDocumentId(uri), volumes) else null

    private fun requireFile(uri: Uri) = file(uri) ?: throw FileNotFoundException(uri.toString())

    private fun childUri(
        dir: Uri,
        name: String,
    ) = DocumentsContract.buildDocumentUriUsingTree(dir, childDocumentId(DocumentsContract.getDocumentId(dir), name))

    override fun stat(uri: Uri): Entry? = file(uri)?.let { entry(uri, it) }

    override fun list(dir: Uri): List<Entry> {
        val folder = requireFile(dir)
        val names = folder.list() ?: throw IOException("Cannot list $dir")
        return names.mapNotNull { entry(childUri(dir, it), File(folder, it)) }
    }

    override fun child(
        dir: Uri,
        name: String,
    ): Entry? = entry(childUri(dir, name), File(requireFile(dir), name))

    override fun createDirectory(
        dir: Uri,
        name: String,
    ): Uri {
        if (!File(requireFile(dir), name).mkdir()) throw IOException("createDirectory failed: $name in $dir")
        return childUri(dir, name)
    }

    override fun createFile(
        dir: Uri,
        name: String,
    ): Uri {
        if (!File(requireFile(dir), name).createNewFile()) throw IOException("createFile failed: $name in $dir")
        return childUri(dir, name)
    }

    override fun openInput(uri: Uri): InputStream = FileInputStream(requireFile(uri))

    override fun openOutput(uri: Uri): OutputStream = FileOutputStream(requireFile(uri))

    override fun delete(uri: Uri): Boolean = requireFile(uri).delete()

    /** Refuses when [name] exists: `rename(2)` would replace it. */
    override fun rename(
        uri: Uri,
        name: String,
    ): Uri? {
        val file = requireFile(uri)
        val target = File(file.parentFile, name)
        if (target.exists() || !file.renameTo(target)) return null
        return DocumentsContract.buildDocumentUriUsingTree(
            uri,
            childDocumentId(parentDocumentId(DocumentsContract.getDocumentId(uri)), name),
        )
    }

    /** One atomic rename over the target: readers see the old file or the new one, never neither. */
    override fun replace(
        written: Uri,
        target: Uri,
        name: String,
    ): Uri {
        val source = requireFile(written)
        val destination = requireFile(target)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Files.move(source.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } else if (!source.renameTo(destination)) {
                // rename(2) replaces the target atomically, as Files.move does.
                throw IOException("Cannot rename $source to $destination")
            }
        } catch (e: IOException) {
            source.delete()
            throw e
        }
        return target
    }

    /** An atomic rename on the volume; refuses when the target exists. */
    override fun move(
        document: Uri,
        from: Uri,
        to: Uri,
    ): Uri? {
        val file = requireFile(document)
        val target = File(requireFile(to), file.name)
        if (target.exists() || !file.renameTo(target)) return null
        return childUri(to, file.name)
    }

    override fun canMove(root: Uri) = Build.VERSION.SDK_INT >= Build.VERSION_CODES.N

    /**
     * Lists names only. Names with a saved-picture extension are taken as files without a `stat` call, which is most of
     * a download folder; other names are checked, since only folders need telling apart.
     */
    override suspend fun scanFolder(
        base: Uri,
        document: String,
        pause: suspend () -> Long,
        file: (name: String, document: String?) -> Unit,
    ): FolderScan {
        val dir = localFile(document, volumes) ?: throw FileNotFoundException(document)
        val listStart = SystemClock.elapsedRealtime()
        val names = dir.list() ?: throw IOException("Cannot list $document")
        val readStart = SystemClock.elapsedRealtime()
        val folders = ArrayList<Pair<String, String>>()
        var paused = 0L
        names.forEachIndexed { index, name ->
            if (index > 0 && index % ENTRIES_PER_PAUSE == 0) paused += pause()
            if (name.startsWith('.')) return@forEachIndexed
            if (isSavedPicture(name) || !File(dir, name).isDirectory) {
                file(name, null)
            } else {
                folders += childDocumentId(document, name) to name
            }
        }
        return FolderScan(folders, readStart - listStart, SystemClock.elapsedRealtime() - readStart - paused, paused)
    }

    /** Scans the paths into the media store, except inside folders marked with `.nomedia` (the restricted folder). */
    override fun mediaChanged(vararg uris: Uri) {
        val paths = uris.mapNotNull { uri -> file(uri)?.takeUnless(::isInNoMediaFolder)?.path }
        if (paths.isNotEmpty()) MediaScannerConnection.scanFile(PxEZApp.instance, paths.toTypedArray(), null, null)
    }

    private fun isInNoMediaFolder(file: File): Boolean {
        var dir = file.parentFile
        while (dir != null) {
            if (File(dir, ".nomedia").exists()) return true
            if (dir in volumeDirectories) return false
            dir = dir.parentFile
        }
        return false
    }

    private fun entry(
        uri: Uri,
        file: File,
    ): Entry? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // One stat call instead of three.
            val attributes =
                try {
                    Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
                } catch (_: NoSuchFileException) {
                    return null
                }
            return Entry(uri, file.name, attributes.isDirectory, attributes.size(), attributes.lastModifiedTime().toMillis())
        }
        if (!file.exists()) return null
        return Entry(uri, file.name, file.isDirectory, file.length(), file.lastModified())
    }
}
