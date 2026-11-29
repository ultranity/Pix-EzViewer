/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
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
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.feature.download

import android.content.Context
import android.content.res.ColorStateList
import android.text.format.DateUtils
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ItemDownloadTaskBinding
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import kotlinx.serialization.SerializationException
import java.util.Locale
import kotlin.math.ceil

class DownloadTaskAdapter(
    private val onOpen: (DownloadModel) -> Unit,
    private val onLongPress: (DownloadModel) -> Unit,
    private val onToggle: (DownloadModel) -> Unit,
) : ListAdapter<DownloadModel, DownloadTaskAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ItemDownloadTaskBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: DownloadModel? = null
        val progressWaveAmplitude = binding.progress.waveAmplitude
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(ItemDownloadTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false)).also { holder ->
        holder.binding.root.setOnClickListener {
            holder.item?.let(onOpen)
        }
        holder.binding.root.setOnLongClickListener {
            holder.item?.let(onLongPress)
            holder.item != null
        }
        holder.binding.taskAction.setOnClickListener {
            holder.item?.let(onToggle)
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        bind(holder, getItem(position))
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
        payloads: List<Any>,
    ) {
        if (ProgressChanged in payloads) {
            val item = getItem(position)
            holder.item = item
            bindProgress(holder, item)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        Glide.with(holder.binding.thumbnail).clear(holder.binding.thumbnail)
        holder.item = null
        super.onViewRecycled(holder)
    }

    private fun bind(
        holder: Holder,
        item: DownloadModel,
    ) {
        holder.item = item
        val context = holder.binding.root.context
        holder.binding.title.text = item.taskTitle(context)
        val thumbnail = holder.binding.thumbnail
        val placeholder = MaterialColors.getColor(thumbnail, com.google.android.material.R.attr.colorSurfaceContainerHigh).toDrawable()
        Glide
            .with(thumbnail)
            .load(item.thumbnailUrl())
            .placeholder(placeholder)
            .centerCrop()
            .into(thumbnail)
        val action = item.status.actionIcon
        holder.binding.taskAction.isVisible = action != null
        if (action != null) {
            holder.binding.taskAction.setIconResource(action)
            holder.binding.taskAction.contentDescription = context.getString(item.status.actionLabel)
            val actionColor =
                if (item.status ==
                    Status.FAILED
                ) {
                    androidx.appcompat.R.attr.colorError
                } else {
                    com.google.android.material.R.attr.colorOnSurfaceVariant
                }
            holder.binding.taskAction.iconTint = ColorStateList.valueOf(MaterialColors.getColor(context, actionColor, 0))
        }
        holder.binding.status.setTextColor(
            MaterialColors.getColor(
                context,
                if (item.status ==
                    Status.FAILED
                ) {
                    androidx.appcompat.R.attr.colorError
                } else {
                    com.google.android.material.R.attr.colorOnSurfaceVariant
                },
                0,
            ),
        )
        holder.binding.completeBadge.isVisible = item.status == Status.SUCCESS
        holder.binding.completeBadge.backgroundTintList = ColorStateList.valueOf(context.workHighlightColor())
        ViewCompat.setStateDescription(
            holder.binding.root,
            if (item.status == Status.SUCCESS) context.getString(R.string.download_status_completed) else null,
        )
        bindProgress(holder, item)
    }

    private fun bindProgress(
        holder: Holder,
        item: DownloadModel,
    ) {
        val binding = holder.binding
        val display = item.status.progressDisplay()
        val context = binding.root.context
        val animate = context.systemAnimationsEnabled()
        binding.progress.isVisible = item.status != Status.SUCCESS
        binding.progress.isIndeterminate = animate && display == DownloadProgressDisplay.Waiting
        binding.progress.waveAmplitude = if (animate && display == DownloadProgressDisplay.Active) holder.progressWaveAmplitude else 0
        binding.progress.progress = item.progress
        val indicatorColor =
            when (item.status) {
                Status.FAILED, Status.CANCELLED -> MaterialColors.getColor(context, androidx.appcompat.R.attr.colorError, 0)
                Status.SUCCESS -> context.workHighlightColor()
                else -> MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
            }
        binding.progress.setIndicatorColor(indicatorColor)
        binding.progress.trackColor =
            ColorUtils.setAlphaComponent(indicatorColor, (android.graphics.Color.alpha(indicatorColor) * 0.24f).toInt())
        binding.status.text = item.taskStatusLine(binding.root.context)
    }

    private fun DownloadModel.thumbnailUrl(): String? =
        try {
            gson.decodeFromString<IllustD>(metaData).thumbnailUrl
        } catch (_: SerializationException) {
            null
        }

    private object ProgressChanged

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<DownloadModel>() {
                override fun areItemsTheSame(
                    oldItem: DownloadModel,
                    newItem: DownloadModel,
                ) = oldItem.id == newItem.id

                override fun areContentsTheSame(
                    oldItem: DownloadModel,
                    newItem: DownloadModel,
                ) = oldItem == newItem

                override fun getChangePayload(
                    oldItem: DownloadModel,
                    newItem: DownloadModel,
                ): Any? =
                    if (oldItem.metaData == newItem.metaData &&
                        oldItem.fileName == newItem.fileName &&
                        oldItem.status == newItem.status
                    ) {
                        ProgressChanged
                    } else {
                        null
                    }
            }
    }
}

