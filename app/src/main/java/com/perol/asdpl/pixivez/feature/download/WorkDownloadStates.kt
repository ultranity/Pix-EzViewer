package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Ketch
import com.ketch.Status
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.storage.Storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

    /** History has [downloaded] of the work's [pages] pages. */
    data class Partial(
        val downloaded: Int,
        val pages: Int,
    ) : WorkDownloadState

    data object Failed : WorkDownloadState
}

internal fun HistoryState.toWorkDownloadState(): WorkDownloadState? =
    when {
        isComplete -> WorkDownloadState.Done
        isPartial -> WorkDownloadState.Partial(downloaded, pages)
        else -> null
    }

/** Download states of works: an active task wins over download history. */
internal class WorkDownloads(
    private val active: Map<Int, WorkDownloadState>,
    private val history: DownloadHistoryTable,
) {
    /** [pages] is the work's current page count, null while unknown. */
    fun state(
        workId: Int,
        pages: Int?,
    ): WorkDownloadState? = active[workId] ?: history.state(workId, pages).toWorkDownloadState()

    fun state(work: Illust): WorkDownloadState? = state(work.id, work.meta.size)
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

/** States of works with unfinished tasks; saved pages are left to download history. */
internal fun aggregateWorkDownloadStates(tasks: List<WorkDownloadTask>): Map<Int, WorkDownloadState> {
    val states = mutableMapOf<Int, WorkDownloadState>()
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

    private val active = MutableStateFlow<Map<Int, WorkDownloadState>>(emptyMap())
    private val saves = MutableStateFlow(Saves())

    val current: WorkDownloads get() = WorkDownloads(active.value, DownloadHistory.table)

    /** Emits whenever an active task or download history changes. */
    val updates: Flow<WorkDownloads> =
        combine(active, DownloadHistory.version) { states, _ -> WorkDownloads(states, DownloadHistory.table) }

    // A saved page leaves the task list's state unchanged, so count saves to recompute the active states.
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
            combine(ketch.observeDownloads(), saves) { downloads, saveState ->
                val tasks =
                    downloads.mapNotNull { download ->
                        val hasStagedFile =
                            download.status == Status.SUCCESS &&
                                File(download.path, download.fileName).isFile &&
                                isInDownloadStaging(Storage.stagingRoot, download.path, download.fileName)
                        download.toWorkDownloadTask(hasStagedFile, download.id in saveState.failedIds)
                    }
                aggregateWorkDownloadStates(tasks)
            }.collect { active.value = it }
        }
    }
}
