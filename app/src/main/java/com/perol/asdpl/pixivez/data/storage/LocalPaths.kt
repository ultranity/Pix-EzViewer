package com.perol.asdpl.pixivez.data.storage

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import androidx.core.content.getSystemService
import java.io.File

/** Authority of the system's local storage provider, whose document IDs are `<root>:<path>`. */
internal const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"

internal const val PRIMARY_ROOT = "primary"
private const val HOME_ROOT = "home"

/** What turns a path below the local storage document [document] into the path's document ID. */
internal fun documentPrefix(document: String) = if (document.endsWith(':')) document else "$document/"

/** Document ID of [path] ("a/b.jpg") below the local storage document [document]. */
internal fun childDocumentId(
    document: String,
    path: String,
) = documentPrefix(document) + path

/** Document ID of the folder holding the local storage document [id]. */
internal fun parentDocumentId(id: String): String {
    val slash = id.lastIndexOf('/')
    return if (slash >= 0) id.substring(0, slash) else id.substring(0, id.indexOf(':') + 1)
}

/** Path of the local storage document [id] below [rootId], or null if it is not strictly inside it. */
internal fun relativeDocumentPath(
    rootId: String,
    id: String,
): List<String>? {
    val prefix = documentPrefix(rootId)
    if (!id.startsWith(prefix) || id.length == prefix.length) return null
    return id.substring(prefix.length).split('/')
}

/**
 * The local directory or file of the local storage document [documentId], given the directories of the provider's roots
 * by root ID ([localVolumes]): `primary:<path>` and `home:<path>` (Documents on shared storage) on the device's shared
 * storage, `<UUID>:<path>` on a removable volume. Null for unknown roots and unsafe paths.
 */
internal fun localFile(
    documentId: String,
    volumes: Map<String, File>,
): File? {
    val colon = documentId.indexOf(':')
    if (colon <= 0) return null
    val volume = volumes[documentId.substring(0, colon)] ?: return null
    val path = documentId.substring(colon + 1).split('/').filter { it.isNotEmpty() }
    if (!isSafeStoragePath(path)) return null
    return path.fold(volume, ::File)
}

/**
 * Document ID of the local [path] on one of the provider's roots ([localVolumes]), the inverse of [localFile]. Paths in
 * Documents get a `primary:` ID rather than a `home:` one. Null for paths outside every root and for unsafe paths.
 */
internal fun localDocumentId(
    path: File,
    volumes: Map<String, File>,
): String? {
    val target = path.normalize()
    for ((root, volume) in volumes) {
        if (root == HOME_ROOT || !target.startsWith(volume)) continue
        val rel = target.toRelativeString(volume).split(File.separatorChar).filter { it.isNotEmpty() }
        return if (isSafeStoragePath(rel)) "$root:" + rel.joinToString("/") else null
    }
    return null
}

/**
 * Directories of the local storage provider's roots that this process can reach as files. Shared storage is always
 * listed. Removable volumes need API 30, where `StorageVolume.getDirectory` exists and all-files access covers them;
 * before that the platform allows apps to write only to shared storage, so removable volumes stay on SAF.
 */
internal fun localVolumes(context: Context): Map<String, File> {
    val volumes = HashMap<String, File>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        for (volume in context.getSystemService<StorageManager>()!!.storageVolumes) {
            val directory = volume.directory ?: continue
            val id = if (volume.isPrimary) PRIMARY_ROOT else volume.uuid ?: continue
            volumes[id] = directory
        }
    } else {
        @Suppress("DEPRECATION")
        volumes[PRIMARY_ROOT] = Environment.getExternalStorageDirectory()
    }
    volumes[PRIMARY_ROOT]?.let { volumes[HOME_ROOT] = File(it, Environment.DIRECTORY_DOCUMENTS) }
    return volumes
}

/** The volumes of [localVolumes] themselves, without `home` (a folder on shared storage), shared storage first. */
internal fun localVolumeDirectories(context: Context): List<File> {
    val volumes = localVolumes(context)
    return listOfNotNull(volumes[PRIMARY_ROOT]) + volumes.filterKeys { it != PRIMARY_ROOT && it != HOME_ROOT }.values
}