internal enum class DownloadProgressDisplay { Waiting, Active, Resting }

internal fun Status.progressDisplay() =
    when (this) {
        Status.QUEUED, Status.STARTED -> DownloadProgressDisplay.Waiting
        Status.PROGRESS -> DownloadProgressDisplay.Active
        Status.SUCCESS, Status.CANCELLED, Status.FAILED, Status.PAUSED, Status.DEFAULT -> DownloadProgressDisplay.Resting
    }

internal enum class DownloadQueueFilter {
    ALL,
    DOWNLOADING,
    FAILED,
    COMPLETED,
    ;

    fun matches(status: Status): Boolean =
        when (this) {
            ALL -> true
            DOWNLOADING ->
                when (status) {
                    Status.QUEUED, Status.STARTED, Status.PROGRESS, Status.PAUSED -> true
                    else -> false
                }
            FAILED -> status == Status.FAILED
            COMPLETED -> status == Status.SUCCESS
        }

    fun matches(item: DownloadModel): Boolean = matches(item.status)
}

internal fun queueCounts(downloads: List<DownloadModel>): Map<DownloadQueueFilter, Int> =
    queueStatusCounts(downloads.map(DownloadModel::status))

internal fun queueStatusCounts(statuses: List<Status>): Map<DownloadQueueFilter, Int> =
    DownloadQueueFilter.entries.associateWith { filter -> statuses.count(filter::matches) }

internal fun DownloadModel.taskTitle(context: Context): String {
    val illust =
        try {
            gson.decodeFromString<IllustD>(metaData)
        } catch (_: SerializationException) {
            null
        }
    val title = illust?.title?.takeIf(String::isNotBlank) ?: fileName
    return illust?.takeIf { it.part >= 0 }?.let { context.getString(R.string.download_page_title, title, it.part) } ?: title
}

