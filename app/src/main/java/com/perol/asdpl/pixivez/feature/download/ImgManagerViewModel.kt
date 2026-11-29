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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

data class ImgManagerRow(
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
    private var listingJob: Job? = null
    private var infoJob: Job? = null
    private var operationGeneration = 0
    val namingFormat get() = appSettings.imageManagerSaveFormat
    val tagSeparator get() = appSettings.imageManagerTagSeparator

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

    private fun navigate(target: Uri) {
        _dir.value = target
        val generation = ++operationGeneration
        infoJob?.cancel()
        listingJob?.cancel()
        sourceFiles.clear()
        emitFiles()
        _review.value = emptyList()
        _editing.value = false
        listingJob =
            viewModelScope.launch {
                _loading.value = true
                try {
                    val parent = parents.lastOrNull()
                    val items =
                        withContext(Dispatchers.IO) {
                            FileUtil.listDir(target).toMutableList().apply {
                                if (parent != null) add(0, FileInfo(Entry(parent, PARENT, true, 0, 0)))
                            }
                        }
                    if (generation == operationGeneration && _dir.value == target) {
                        sourceFiles.clear()
                        sourceFiles.addAll(items)
                        emitFiles()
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
            }
    }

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
