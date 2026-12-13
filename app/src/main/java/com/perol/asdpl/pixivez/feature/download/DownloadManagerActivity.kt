package com.perol.asdpl.pixivez.feature.download

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.format.DateUtils
import android.text.style.ForegroundColorSpan
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.MenuItemCompat
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.tabs.TabLayout
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.databinding.ActivityDownloadManagerBinding
import com.perol.asdpl.pixivez.databinding.SheetDownloadTaskBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.settings.SettingsActivity
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.smartScrollToTop
import com.perol.asdpl.pixivez.util.ClipBoardUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.google.android.material.R as MaterialR

class DownloadManagerActivity : RinkActivity() {
    enum class Tab { QUEUE, FILES }

    private lateinit var binding: ActivityDownloadManagerBinding
    private lateinit var taskAdapter: DownloadTaskAdapter
    private lateinit var chips: Map<DownloadQueueFilter, Chip>
    private lateinit var queueTab: TabLayout.Tab
    private lateinit var filesTab: TabLayout.Tab
    private val removals: DownloadRemovals by viewModels()
    private val app get() = PxEZApp.instance

    private data class QueueSnapshot(
        val downloads: List<DownloadModel>,
        val filter: DownloadQueueFilter,
        val counts: Map<DownloadQueueFilter, Int>,
        val visible: List<DownloadModel>,
        val unfinished: Int,
    )

    private var tab = Tab.QUEUE
    private var filter = DownloadQueueFilter.ALL
    private val selectedFilter = MutableStateFlow(DownloadQueueFilter.ALL)
    private var downloads: List<DownloadModel> = emptyList()
    private var lastUnfinishedCount = -1
    private var undoSnackbar: Snackbar? = null
    private var exportFormat = DownloadLogFormat.URL

