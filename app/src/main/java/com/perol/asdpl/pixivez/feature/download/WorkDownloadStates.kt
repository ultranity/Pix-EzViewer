package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Ketch
import com.ketch.Status
import com.perol.asdpl.pixivez.data.storage.Storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

internal sealed interface WorkDownloadState {
    data object Queued : WorkDownloadState

    data class Running(
        val progress: Float,
    ) : WorkDownloadState

    data object Done : WorkDownloadState

    data object Failed : WorkDownloadState
}

internal enum class WorkTaskStatus {
    QUEUED,
    RUNNING,
    PENDING_SAVE,
    SAVED,
    FAILED,
}

internal data class WorkDownloadTask(
    val workId: Int,
    val status: WorkTaskStatus,
    val progress: Int,
)

internal fun DownloadModel.toWorkDownloadTask(
    hasStagedFile: Boolean,
    saveFailed: Boolean,
): WorkDownloadTask? {
    val workId = tag.toIntOrNull()?.takeIf { it > 0 } ?: return null
    val taskStatus =
        when (status) {
            Status.QUEUED, Status.PAUSED -> WorkTaskStatus.QUEUED
            Status.STARTED, Status.PROGRESS -> WorkTaskStatus.RUNNING
            Status.SUCCESS ->
                when {
                    !hasStagedFile -> WorkTaskStatus.SAVED
                    saveFailed -> WorkTaskStatus.FAILED
                    else -> WorkTaskStatus.PENDING_SAVE
                }
            Status.FAILED -> WorkTaskStatus.FAILED
            Status.CANCELLED, Status.DEFAULT -> return null
        }

    val pageProgress = if (status == Status.SUCCESS) 100 else progress.coerceIn(0, 100)
    return WorkDownloadTask(workId, taskStatus, pageProgress)
}

internal fun aggregateWorkDownloadStates(
    tasks: List<WorkDownloadTask>,
    downloadedIds: Set<Int>,
): Map<Int, WorkDownloadState> {
    val states = mutableMapOf<Int, WorkDownloadState>()
    downloadedIds.forEach { states[it] = WorkDownloadState.Done }
    for ((workId, pages) in tasks.groupBy(WorkDownloadTask::workId)) {
        states[workId] =
            when {
                pages.any { it.status == WorkTaskStatus.RUNNING } ->
                    WorkDownloadState.Running(pages.sumOf { it.progress }.toFloat() / (100f * pages.size))
                pages.any { it.status == WorkTaskStatus.QUEUED } -> WorkDownloadState.Queued
                pages.any { it.status == WorkTaskStatus.FAILED } -> WorkDownloadState.Failed
                pages.any { it.status == WorkTaskStatus.PENDING_SAVE } -> WorkDownloadState.Running(1f)
                else -> continue
            }
    }
    return states
}

internal object WorkDownloadStates {
    private data class Saves(
        val completedCount: Int = 0,
        val failedIds: Set<Int> = emptySet(),
    )

    private val _states = MutableStateFlow<Map<Int, WorkDownloadState>>(emptyMap())
    val states = _states.asStateFlow()
    private val saves = MutableStateFlow(Saves())

    // The index may already include the work ID from a different page.
    fun onPageSaved(taskId: Int) {
        saves.update { Saves(it.completedCount + 1, it.failedIds - taskId) }
    }

    fun onPageSaveFailed(taskId: Int) {
        saves.update { it.copy(failedIds = it.failedIds + taskId) }
    }

    fun observe(
        ketch: Ketch,
        scope: CoroutineScope,
    ) {
        scope.launch {
            combine(ketch.observeDownloads(), FileUtil.downloadedIllustIds, saves) { downloads, downloadedIds, saveState ->
                val tasks =
                    downloads.mapNotNull { download ->
                        val hasStagedFile =
                            download.status == Status.SUCCESS &&
                                File(download.path, download.fileName).isFile &&
                                isInDownloadStaging(Storage.stagingRoot, download.path, download.fileName)
                        download.toWorkDownloadTask(hasStagedFile, download.id in saveState.failedIds)
                    }
                aggregateWorkDownloadStates(tasks, downloadedIds)
            }.collect { _states.value = it }
        }
    }
}
