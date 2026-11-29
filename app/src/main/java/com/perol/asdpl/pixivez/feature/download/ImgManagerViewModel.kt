/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 */
package com.perol.asdpl.pixivez.feature.download

import android.net.Uri
import android.util.LruCache
import android.widget.Toast
import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.storage.Entry
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

data class ImgManagerRow(
    /** Stable key: the document ID stays the same whichever tree URI the row was built from. */
    val document: String,
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val pid: Int?,
    val part: String,
)

data class RenameReviewRow(
    val uri: Uri,
    val oldName: String,
    val newName: String,
    val pid: Int,
    val part: String,
    val time: String,
    val size: String,
    val checked: Boolean,
)

class ImgManagerViewModel : BaseViewModel() {
    private val _dir = MutableStateFlow<Uri?>(null)
    val dir = _dir.asStateFlow()
    private val sourceFiles = mutableListOf<FileInfo>()
    private val _files = MutableStateFlow<List<ImgManagerRow>>(emptyList())
    val files = _files.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _editing = MutableStateFlow(false)
    val editing = _editing.asStateFlow()
    private val _renaming = MutableStateFlow(false)
    val renaming = _renaming.asStateFlow()
    private val _scanProgress = MutableStateFlow(0 to 0)
    val scanProgress = _scanProgress.asStateFlow()
    private val _review = MutableStateFlow<List<RenameReviewRow>>(emptyList())
    val review = _review.asStateFlow()
    private val _renamedCount = MutableStateFlow(0)
    val renamedCount = _renamedCount.asStateFlow()
    private val parents = ArrayDeque<Uri>()

    /** The shown folder's path below the download root, when it is inside it, and what the file index knew of it. */
    private var folderPath: List<String>? = null
    private var indexView: Set<String>? = null
    private var listingJob: Job? = null
    private var infoJob: Job? = null
    private var operationGeneration = 0
    val namingFormat get() = appSettings.imageManagerSaveFormat
    val tagSeparator get() = appSettings.imageManagerTagSeparator

    init {
        // The app's own saves, renames and moves reach the shown folder through the file index, without relisting it.
        viewModelScope.launch {
            FileUtil.indexVersion.collectLatest {
                delay(INDEX_CHANGE_DELAY_MILLIS)
                applyIndexChanges()
            }
        }
    }

    fun browse(top: Uri) {
        parents.clear()
        navigate(top)
    }

    fun browseAt(
        target: Uri,
        ancestors: List<Uri>,
    ) {
        parents.clear()
        parents.addAll(ancestors)
        navigate(target)
    }

    fun open(child: Uri) {
        _dir.value?.let(parents::addLast)
        navigate(child)
    }

    fun up() {
        parents.removeLastOrNull()?.let(::navigate)
    }

    fun refresh() {
        _dir.value?.let(::navigate)
    }

