package com.perol.asdpl.pixivez.ui.manager

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.Menu
import android.view.MenuItem
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.list.listItems
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.databinding.ActivityDownloadManagerBinding
import com.perol.asdpl.pixivez.databinding.DialogDownloadConfigBinding
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.parsePictureName
import com.perol.asdpl.pixivez.services.IllustD
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.services.Works
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString

class DownloadManagerActivity : RinkActivity() {

    private lateinit var binding: ActivityDownloadManagerBinding
    private lateinit var downloadTaskAdapter: DownloadTaskAdapter
    private val ketch by lazy { PxEZApp.instance.ketch }

    private val formats = listOf("URL", "FILE", "INFO")
    private var exportFormat = 0
    private val exportLogLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            uri?.let { exportLog(it, exportFormat) }
        }
    private val importLogLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(::showImportDialog)
        }

    internal class KetchDiffCallback : DiffUtil.ItemCallback<DownloadModel>() {
        override fun areItemsTheSame(oldItem: DownloadModel, newItem: DownloadModel): Boolean {
            return oldItem.id == newItem.id
        }

        override fun areContentsTheSame(oldItem: DownloadModel, newItem: DownloadModel): Boolean {
            return (oldItem == newItem)
        }

    }
    override fun applyContentInsets(content: View) {
        applySafeContentInsets(content, binding.progressList)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        downloadTaskAdapter = DownloadTaskAdapter()
        downloadTaskAdapter.setDiffCallback(KetchDiffCallback())
        binding.progressList.apply {
            adapter = downloadTaskAdapter
            layoutManager = LinearLayoutManager(context)
        }
        binding.downloadlistrefreshlayout.setOnRefreshListener {
            // refreshList() //TODO: fix list refresh
            lifecycleScope.launch {
                ketch.getDownloadModelByStatus(Status.FAILED).forEach {
                    ketch.resume(it.id)
                }
                binding.downloadlistrefreshlayout.isRefreshing = false
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ketch.observeDownloads().flowOn(Dispatchers.IO).collect {
                    downloadTaskAdapter.setDiffNewData(it.asReversed().toMutableList())
                    binding.progress.text = getString(
                        R.string.fractional,
                        it.count { it.status != Status.SUCCESS }, it.size
                    )
                }
            }
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_download_manager, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_settings -> {
                val configDialog = DialogDownloadConfigBinding.inflate(layoutInflater)
                configDialog.spinnerMaxTaskNum.setSelection(
                    PxEZApp.instance.pre.getString(
                        "max_task_num",
                        "2"
                    )!!.toInt() - 1
                )
                configDialog.spinnerThreadNum.setSelection(
                    PxEZApp.instance.pre.getString(
                        "thread_num",
                        "2"
                    )!!.toInt() - 1
                )
                MaterialDialogs(this).show {
                    setTitle(R.string.task_setting)
                    setView(configDialog.root)
                    cancelButton()
                    confirmButton { _, _ ->
                        //TODO: set ketch download thread config
                    }
                }
            }

            R.id.action_resume -> {
                withDownloadRoot {
                    PxEZApp.instance.resumeAllDownloads()
                }
            }

            R.id.action_cancel -> {
                MaterialDialogs(this).show {
                    setMessage(R.string.all_cancel)
                    confirmButton { _, _ ->
                        PxEZApp.instance.applicationScope.launch {
                            PxEZApp.instance.clearAllDownloads()
                        }
                    }
                }
            }

            R.id.action_finished_cancel -> {
                PxEZApp.instance.applicationScope.launch {
                    PxEZApp.instance.clearCommittedDownloads()
                }
            }

            R.id.action_stop -> {
                ketch.pauseAll()
            }

            R.id.action_restart -> {
                PxEZApp.ActivityCollector.recreate()
            }

            R.id.action_export -> {
                showExportDialog()
            }

            R.id.action_import -> {
                importLogLauncher.launch(arrayOf("text/*", "application/octet-stream"))
            }
        }
        return true
    }

    @SuppressLint("CheckResult")
    private fun showExportDialog() = MaterialDialog(this).show {
        listItems(items = formats) { _, index, _ ->
            exportFormat = index
            exportLogLauncher.launch("download.log")
        }
    }

    private fun exportLog(uri: Uri, format: Int) = CoroutineScope(Dispatchers.IO).launch {
        contentResolver.openOutputStream(uri, "wt")!!.writer().use { writer ->
            ketch.getAllDownloads().forEach {
                when (format) {
                    0 -> {
                        writer.appendLine(it.fileName)
                        writer.appendLine(it.url)
                        writer.appendLine(it.metaData)
                    }

                    1 -> {
                        writer.appendLine(it.url.substringAfterLast("/"))
                    }

                    2 -> {
                        writer.appendLine(gson.encodeToString(it))
                    }
                }
            }
        }
    }

    private fun showImportDialog(uri: Uri) {
        lifecycleScope.launch {
            val lines = try {
                withContext(Dispatchers.IO) {
                    contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readLines() }
                }
            } catch (e: Exception) {
                CrashHandler.instance.e("DownloadManager", "read import failed", e, toast = true)
                return@launch
            }
            MaterialDialog(this@DownloadManagerActivity).show {
                listItems(items = formats) { _, index, _ ->
                    withDownloadRoot {
                        when (index) {
                            0 -> lines.chunked(3).forEach { record ->
                                val illust = gson.decodeFromString<IllustD>(record[2])
                                PxEZApp.instance.enqueueRecorded(
                                    record[1],
                                    record[0],
                                    illust.id.toString(),
                                    record[2]
                                )
                            }

                            1 -> lines.forEach { filename ->
                                val parsed = parsePictureName(filename) ?: return@forEach
                                Works.imgD(parsed.pid, parsed.part ?: 0)
                            }

                            2 -> lines.forEach { line ->
                                PxEZApp.instance.enqueueRecorded(
                                    gson.decodeFromString<DownloadModel>(line)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(
                Intent(
                    context,
                    DownloadManagerActivity::class.java
                ).setAction("DownMgr.start")
            )
        }
    }
}
