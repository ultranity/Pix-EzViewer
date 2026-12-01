package com.perol.asdpl.pixivez.feature.download

import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.FragmentDownloadFilesBinding
import com.perol.asdpl.pixivez.databinding.SheetOrganizeFilesBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.settings.showSaveFormatDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.math.max
import kotlin.math.min

private data class FilesPathEntry(
    val uri: android.net.Uri,
    val name: String,
)

class DownloadsFilesFragment : androidx.fragment.app.Fragment() {
    private var _binding: FragmentDownloadFilesBinding? = null
    private val binding get() = _binding!!
    private lateinit var viewModel: ImgManagerViewModel
    private lateinit var filesAdapter: ImgManagerAdapter
    private lateinit var reviewAdapter: RenameReviewAdapter
    private val pathEntries = mutableListOf<FilesPathEntry>()
    private var reviewDialog: BottomSheetDialog? = null
    private var filesTabSelected = false
    private var reviewVisible = false

    private val pickFolder =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri ?: return@registerForActivityResult
            viewLifecycleOwner.lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { Storage.setImageManagerDirectory(uri) }
                } catch (e: SecurityException) {
                    showStorageError("folder rejected", e)
                    return@launch
                }
                val folder = withContext(Dispatchers.IO) { Storage.imageManagerDirectory() }
                if (folder == null) {
                    Toast.makeText(requireContext(), R.string.download_files_folder_unavailable, Toast.LENGTH_LONG).show()
                    return@launch
                }
                pathEntries.clear()
                pathEntries +=
                    FilesPathEntry(
                        folder,
                        withContext(Dispatchers.IO) {
                            Storage.stat(folder)?.name
                                ?: getString(R.string.download_files_folder)
                        },
                    )
                viewModel.browse(folder)
                renderPath()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentDownloadFilesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        viewModel = ViewModelProvider(requireActivity())[ImgManagerViewModel::class.java]
        filesAdapter = ImgManagerAdapter(::openRow)
        reviewAdapter = RenameReviewAdapter { row, checked -> viewModel.setReviewChecked(row.uri, checked) }
        binding.filesGrid.layoutManager = GridLayoutManager(requireContext(), 3)
        binding.filesGrid.adapter = filesAdapter
        binding.reviewList.layoutManager = LinearLayoutManager(requireContext())
        binding.reviewList.adapter = reviewAdapter
        binding.filesPickFolder.setOnClickListener {
            pickFolder.launch(
                viewModel.dir.value?.takeIf {
                    it.scheme ==
                        ContentResolver.SCHEME_CONTENT
                },
            )
        }
        binding.filesOrganize.setOnClickListener(::showOrganizeSheet)
        binding.reviewClose.setOnClickListener(::closeReview)
        binding.reviewCancel.setOnClickListener(::closeReview)
        binding.reviewSelectAll.setOnClickListener {
            val rows = viewModel.review.value
            val check = rows.any { it.newName != it.oldName && !it.checked }
            rows.filter { it.newName != it.oldName }.forEach { viewModel.setReviewChecked(it.uri, check) }
        }
        binding.reviewRename.setOnClickListener {
            viewLifecycleOwner.lifecycleScope.launch {
                viewModel.renameSelected()?.join()
                val renamed = viewModel.renamedCount.value
                if (renamed >
                    0
                ) {
                    Toast
                        .makeText(
                            requireContext(),
                            getString(R.string.download_files_renamed_count, renamed),
                            Toast.LENGTH_SHORT,
                        ).show()
                }
                closeReview()
                viewModel.refresh()
            }
        }
        binding.filesSwipeRefresh.setOnRefreshListener { refreshFiles() }
        backCallback =
            object : OnBackPressedCallback(false) {
                override fun handleOnBackPressed() = closeReview()
            }
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backCallback!!)
        binding.filesPathScroll.isClickable = true
        binding.filesPathScroll.setOnClickListener { launchFolderPicker() }
        renderPath()
        collectState()
        loadInitialDirectory()
    }

    private var backCallback: OnBackPressedCallback? = null

    private fun collectState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.files.collectLatest { rows ->
                        filesAdapter.submitList(rows)
                        (activity as? DownloadManagerActivity)?.updateFilesCount(rows.count { !it.isDirectory })
                        updatePath()
                    }
                }
                launch {
                    viewModel.loading.collectLatest { loading ->
                        // Inline: the folder's last known content stays usable while it is listed again.
                        if (loading) binding.filesLoading.show() else binding.filesLoading.hide()
                        binding.filesOrganize.isEnabled = !loading && !viewModel.editing.value && viewModel.dir.value != null
                    }
                }
                launch {
                    viewModel.editing.collectLatest { editing ->
                        binding.filesOrganize.isEnabled = !editing && !viewModel.loading.value && viewModel.dir.value != null
                    }
                }
                launch {
                    combine(viewModel.editing, viewModel.renaming, viewModel.review, viewModel.scanProgress, ::renderReview).collect()
                }
            }
        }
    }

    private fun renderReview(
        editing: Boolean,
        renaming: Boolean,
        rows: List<RenameReviewRow>,
        progress: Pair<Int, Int>,
    ) {
        val scanning = editing && !renaming
        val (current, total) = progress
        val changed = rows.count { it.oldName != it.newName }
        val selected = rows.count { it.checked && it.oldName != it.newName }
        reviewAdapter.submitList(rows)
        binding.reviewTitle.text =
            if (scanning) getString(R.string.download_files_scanning) else getString(R.string.download_files_selected_count, selected)
        binding.reviewStatus.text =
            if (scanning) {
                getString(R.string.download_files_scan_progress, current, total)
            } else {
                getString(R.string.download_files_review_summary, rows.size, changed, rows.size - changed)
            }
        binding.reviewProgress.isVisible = scanning
        binding.reviewProgress.max = max(total, 1)
        binding.reviewProgress.progress = current
        binding.reviewClose.isEnabled = !renaming
        binding.reviewSelectAll.isEnabled = !editing && changed > 0
        binding.reviewActions.isVisible = !scanning
        binding.reviewCancel.isEnabled = !renaming
        binding.reviewRename.text = getString(R.string.download_files_rename_count, selected)
        binding.reviewRename.isEnabled = !editing && selected > 0
    }

    private fun loadInitialDirectory() {
        if (viewModel.dir.value != null) {
            viewLifecycleOwner.lifecycleScope.launch {
                val current = viewModel.dir.value!!
                if (pathEntries.isEmpty()) {
                    pathEntries +=
                        FilesPathEntry(
                            current,
                            withContext(Dispatchers.IO) {
                                Storage.stat(current)?.name
                                    ?: getString(R.string.download_files_folder)
                            },
                        )
                }
                renderPath()
            }
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val folder = withContext(Dispatchers.IO) { Storage.imageManagerDirectory() ?: Storage.revalidate() }
            if (folder != null) {
                val name = withContext(Dispatchers.IO) { Storage.stat(folder)?.name ?: getString(R.string.download_files_folder) }
                pathEntries.clear()
                pathEntries += FilesPathEntry(folder, name)
                viewModel.browse(folder)
                renderPath()
            }
        }
    }

    private fun updatePath() {
        if (pathEntries.isEmpty()) {
            val uri = viewModel.dir.value ?: return
            pathEntries += FilesPathEntry(uri, getString(R.string.download_files_folder))
        }
        renderPath()
    }

    private fun renderPath() {
        binding.filesBreadcrumbs.removeAllViews()
        if (pathEntries.isEmpty()) {
            addPathButton(getString(R.string.download_files_change_folder), 0)
            return
        }
        pathEntries.forEachIndexed { index, entry ->
            if (index > 0) {
                binding.filesBreadcrumbs.addView(
                    TextView(requireContext()).apply {
                        text = "›"
                        setTextColor(
                            com.google.android.material.color.MaterialColors.getColor(
                                this,
                                com.google.android.material.R.attr.colorOnSurfaceVariant,
                            ),
                        )
                    },
                )
            }
            addPathButton(entry.name, index)
        }
        binding.filesPathScroll.post { binding.filesPathScroll.fullScroll(View.FOCUS_RIGHT) }
    }

    private fun addPathButton(
        label: String,
        index: Int,
    ) {
        val button =
            layoutInflater.inflate(
                R.layout.item_download_breadcrumb,
                binding.filesBreadcrumbs,
                false,
            ) as com.google.android.material.button.MaterialButton
        binding.filesBreadcrumbs.addView(
            button.apply {
                text = label
                setOnClickListener {
                    if (pathEntries.isEmpty() || index >= pathEntries.lastIndex) {
                        launchFolderPicker()
                    } else {
                        val selected = pathEntries[index]
                        val ancestors = pathEntries.take(index).map { it.uri }
                        while (pathEntries.size > index + 1) pathEntries.removeAt(pathEntries.lastIndex)
                        viewModel.browseAt(selected.uri, ancestors)
                        renderPath()
                    }
                }
            },
        )
    }

    private fun openRow(
        row: ImgManagerRow,
        position: Int,
    ) {
        if (row.isDirectory) {
            if (row.name == PARENT) {
                if (pathEntries.size > 1) pathEntries.removeAt(pathEntries.lastIndex)
                viewModel.up()
            } else {
                pathEntries += FilesPathEntry(row.uri, row.name)
                viewModel.open(row.uri)
            }
            renderPath()
            return
        }
        val pid = row.pid
        if (pid == null) {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                ).setDataAndType(Storage.shareableUri(row.uri), "image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
            )
            return
        }
        val items = filesAdapter.currentList
        val start = max(position - 30, 0)
        val works = items.subList(start, min(items.size, start + 60)).mapNotNull { it.pid }
        PictureActivity.start(requireContext(), works.toIntArray(), works.indexOf(pid))
    }

    private fun refreshFiles() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Storage.refreshIndex() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showStorageError("refresh index failed", e)
            } finally {
                binding.filesSwipeRefresh.isRefreshing = false
            }
            viewModel.refresh()
        }
    }

    private fun showOrganizeSheet(view: View) {
        val sheetBinding = SheetOrganizeFilesBinding.inflate(layoutInflater)
        sheetBinding.organizeShortNames.isChecked = true

        fun updateFormat() {
            sheetBinding.organizeFormatSummary.text =
                getString(R.string.download_files_format_summary, viewModel.namingFormat, viewModel.tagSeparator)
        }
        updateFormat()
        val dialog = BottomSheetDialog(requireContext())
        dialog.setContentView(sheetBinding.root)
        sheetBinding.organizeFormat.setOnClickListener {
            showSaveFormatDialog(
                requireContext(),
                viewLifecycleOwner,
                viewModel.namingFormat,
                viewModel.tagSeparator,
            ) { format, separator ->
                appSettings.setImageManagerNaming(format, separator)
                updateFormat()
            }
        }
        sheetBinding.organizeScan.setOnClickListener {
            val direct = sheetBinding.organizeDirectRename.isChecked
            dialog.dismiss()
            binding.filesBrowser.visibility = View.GONE
            binding.filesReview.visibility = View.VISIBLE
            reviewVisible = true
            updateBackCallback()
            viewModel.clearReview()
            viewLifecycleOwner.lifecycleScope.launch {
                val scan = viewModel.scanRename(sheetBinding.organizeShortNames.isChecked)
                scan?.join()
                if (!reviewVisible) return@launch
                if (direct) {
                    val rename = viewModel.renameSelected()
                    rename?.join()
                    val count = viewModel.renamedCount.value
                    if (count >
                        0
                    ) {
                        Toast
                            .makeText(
                                requireContext(),
                                getString(R.string.download_files_renamed_count, count),
                                Toast.LENGTH_SHORT,
                            ).show()
                    }
                    closeReview()
                    viewModel.refresh()
                }
            }
        }
        reviewDialog = dialog
        dialog.show()
    }

    private fun closeReview(view: View? = null) {
        if (viewModel.renaming.value) return
        viewModel.cancelScan()
        reviewVisible = false
        viewModel.clearReview()
        binding.filesReview.visibility = View.GONE
        binding.filesBrowser.visibility = View.VISIBLE
        updateBackCallback()
    }

    fun onTabSelected(isFiles: Boolean) {
        val returningToFiles = isFiles && !filesTabSelected
        filesTabSelected = isFiles
        updateBackCallback()
        if (returningToFiles && view != null && viewModel.dir.value != null && !reviewVisible && !viewModel.editing.value) {
            viewModel.refresh()
        }
    }

    private fun updateBackCallback() {
        backCallback?.isEnabled = filesTabSelected && reviewVisible
    }

    private fun launchFolderPicker() {
        pickFolder.launch(viewModel.dir.value?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT })
    }

    private fun showStorageError(
        message: String,
        error: Exception,
    ) {
        Timber.tag("ImgManager").e(error, message)
        Toast.makeText(requireContext(), "$message${error.message?.let { ": $it" }.orEmpty()}", Toast.LENGTH_LONG).show()
    }

    override fun onDestroyView() {
        reviewDialog?.dismiss()
        backCallback?.remove()
        backCallback = null
        _binding = null
        super.onDestroyView()
    }
}
