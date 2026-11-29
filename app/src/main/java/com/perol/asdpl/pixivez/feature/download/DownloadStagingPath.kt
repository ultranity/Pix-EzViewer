package com.perol.asdpl.pixivez.feature.download

import java.io.File

internal fun downloadStagingSegments(
    stagingRoot: File,
    sourcePath: String?,
    fileName: String,
    restrictedDirectory: String?,
): List<String> {
    val root = stagingRoot.canonicalFile
    val source = sourcePath?.let { File(it, fileName).canonicalFile }
    val stagedRelative =
        source
            ?.takeIf { isChild(root, it) }
            ?.relativeTo(root)
            ?.invariantSeparatorsPath
            ?.split('/')
    val previousStagingRelative =
        if (stagedRelative == null && source != null) {
            val marker =
                File.separator + "no_backup" + File.separator +
                    "downloads" + File.separator
            val markerIndex = source.path.lastIndexOf(marker)
            if (markerIndex >= 0) {
                source.path
                    .substring(markerIndex + marker.length)
                    .split(File.separatorChar)
                    .takeIf { it.isNotEmpty() }
            } else {
                null
            }
        } else {
            null
        }
    val relative =
        stagedRelative ?: previousStagingRelative ?: buildList {
            restrictedDirectory
                ?.replace('\\', '/')
                ?.split('/')
                ?.filter { it.isNotEmpty() }
                ?.forEach(::add)
            addAll(fileName.replace('\\', '/').split('/').filter { it.isNotEmpty() })
        }

    require(relative.isNotEmpty() && relative.none { it == "." || it == ".." }) {
        "Invalid download path"
    }
    return relative
}

private fun isChild(
    parent: File,
    child: File,
): Boolean = child.path.startsWith(parent.path + File.separator)

internal fun isInDownloadStaging(
    stagingRoot: File,
    sourcePath: String,
    fileName: String,
): Boolean {
    val root = stagingRoot.canonicalPath
    val source = File(sourcePath, fileName).canonicalPath
    return source.startsWith(root + File.separator)
}