    private val exportLogLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            uri?.let { writeDownloadLog(it, exportFormat) }
        }

    private val importLogLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let { showLogFormats { format -> readDownloadLog(it, format) } }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDownloadManagerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        filter = savedInstanceState?.getString(STATE_FILTER)?.let(DownloadQueueFilter::valueOf) ?: DownloadQueueFilter.ALL
        selectedFilter.value = filter
        exportFormat = savedInstanceState?.getString(STATE_LOG_FORMAT)?.let(DownloadLogFormat::valueOf) ?: DownloadLogFormat.URL
        taskAdapter = DownloadTaskAdapter(::openWork, ::showTaskSheet, ::toggleTask)
        binding.progressList.apply {
            adapter = taskAdapter
            layoutManager = LinearLayoutManager(context)
        }
        binding.downloadRefresh.apply {
            setOnChildScrollUpCallback { _, _ -> binding.progressList.canScrollVertically(-1) }
            setColorSchemeColors(MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary))
            setProgressBackgroundColorSchemeColor(MaterialColors.getColor(this, MaterialR.attr.colorSurfaceContainerHigh))
            setOnRefreshListener { retryFailed(pullToRefresh = true) }
        }

        setupFilters()
        setupToolbar()
        queueTab = binding.downloadTabs.newTab().setText(R.string.download_queue_tab)
        filesTab = binding.downloadTabs.newTab().setText(R.string.download_files_tab)
        binding.downloadTabs.addTab(queueTab)
        binding.downloadTabs.addTab(filesTab)
        binding.downloadTabs.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(selected: TabLayout.Tab) = showTab(Tab.entries[selected.position])

                override fun onTabUnselected(unselected: TabLayout.Tab) = Unit

                override fun onTabReselected(reselected: TabLayout.Tab) {
                    if (Tab.entries[reselected.position] == Tab.QUEUE) {
                        binding.progressList.smartScrollToTop()
                    }
                }
            },
        )
        val initialTab = Tab.entries[(savedInstanceState ?: intent.extras)?.getInt(STATE_TAB) ?: Tab.QUEUE.ordinal]
        binding.downloadTabs.selectTab(binding.downloadTabs.getTabAt(initialTab.ordinal))
        showTab(initialTab)

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(DownloadQueues.tasks, removals.hiddenIds, selectedFilter) { records, hidden, activeFilter ->
                    val visibleAll = records.asReversed().filterNot { it.id in hidden }
                    QueueSnapshot(
                        downloads = visibleAll,
                        filter = activeFilter,
                        counts = queueCounts(visibleAll),
                        visible = visibleAll.filter(activeFilter::matches),
                        unfinished = visibleAll.count { it.status != Status.SUCCESS },
                    )
                }.flowOn(Dispatchers.Default).collect { snapshot ->
                    downloads = snapshot.downloads
                    renderQueue(snapshot)
                }
            }
        }
        removals.pending?.let(::showUndo)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt(STATE_TAB, tab.ordinal)
        outState.putString(STATE_FILTER, filter.name)
        outState.putString(STATE_LOG_FORMAT, exportFormat.name)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        val snackbar = undoSnackbar
        undoSnackbar = null
        snackbar?.dismiss()
        super.onDestroy()
    }

    private fun showTab(selected: Tab) {
        tab = selected
        binding.downloadQueue.isVisible = selected == Tab.QUEUE
        binding.downloadFilesHost.isVisible = selected == Tab.FILES
        if (selected == Tab.FILES && supportFragmentManager.findFragmentById(R.id.download_files_host) == null) {
            supportFragmentManager.commitNow {
                add(R.id.download_files_host, DownloadsFilesFragment())
            }
        }
        (supportFragmentManager.findFragmentById(R.id.download_files_host) as? DownloadsFilesFragment)
            ?.onTabSelected(selected == Tab.FILES)
        updateToolbar()
    }

    internal fun updateFilesCount(count: Int) {
        filesTab.text = getString(R.string.download_with_count, getString(R.string.download_files_tab), count)
    }

    private fun setupFilters() {
        chips =
            filterLabels.mapValues { (_, label) ->
                (layoutInflater.inflate(R.layout.item_download_filter, binding.downloadFilters, false) as Chip).apply {
                    id = View.generateViewId()
                    isCheckable = true
                    text = getString(label)
                    binding.downloadFilters.addView(this)
                }
            }
        binding.downloadFilters.check(chips.getValue(filter).id)
        binding.downloadFilters.setOnCheckedStateChangeListener { group, checkedIds ->
            group.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            filter = chips.entries.single { it.value.id == checkedIds.single() }.key
            selectedFilter.value = filter
            binding.progressList.smartScrollToTop()
        }
    }

    private fun setupToolbar() {
        binding.toolbar.setNavigationContentDescription(androidx.appcompat.R.string.abc_action_bar_up_description)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.toolbar.inflateMenu(R.menu.menu_download_manager)
        val clearItem = binding.toolbar.menu.findItem(R.id.download_clear_queue)
        clearItem.title =
            SpannableString(clearItem.title).apply {
                val color = MaterialColors.getColor(binding.toolbar, androidx.appcompat.R.attr.colorError)
                setSpan(ForegroundColorSpan(color), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        binding.toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.download_toggle_all -> toggleAll()
                R.id.download_remove_finished -> removeFinished()
                R.id.action_export ->
                    showLogFormats { format ->
                        exportFormat = format
                        exportLogLauncher.launch("download.log")
                    }
                R.id.action_import -> importLogLauncher.launch(arrayOf("text/*", "application/octet-stream"))
                R.id.download_settings ->
                    startActivity(Intent(this, SettingsActivity::class.java).putExtra(SettingsActivity.EXTRA_GROUP, "downloads"))
                R.id.download_clear_queue ->
                    MaterialDialogs(this).show {
                        setTitle(R.string.download_clear_queue)
                        setMessage(R.string.download_clear_confirmation)
                        cancelButton()
                        confirmButton(R.string.download_clear_queue) { _, _ ->
                            val pendingRemoval = removals.finish()
                            undoSnackbar?.dismiss()
                            app.applicationScope.launch {
                                pendingRemoval?.join()
                                DownloadQueues.removeAll()
                            }
                        }
                    }
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
    }

    private fun updateToolbar() {
        val isQueue = tab == Tab.QUEUE
        val running = downloads.any { it.status.isActive }
        val paused = downloads.any { it.status == Status.PAUSED }
        val menu = binding.toolbar.menu
        menu.findItem(R.id.download_toggle_all).apply {
            isVisible = isQueue && (running || paused)
            val label = getString(if (running) R.string.download_pause_all else R.string.download_resume_all)
            if (title != label || icon == null) {
                title = label
                setIcon(if (running) R.drawable.ic_download_pause else R.drawable.ic_download_resume)
                MenuItemCompat.setIconTintList(
                    this,
                    ColorStateList.valueOf(MaterialColors.getColor(binding.toolbar, MaterialR.attr.colorOnSurfaceVariant)),
                )
                MenuItemCompat.setContentDescription(this, title)
            }
        }
        menu.findItem(R.id.download_remove_finished).isVisible = isQueue
        menu.findItem(R.id.action_export).isVisible = isQueue
        menu.findItem(R.id.action_import).isVisible = isQueue
        menu.findItem(R.id.download_clear_queue).isVisible = isQueue
    }

    private fun renderQueue(snapshot: QueueSnapshot) {
        val activeFilter = snapshot.filter
        for ((chipFilter, chip) in chips) {
            val label =
                getString(
                    R.string.download_with_count,
                    getString(filterLabels.getValue(chipFilter)),
                    snapshot.counts.getValue(chipFilter),
                )
            if (chip.text != label) chip.text = label
        }
        val visible = snapshot.visible
        taskAdapter.submitList(visible)
        binding.queueEmpty.isVisible = visible.isEmpty()
        binding.queueEmptyMessage.setText(
            if (activeFilter == DownloadQueueFilter.ALL) R.string.download_empty_queue else R.string.download_empty_filter,
        )
        val bulkAction = binding.downloadBulkAction
        bulkAction.isVisible = visible.isNotEmpty() && activeFilter in setOf(DownloadQueueFilter.FAILED, DownloadQueueFilter.COMPLETED)
        if (bulkAction.isVisible) {
            val failed = activeFilter == DownloadQueueFilter.FAILED
            bulkAction.setText(if (failed) R.string.download_retry_all else R.string.download_remove_finished)
            bulkAction.setIconResource(if (failed) R.drawable.ic_download_retry else R.drawable.ic_action_del)
            bulkAction.setOnClickListener { if (failed) retryFailed() else removeFinished() }
        }
        val unfinished = snapshot.unfinished
        if (unfinished != lastUnfinishedCount) {
            lastUnfinishedCount = unfinished
            queueTab.orCreateBadge.apply {
                isVisible = unfinished > 0
                backgroundColor = MaterialColors.getColor(binding.downloadTabs, androidx.appcompat.R.attr.colorPrimary)
                badgeTextColor = MaterialColors.getColor(binding.downloadTabs, MaterialR.attr.colorOnPrimary)
                number = unfinished
            }
        }
        updateToolbar()
    }

    private fun retryFailed(pullToRefresh: Boolean = false) {
        val failed = downloads.filter { it.status == Status.FAILED }
        if (pullToRefresh) binding.downloadRefresh.isRefreshing = false
        if (failed.isNotEmpty()) {
            binding.progressList.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            withDownloadRoot { failed.forEach { DownloadQueues.retry(it) } }
        }
    }

    private fun toggleAll() {
        binding.toolbar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val running = downloads.filter { it.status.isActive }
        if (running.isNotEmpty()) {
            app.applicationScope.launch { running.forEach { DownloadQueues.pause(it) } }
        } else {
            val paused = downloads.filter { it.status == Status.PAUSED }
            withDownloadRoot { paused.forEach { DownloadQueues.resume(it) } }
        }
    }

    private fun toggleTask(task: DownloadModel) {
        val latest = downloads.firstOrNull { it.id == task.id } ?: return
        binding.progressList.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        when (latest.status) {
            Status.QUEUED, Status.STARTED, Status.PROGRESS -> app.applicationScope.launch { DownloadQueues.pause(latest) }
            Status.PAUSED -> withDownloadRoot { DownloadQueues.resume(latest) }
            Status.FAILED, Status.CANCELLED, Status.DEFAULT -> withDownloadRoot { DownloadQueues.retry(latest) }
            Status.SUCCESS -> withDownloadRoot { DownloadQueues.downloadAgain(latest) }
        }
    }

    private fun openWork(task: DownloadModel) {
        val id = task.workId() ?: return
        PictureActivity.start(this, id)
    }

    private fun showTaskSheet(task: DownloadModel) {
        val sheet = BottomSheetDialog(this)
        val content = SheetDownloadTaskBinding.inflate(layoutInflater)
        content.taskSheetTitle.text = task.taskTitle(this)
        content.taskSheetStatus.text = task.taskStatusLine(this)
        if (task.status == Status.FAILED) {
            content.taskSheetStatus.setTextColor(MaterialColors.getColor(content.root, androidx.appcompat.R.attr.colorError))
        }
        content.taskSheetDetails.text = task.detailLines().joinToString("\n")

        fun addAction(
            @StringRes text: Int,
            @DrawableRes icon: Int,
            action: () -> Unit,
        ) {
            val button = layoutInflater.inflate(R.layout.item_download_action, content.taskActions, false) as MaterialButton
            button.setText(text)
            button.setIconResource(icon)
            button.setOnClickListener {
                sheet.dismiss()
                action()
            }
            content.taskActions.addView(button)
        }

        if (task.workId() != null) addAction(R.string.download_open_work, R.drawable.ic_gallery) { openWork(task) }
        val (text, icon) =
            when (task.status) {
                Status.QUEUED, Status.STARTED, Status.PROGRESS -> R.string.download_action_pause to R.drawable.ic_download_pause
                Status.PAUSED -> R.string.download_action_resume to R.drawable.ic_download_resume
                Status.SUCCESS -> R.string.download_again to R.drawable.ic_download_retry
                Status.FAILED, Status.CANCELLED, Status.DEFAULT -> R.string.download_action_retry to R.drawable.ic_download_retry
            }
        addAction(text, icon) { toggleTask(task) }
        addAction(R.string.copy_link, R.drawable.ic_content_copy) {
            ClipBoardUtil.putTextIntoClipboard(this, task.url, label = getString(R.string.copy_link))
        }
        addAction(R.string.download_remove_task, R.drawable.ic_action_del) { offerRemoval(listOf(task)) }
        sheet.setContentView(content.root)
        sheet.show()
    }

    private fun removeFinished() {
        lifecycleScope.launch {
            val committed = withContext(Dispatchers.IO) { DownloadQueues.finished() }
            offerRemoval(committed)
        }
    }

    private fun offerRemoval(tasks: List<DownloadModel>) {
        removals.stage(tasks)?.let(::showUndo)
    }

    private fun showUndo(tasks: List<DownloadModel>) {
        val message = resources.getQuantityString(R.plurals.download_removed_tasks, tasks.size, tasks.size)
        val snackbar = Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
        undoSnackbar = snackbar
        snackbar
            .setAction(R.string.undo) { removals.undo(tasks) }
            .addCallback(
                object : Snackbar.Callback() {
                    override fun onDismissed(
                        bar: Snackbar,
                        event: Int,
                    ) {
                        if (undoSnackbar != bar) return
                        undoSnackbar = null
                        removals.finish(tasks)
                    }
                },
            ).show()
    }

    /**
     * Lines under the status: work ID and image host, file name, folder below the download folder, and when the task
     * was added. Title with page, progress, size, error and finish time are in the title and status lines.
     */
    private fun DownloadModel.detailLines(): List<String> {
        val folder = DownloadQueues.folder(this)
        val added =
            DateUtils.formatDateTime(
                this@DownloadManagerActivity,
                timeQueued,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
            )
        return listOf(
            listOfNotNull(workId()?.let { "#$it" }, DownloadQueues.host(this)).joinToString(" · "),
            fileName,
            folder,
            if (timeQueued > 0) getString(R.string.download_queued_at, added) else "",
        ).filter(String::isNotBlank)
    }

    private fun DownloadModel.workId(): Int? =
        try {
            gson.decodeFromString<IllustD>(metaData).id.takeIf { it > 0 }
        } catch (_: IllegalArgumentException) {
            null
        } ?: tag.toIntOrNull()?.takeIf { it > 0 }

    private fun showLogFormats(onSelected: (DownloadLogFormat) -> Unit) =
        MaterialDialogs(this).show {
            setItems(DownloadLogFormat.entries.map { getString(it.label) }.toTypedArray()) { _, index ->
                onSelected(DownloadLogFormat.entries[index])
            }
        }

    companion object {
        private const val STATE_TAB = "download_tab"
        private const val STATE_FILTER = "download_filter"
        private const val STATE_LOG_FORMAT = "download_log_format"
        private val filterLabels =
            mapOf(
                DownloadQueueFilter.ALL to R.string.download_filter_all,
                DownloadQueueFilter.DOWNLOADING to R.string.download_filter_downloading,
                DownloadQueueFilter.FAILED to R.string.download_filter_failed,
                DownloadQueueFilter.COMPLETED to R.string.download_filter_completed,
            )

        fun start(
            context: Context,
            tab: Tab,
        ) {
            context.startActivity(intentFor(context, tab))
        }

        internal fun intentFor(
            context: Context,
            tab: Tab,
        ): Intent = Intent(context, DownloadManagerActivity::class.java).putExtra(STATE_TAB, tab.ordinal)
    }
}
