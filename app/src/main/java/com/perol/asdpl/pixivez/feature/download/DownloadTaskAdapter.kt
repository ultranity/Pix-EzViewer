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

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.databinding.ItemDownloadTaskBinding
import com.perol.asdpl.pixivez.feature.download.IllustD
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.launch

@SuppressLint("CheckResult")
class DownloadTaskAdapter : ListAdapter<DownloadModel, DownloadTaskAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ItemDownloadTaskBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: DownloadModel? = null
        val progressWaveAmplitude = binding.progress.waveAmplitude
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        ItemDownloadTaskBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    ).also { holder ->
        holder.binding.root.setOnClickListener { view ->
            val item = holder.item ?: return@setOnClickListener
            if (holder.bindingAdapterPosition == RecyclerView.NO_POSITION) return@setOnClickListener
            val illust = gson.decodeFromString<IllustD>(item.metaData)
            PictureActivity.start(view.context, id = illust.id)
        }
        holder.binding.root.setOnLongClickListener { showTaskActions(it, holder) }
        holder.binding.taskActions.setOnClickListener { showTaskActions(it, holder) }
    }

    private fun showTaskActions(
        view: View,
        holder: Holder,
    ): Boolean {
        val item = holder.item ?: return false
        if (holder.bindingAdapterPosition == RecyclerView.NO_POSITION) return false
        MaterialDialogs(view.context).show {
            setTitle(item.fileName)
            setItems(R.array.download_task_choice) { _, index ->
                when (index) {
                    0 ->
                        MaterialDialogs(context).show {
                            setTitle(item.fileName)
                            setMessage(if (item.status == Status.FAILED) item.failureReason else item.metaData)
                            setPositiveButton(R.string.ok) { _, _ -> }
                        }
                    1 -> view.context.withDownloadRoot { PxEZApp.instance.retryDownload(item) }
                    2 -> PxEZApp.instance.ketch.pause(item.id)
                    3 -> view.context.withDownloadRoot { PxEZApp.instance.resumeDownload(item) }
                    4 -> PxEZApp.instance.applicationScope.launch { PxEZApp.instance.clearDownload(item) }
                }
            }
        }
        return true
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.item = item
        bindProgress(holder, item)
        holder.binding.title.text = item.fileName
        try {
            val illust = gson.decodeFromString<IllustD>(item.metaData)
            holder.binding.title.text = "${illust.title}${illust.pString("_p")}"
        } catch (error: kotlinx.serialization.SerializationException) {
            android.util.Log.w("DownloadTaskAdapter", "Invalid metadata for download ${item.id}", error)
        }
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
        holder.item = null
        super.onViewRecycled(holder)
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
                    if (oldItem.metaData == newItem.metaData && oldItem.fileName == newItem.fileName) {
                        ProgressChanged
                    } else {
                        null
                    }
            }

        private const val MAX_PERCENT = 100
        private const val VALUE_60 = 60
        private const val VALUE_3 = 3
        private const val VALUE_300 = 300
        private const val VALUE_500 = 500
        private const val VALUE_1024 = 1024
        private const val SEC_IN_MILLIS = 1000

        private fun getTimeLeftText(
            speedInBPerMs: Float,
            progressPercent: Int,
            lengthInBytes: Long,
        ): String {
            if (speedInBPerMs == 0F) return ""
            val speedInBPerSecond = speedInBPerMs * SEC_IN_MILLIS
            val bytesLeft =
                (lengthInBytes * (MAX_PERCENT - progressPercent) / MAX_PERCENT).toFloat()

            val secondsLeft = bytesLeft / speedInBPerSecond
            val minutesLeft = secondsLeft / VALUE_60
            val hoursLeft = minutesLeft / VALUE_60

            return when {
                secondsLeft < VALUE_60 -> "%.0f s left".format(secondsLeft)
                minutesLeft < VALUE_3 ->
                    "%.0f mins %.0f s left".format(
                        minutesLeft,
                        secondsLeft % VALUE_60,
                    )

                minutesLeft < VALUE_60 -> "%.0f mins left".format(minutesLeft)
                minutesLeft < VALUE_300 ->
                    "%.0f hrs %.0f mins left".format(
                        hoursLeft,
                        minutesLeft % VALUE_60,
                    )

                else -> "%.0f hrs left".format(hoursLeft)
            }
        }

        private fun getSpeedText(speedInBPerMs: Float): String {
            var value = speedInBPerMs * SEC_IN_MILLIS
            val units = arrayOf("B/s", "KB/s", "MB/s", "GB/s")
            var unitIndex = 0

            while (value >= VALUE_500 && unitIndex < units.size - 1) {
                value /= VALUE_1024
                unitIndex++
            }

            return "%.2f %s".format(value, units[unitIndex])
        }

        private fun getTotalLengthText(lengthInBytes: Long): String {
            var value = lengthInBytes.toFloat()
            val units = arrayOf("B", "KB", "MB", "GB")
            var unitIndex = 0

            while (value >= VALUE_500 && unitIndex < units.size - 1) {
                value /= VALUE_1024
                unitIndex++
            }

            return "%.2f %s".format(value, units[unitIndex])
        }

        private fun getCompleteText(
            status: Status,
            speedInBPerMs: Float,
            progress: Int,
            length: Long,
        ): String {
            if (status != Status.PROGRESS) {
                return status.name
            }
            val timeLeftText = getTimeLeftText(speedInBPerMs, progress, length)
            val speedText = getSpeedText(speedInBPerMs)

            val parts = mutableListOf<String>()

            if (timeLeftText.isNotEmpty()) {
                parts.add(timeLeftText)
            }

            if (speedText.isNotEmpty()) {
                parts.add(speedText)
            }

            return parts.joinToString(", ")
        }
    }

    @SuppressLint("SetTextI18n")
    private fun bindProgress(
        holder: Holder,
        item: DownloadModel,
    ) {
        val binding = holder.binding
        val display = item.status.progressDisplay()
        binding.loadingIndicator.isVisible = display == DownloadProgressDisplay.Waiting
        binding.progress.isVisible = display != DownloadProgressDisplay.Waiting
        binding.progress.waveAmplitude = if (display == DownloadProgressDisplay.Active) holder.progressWaveAmplitude else 0
        binding.progress.progress = item.progress
        binding.progressFont.text =
            item.progress.toString() + "%/" + getTotalLengthText(item.total)
        binding.status.text =
            getCompleteText(
                item.status,
                item.speedInBytePerMs,
                item.progress,
                item.total,
            )
    }
}

internal enum class DownloadProgressDisplay { Waiting, Active, Resting }

internal fun Status.progressDisplay() =
    when (this) {
        Status.QUEUED, Status.STARTED -> DownloadProgressDisplay.Waiting
        Status.PROGRESS -> DownloadProgressDisplay.Active
        Status.SUCCESS, Status.CANCELLED, Status.FAILED, Status.PAUSED, Status.DEFAULT -> DownloadProgressDisplay.Resting
    }
