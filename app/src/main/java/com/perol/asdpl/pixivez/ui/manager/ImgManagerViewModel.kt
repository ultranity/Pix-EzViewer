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
package com.perol.asdpl.pixivez.ui.manager

import android.net.Uri
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.perol.asdpl.pixivez.base.BaseViewModel
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.Entry
import com.perol.asdpl.pixivez.objects.FileInfo
import com.perol.asdpl.pixivez.objects.FileUtil
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.objects.getFastKV
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.services.Works
import io.fastkv.FastKV
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

data class ImgManagerRow(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val pid: Int?,
    val part: String,
    val time: String,
    val size: String,
    val target: String?,
    val checked: Boolean,
)

class ImgManagerViewModel : BaseViewModel() {
    val pre = PxEZApp.instance.pre
    private val _dir = MutableStateFlow<Uri?>(null)
    val dir = _dir.asStateFlow()
    private val sourceFiles = mutableListOf<FileInfo>()
    private val selectedUris = mutableSetOf<Uri>()
    private val _files = MutableStateFlow<List<ImgManagerRow>>(emptyList())
    val files = _files.asStateFlow()
    private val _loading = MutableStateFlow(false)
    val loading = _loading.asStateFlow()
    private val _editing = MutableStateFlow(false)
    val editing = _editing.asStateFlow()
    private val parents = ArrayDeque<Uri>()
    private var listingJob: Job? = null
    private var infoJob: Job? = null
    private var operationGeneration = 0
    var saveformat = pre.getString("ImgManagerSaveFormat", PxEZApp.saveformat)!!
    var TagSeparator = pre.getString("ImgManagerTagSeparator", PxEZApp.TagSeparator)!!
    var length_filter = false
    var rename_once = false
    private val kv = getFastKV("ImgMgr")

    fun browse(top: Uri) {
        parents.clear()
        navigate(top)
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

    fun setChecked(uri: Uri, checked: Boolean) {
        if (checked) selectedUris.add(uri) else selectedUris.remove(uri)
        emitFiles()
    }

    fun clearSelection() {
        selectedUris.clear()
        emitFiles()
    }

    private fun navigate(target: Uri) {
        _dir.value = target
        val generation = ++operationGeneration
        infoJob?.cancel()
        listingJob?.cancel()
        selectedUris.clear()
        sourceFiles.clear()
        emitFiles()
        _editing.value = false
        listingJob = viewModelScope.launch {
            _loading.value = true
            try {
                val parent = parents.lastOrNull()
                val items = withContext(Dispatchers.IO) {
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
                    CrashHandler.instance.e("ImgManager", "list $target failed", e, toast = true)
                }
            } finally {
                if (generation == operationGeneration) _loading.value = false
            }
        }
    }

    fun getInfo() = editFiles {
        val autoRename = rename_once
        val filterLongNames = length_filter
        val format = saveformat
        val separator = TagSeparator
        for (file in sourceFiles.toList()) {
            if (file.isDirectory || (filterLongNames && file.name.length >= 50)) continue
            val pid = file.pid ?: continue
            val illust = withContext(Dispatchers.IO) {
                kv.decodeSerializable<Illust>(pid.toString()) ?: try {
                    retrofit.api.getIllust(pid).illust.also { kv.encode(pid.toString(), it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("ImgManager", "getIllust $pid failed", e)
                    null
                }
            } ?: continue
            val part = file.part.toIntOrNull()?.takeIf { it in illust.meta.indices }
            file.target = Works.parseSaveFormat(illust, part, format, separator)
            if (file.target != file.name) {
                selectedUris.add(file.uri)
                if (autoRename) rename(file)
            }
        }
    }

    fun renameAll() = editFiles {
        for (file in sourceFiles.filter { it.uri in selectedUris }) rename(file)
    }

    private fun editFiles(edit: suspend () -> Unit) {
        if (_loading.value || _editing.value || _dir.value == null) return
        val generation = operationGeneration
        _editing.value = true
        infoJob = viewModelScope.launch {
            try {
                edit()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CrashHandler.instance.e("ImgManager", "prepare rename failed", e, toast = true)
            } finally {
                if (generation == operationGeneration) {
                    emitFiles()
                    _editing.value = false
                }
            }
        }
    }

    private suspend fun rename(file: FileInfo) {
        val target = file.target ?: return
        if (target == file.name) return
        val oldUri = file.uri
        try {
            val renamed = withContext(Dispatchers.IO) { Storage.rename(oldUri, target) }
                ?: throw IOException("Provider did not rename ${file.name}")
            file.uri = renamed.uri
            file.name = renamed.name
            file.target = null
            selectedUris.remove(oldUri)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CrashHandler.instance.e("ImgManager", "rename ${file.name} failed", e, toast = true)
        }
    }

    private fun emitFiles() {
        _files.value = sourceFiles.map { file ->
            ImgManagerRow(
                uri = file.uri,
                name = file.name,
                isDirectory = file.isDirectory,
                pid = file.pid,
                part = file.part,
                time = file.time,
                size = file.size,
                target = file.target,
                checked = file.uri in selectedUris,
            )
        }
    }
}

const val PARENT = ".."

private inline fun <reified T : Any> FastKV.encode(key: String, target: T?) =
    putString(key, gson.encodeToString(target))

private inline fun <reified T : Any> FastKV.decodeSerializable(key: String): T? =
    getString(key)?.let { gson.decodeFromString<T>(it) }