internal fun DownloadModel.taskStatusLine(context: Context): String =
    formatDownloadStatusLine(
        status = status,
        progress = progress,
        total = total,
        speedInBytePerMs = speedInBytePerMs,
        queued = context.getString(R.string.download_status_queued),
        paused = context.getString(R.string.download_status_paused, progress),
        failed =
            if (failureReason.isBlank()) {
                context.getString(R.string.download_status_failed_default)
            } else {
                context.getString(R.string.download_status_failed, failureReason)
            },
        completed =
            if (status == Status.SUCCESS && lastModified > 0) {
                val flags =
                    if (DateUtils.isToday(lastModified)) {
                        DateUtils.FORMAT_SHOW_TIME
                    } else {
                        DateUtils.FORMAT_SHOW_DATE or
                            DateUtils.FORMAT_ABBREV_MONTH
                    }
                DateUtils.formatDateTime(context, lastModified, flags)
            } else {
                context.getString(R.string.download_status_completed)
            },
        eta = { seconds ->
            val minutes = seconds / 60
            val hours = minutes / 60
            when {
                seconds < 60 -> context.getString(R.string.download_eta_seconds, seconds)
                minutes < 3 -> context.getString(R.string.download_eta_minutes_seconds, minutes, seconds % 60)
                minutes < 60 -> context.getString(R.string.download_eta_minutes, minutes)
                minutes < 300 -> context.getString(R.string.download_eta_hours_minutes, hours, minutes % 60)
                else -> context.getString(R.string.download_eta_hours, hours)
            }
        },
    )

internal fun formatDownloadStatusLine(
    status: Status,
    progress: Int,
    total: Long,
    speedInBytePerMs: Float,
    queued: String,
    paused: String,
    failed: String,
    completed: String,
    eta: (Int) -> String,
): String {
    val size = if (total > 0) formatDownloadSize(total) else ""
    return when (status) {
        Status.QUEUED, Status.STARTED, Status.DEFAULT -> statusParts(queued, size)
        Status.PROGRESS -> {
            val speed = if (speedInBytePerMs > 0f) formatDownloadSpeed(speedInBytePerMs) else ""
            val remaining =
                if (speedInBytePerMs > 0f &&
                    total > 0
                ) {
                    val remainingBytes = total * ((100 - progress) / 100.0)
                    eta(ceil(remainingBytes / (speedInBytePerMs * 1000)).toInt())
                } else {
                    ""
                }
            statusParts("$progress%", size, speed, remaining)
        }
        Status.PAUSED -> statusParts(paused, size)
        // How far a failed download got tells whether retrying resumes it or starts over.
        Status.FAILED, Status.CANCELLED -> statusParts(failed, if (total > 0 || progress > 0) "$progress%" else "", size)
        Status.SUCCESS -> statusParts(size, completed)
    }
}

private fun statusParts(vararg parts: String) = parts.filter(String::isNotBlank).joinToString(" · ")

private fun formatDownloadSize(bytes: Long): String = formatDownloadValue(bytes.toDouble(), "B")

private fun formatDownloadSpeed(bytesPerMs: Float): String = formatDownloadValue(bytesPerMs * 1000.0, "B/s")

private fun formatDownloadValue(
    value: Double,
    baseUnit: String,
): String {
    val units = if (baseUnit == "B") listOf("B", "KB", "MB", "GB") else listOf("B/s", "KB/s", "MB/s", "GB/s")
    var scaled = value
    var unitIndex = 0
    while (scaled >= 500 && unitIndex < units.lastIndex) {
        scaled /= 1024
        unitIndex++
    }
    val formatted =
        java.text.NumberFormat
            .getNumberInstance(Locale.getDefault())
            .apply {
                minimumFractionDigits = 2
                maximumFractionDigits = 2
            }.format(scaled)
    return "$formatted ${units[unitIndex]}"
}

private val Status.actionIcon: Int?
    get() =
        when (this) {
            Status.QUEUED, Status.STARTED, Status.PROGRESS -> R.drawable.ic_download_pause
            Status.PAUSED -> R.drawable.ic_download_resume
            Status.FAILED -> R.drawable.ic_download_retry
            Status.SUCCESS, Status.CANCELLED, Status.DEFAULT -> null
        }

private val Status.actionLabel: Int
    get() =
        when (this) {
            Status.QUEUED, Status.STARTED, Status.PROGRESS -> R.string.download_action_pause
            Status.PAUSED -> R.string.download_action_resume
            Status.FAILED -> R.string.download_action_retry
            Status.SUCCESS, Status.CANCELLED, Status.DEFAULT -> R.string.download_action_pause
        }
