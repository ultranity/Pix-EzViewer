package com.perol.asdpl.pixivez.feature.download

import androidx.lifecycle.ViewModel
import com.ketch.DownloadModel
import com.perol.asdpl.pixivez.app.PxEZApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class DownloadRemovals : ViewModel() {
    private val hidden = MutableStateFlow(emptySet<Int>())
    val hiddenIds = hidden.asStateFlow()

    var pending: List<DownloadModel>? = null
        private set

    fun stage(tasks: List<DownloadModel>): List<DownloadModel>? {
        val visible = tasks.filterNot { it.id in hidden.value }
        if (visible.isEmpty()) return null
        finish()
        pending = visible
        hidden.update { it + visible.map(DownloadModel::id) }
        return visible
    }

    fun undo(tasks: List<DownloadModel>) {
        if (pending !== tasks) return
        pending = null
        hidden.update { it - tasks.map(DownloadModel::id).toSet() }
    }

    fun finish(tasks: List<DownloadModel>? = pending): Job? {
        if (tasks == null || pending !== tasks) return null
        pending = null
        val app = PxEZApp.instance
        return app.applicationScope.launch {
            try {
                tasks.forEach { DownloadQueues.remove(it) }
            } finally {
                hidden.update { it - tasks.map(DownloadModel::id).toSet() }
            }
        }
    }

    override fun onCleared() {
        finish()
    }
}