    fun scanRename(filterLongNames: Boolean): Job? =
        editFiles {
            val format = namingFormat
            val separator = tagSeparator
            val candidates = sourceFiles.filter { !it.isDirectory && (!filterLongNames || it.name.length < 50) && it.pid != null }
            _scanProgress.value = 0 to candidates.size
            val rows = mutableListOf<Pair<FileInfo, String>>()
            for ((index, file) in candidates.withIndex()) {
                val pid = file.pid ?: continue
                val illust =
                    withContext(Dispatchers.IO) {
                        ImgManagerIllustCache[pid] ?: try {
                            retrofit.api
                                .getIllust(pid)
                                .illust
                                .also { ImgManagerIllustCache.put(pid, it) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Timber.tag("ImgManager").e(e, "getIllust $pid failed")
                            null
                        }
                    }
                if (illust != null) {
                    val part = file.part.toIntOrNull()?.takeIf { it in illust.meta.indices }
                    val target = Works.parseSaveFormat(illust, part, format, separator)
                    rows += file to target
                }
                _scanProgress.value = (index + 1) to candidates.size
            }
            val selection = buildRenameReview(rows.map { it.first.name to it.second })
            _review.value =
                rows.mapIndexed { index, (file, target) ->
                    RenameReviewRow(
                        uri = file.uri,
                        oldName = file.name,
                        newName = target,
                        pid = file.pid!!,
                        part = file.part,
                        time = file.time,
                        size = file.size,
                        checked = selection[index].checked,
                    )
                }
        }

    fun setReviewChecked(
        uri: Uri,
        checked: Boolean,
    ) {
        _review.value = _review.value.map { if (it.uri == uri) it.copy(checked = checked) else it }
    }

    fun renameSelected(): Job? {
        if (_editing.value || _loading.value || _dir.value == null) return null
        _renamedCount.value = 0
        _renaming.value = true
        val job =
            editFiles {
                val selected = _review.value.filter { it.checked && it.newName != it.oldName }
                var renamed = 0
                for (row in selected) {
                    if (sourceFiles.first { it.uri == row.uri }.let { rename(it, row.newName) }) renamed++
                }
                _renamedCount.value = renamed
                _review.value = emptyList()
            }
        job?.invokeOnCompletion { _renaming.value = false }
        return job
    }

    fun clearReview() {
        if (_renaming.value) return
        _review.value = emptyList()
    }

    fun cancelScan() {
        if (_renaming.value || !_editing.value) return
        operationGeneration++
        infoJob?.cancel()
        _editing.value = false
        _review.value = emptyList()
    }

    /**
     * Shows [target] at once from its last listing in this process or from the file index, then lists it in the
     * background; the adapter applies only the differences.
     */
    private fun navigate(target: Uri) {
        val sameFolder = target == _dir.value
        _dir.value = target
        val generation = ++operationGeneration
        infoJob?.cancel()
        listingJob?.cancel()
        _review.value = emptyList()
        _editing.value = false
        val parent = parents.lastOrNull()
        val path = Storage.pathInRoot(target)
        folderPath = path
        indexView = null
        val cached = FolderListings[target]
        if (!sameFolder) setFiles(cached.orEmpty(), parent)
        listingJob =
            viewModelScope.launch {
                _loading.value = true
                // Thousands of rows: build the index view off the main thread.
                val (indexed, known) =
                    withContext(Dispatchers.Default) {
                        val indexed = path?.let(FileUtil::indexedFolder)
                        val known =
                            indexed
                                ?.takeIf { !sameFolder && cached == null }
                                ?.filter { it.isDirectory || isViewablePicture(it.name) }
                                ?.map { it.toFileInfo(target) }
                                ?.sortedWith(FileUtil.fileOrder)
                        indexed to known
                    }
                if (generation != operationGeneration) return@launch
                indexView = indexed?.mapTo(HashSet()) { it.document }
                known?.let { setFiles(it, parent) }
                try {
                    val items = withContext(Dispatchers.IO) { FileUtil.listDir(target) }
                    if (generation == operationGeneration && _dir.value == target) {
                        FolderListings.put(target, items)
                        setFiles(items, parent)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (generation == operationGeneration) {
                        val message = "list $target failed"
                        Timber.tag("ImgManager").e(e, message)
                        Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                    }
                } finally {
                    if (generation == operationGeneration) _loading.value = false
                }
                // Saves made while listing, relative to the index view taken when the listing started.
                if (generation == operationGeneration) applyIndexChanges()
            }
    }

    private fun setFiles(
        items: List<FileInfo>,
        parent: Uri?,
    ) {
        sourceFiles.clear()
        if (parent != null) sourceFiles += FileInfo(Entry(parent, PARENT, true, 0, 0))
        sourceFiles += items
        emitFiles()
    }

    private suspend fun applyIndexChanges() {
        val path = folderPath ?: return
        val dir = _dir.value ?: return
        // A rename review reads the rows; it relists the folder when it ends.
        if (_editing.value || _loading.value) return
        val generation = operationGeneration
        val before = indexView
        val rows = sourceFiles.filter { it.name != PARENT }
        val update =
            withContext(Dispatchers.Default) {
                val indexed = FileUtil.indexedFolder(path) ?: return@withContext null
                val after = indexed.filter { it.isDirectory || isViewablePicture(it.name) }.associateBy { it.document }
                val merged = applyFolderChanges(rows, FileInfo::document, before, after) { it.toFileInfo(dir) }
                Triple(indexed.mapTo(HashSet()) { it.document }, merged.sortedWith(FileUtil.fileOrder), merged !== rows)
            }
        if (generation != operationGeneration || _editing.value) return
        if (update == null) {
            indexView = null
            return
        }
        val (view, merged, changed) = update
        indexView = view
        if (changed) setFiles(merged, parents.lastOrNull())
    }

    private fun FolderItem.toFileInfo(folder: Uri) = FileInfo(Entry(Storage.documentUri(folder, document), name, isDirectory, -1, -1))

    private fun editFiles(edit: suspend () -> Unit): Job? {
        if (_loading.value || _editing.value || _dir.value == null) return null
        val generation = operationGeneration
        _editing.value = true
        infoJob =
            viewModelScope.launch {
                try {
                    edit()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val message = "prepare rename failed"
                    Timber.tag("ImgManager").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                } finally {
                    if (generation == operationGeneration) {
                        emitFiles()
                        _editing.value = false
                    }
                }
            }
        return infoJob
    }

    private suspend fun rename(
        file: FileInfo,
        target: String,
    ): Boolean {
        if (target == file.name) return false
        val oldUri = file.uri
        try {
            val renamed =
                withContext(Dispatchers.IO) { Storage.rename(oldUri, target) }
                    ?: throw IOException("Provider did not rename ${file.name}")
            file.uri = renamed.uri
            file.name = renamed.name
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val message = "rename ${file.name} failed"
            Timber.tag("ImgManager").e(e, message)
            Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
            return false
        }
    }

    private fun emitFiles() {
        _files.value =
            sourceFiles.map { file ->
                ImgManagerRow(
                    document = if (file.name == PARENT) PARENT else file.document,
                    uri = file.uri,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    pid = file.pid,
                    part = file.part,
                )
            }
    }
}

const val PARENT = ".."

private const val INDEX_CHANGE_DELAY_MILLIS = 300L

/** The last listing of recently shown folders, kept for the process so reopening one shows it at once. */
private object FolderListings {
    private val cache = LruCache<Uri, List<FileInfo>>(4)

    operator fun get(folder: Uri): List<FileInfo>? = cache.get(folder)

    fun put(
        folder: Uri,
        items: List<FileInfo>,
    ) {
        cache.put(folder, items)
    }
}

private object ImgManagerIllustCache {
    private val cache = LruCache<Int, Illust>(100)

    operator fun get(id: Int): Illust? = cache.get(id)

    fun put(
        id: Int,
        illust: Illust,
    ) {
        cache.put(id, illust)
    }
}
