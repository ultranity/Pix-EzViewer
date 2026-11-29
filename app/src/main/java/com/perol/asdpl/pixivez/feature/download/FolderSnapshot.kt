package com.perol.asdpl.pixivez.feature.download

/** An entry of a folder as the file manager shows it, keyed by document ID. */
internal data class FolderItem(
    val document: String,
    val name: String,
    val isDirectory: Boolean,
)

/**
 * The contents of [folder] (a path below the download root, "" for the root) as the file index knows them: files
 * directly in it, plus one folder entry per subfolder holding indexed files. [records] are the index records at or
 * below [folder]. A subfolder's document ID is derived from a file inside it, which works for providers whose document
 * IDs end with the file's path (local storage); other subfolders are left to the folder listing.
 */
internal fun folderItems(
    records: Collection<IndexRecord>,
    folder: String,
): List<FolderItem> {
    val prefix = if (folder.isEmpty()) "" else "$folder/"
    val items = LinkedHashMap<String, FolderItem>()
    for (record in records) {
        if (!record.path.startsWith(prefix)) continue
        val rest = record.path.substring(prefix.length)
        val slash = rest.indexOf('/')
        if (slash < 0) {
            items[record.document] = FolderItem(record.document, rest, isDirectory = false)
            continue
        }
        // "sub/x.jpg" in document "primary:PxEz/sub/x.jpg" gives the subfolder "primary:PxEz/sub".
        val inside = rest.substring(slash)
        if (!record.document.endsWith(inside)) continue
        val document = record.document.substring(0, record.document.length - inside.length)
        items.getOrPut(document) { FolderItem(document, rest.substring(0, slash), isDirectory = true) }
    }
    return items.values.toList()
}

/**
 * Applies file index changes for the shown folder to its rows without relisting it: rows of documents that left the
 * index are dropped, and documents that joined it are added unless already shown. With no earlier index view
 * ([before] null, such as when a scan has just finished), only additions apply.
 */
internal fun <T, I> applyFolderChanges(
    rows: List<T>,
    key: (T) -> String,
    before: Set<String>?,
    after: Map<String, I>,
    create: (I) -> T,
): List<T> {
    val removed = if (before == null) emptySet() else before - after.keys
    val kept = if (removed.isEmpty()) rows else rows.filterNot { key(it) in removed }
    val shown = kept.mapTo(HashSet(), key)
    val added = after.filter { (document, _) -> document !in shown && (before == null || document !in before) }.values
    return if (added.isEmpty()) kept else kept + added.map(create)
}

/** Folders first, then files, each by name ignoring case, so the index view and the listing line up. */
internal fun <T> folderOrder(
    name: (T) -> String,
    isDirectory: (T) -> Boolean,
): Comparator<T> = compareBy<T> { !isDirectory(it) }.thenBy(String.CASE_INSENSITIVE_ORDER, name)
