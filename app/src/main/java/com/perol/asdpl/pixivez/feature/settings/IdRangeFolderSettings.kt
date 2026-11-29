package com.perol.asdpl.pixivez.feature.settings

import android.os.Build
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.download.DownloadFolderSplit
import com.perol.asdpl.pixivez.feature.download.FileUtil
import com.perol.asdpl.pixivez.feature.download.IdRangeFolders
import com.perol.asdpl.pixivez.feature.download.planIdRangeMoves
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One-shot command that moves root pictures into work-ID folders and switches new downloads to that layout. */
internal class IdRangeFolderSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    private val preference get() = fragment.findPreference<Preference>(KEY)!!

    fun bind() {
        preference.isVisible = false
        preference.setOnPreferenceClickListener {
            confirm()
            true
        }
    }

    /** Shows the action only where documents can be moved: API 24+ and a provider that supports it. */
    fun observe() {
        val owner = fragment.viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Storage.root.collect {
                    preference.isVisible = withContext(Dispatchers.IO) { Storage.supportsMove() }
                }
            }
        }
    }

    private fun confirm() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
        val view = fragment.requireView()
        if (!FileUtil.isIndexReady) {
            Snackbar.make(view, R.string.organize_id_folders_scanning, Snackbar.LENGTH_SHORT).show()
            return
        }
        val moves = planIdRangeMoves(FileUtil.rootFiles())
        if (moves.isEmpty()) {
            Snackbar.make(view, R.string.organize_id_folders_nothing, Snackbar.LENGTH_SHORT).show()
            return
        }
        MaterialDialogs(fragment.requireContext()).show {
            setTitle(R.string.organize_id_folders)
            setMessage(fragment.resources.getQuantityString(R.plurals.organize_id_folders_confirm, moves.size, moves.size))
            cancelButton()
            confirmButton(R.string.organize_id_folders_action) { _, _ ->
                appSettings.downloadFolderSplit = DownloadFolderSplit.ID_RANGE
                fragment.findPreference<ListPreference>(AppSettings.DOWNLOAD_FOLDER_SPLIT)?.value = DownloadFolderSplit.ID_RANGE.toString()
                IdRangeFolders.start(moves)
            }
        }
    }

    private companion object {
        const val KEY = "organize_id_folders"
    }
}
