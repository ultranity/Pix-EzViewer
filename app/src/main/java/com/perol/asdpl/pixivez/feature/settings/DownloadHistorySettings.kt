package com.perol.asdpl.pixivez.feature.settings

import android.net.Uri
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.download.DownloadHistory
import com.perol.asdpl.pixivez.feature.download.FileUtil
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Imports download history from a folder's file names, and clears it. */
internal class DownloadHistorySettings(
    private val fragment: PreferenceFragmentCompat,
) {
    // One-shot access: the picked folder is read once, so no persistable permission is taken.
    private val pickFolder =
        fragment.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(::import) }

    fun bind() {
        fragment.findPreference<Preference>(IMPORT)!!.setOnPreferenceClickListener {
            pickFolder.launch(Storage.root.value)
            true
        }
        fragment.findPreference<Preference>(CLEAR)!!.setOnPreferenceClickListener {
            MaterialDialogs(fragment.requireContext()).show {
                setTitle(R.string.clear_download_history)
                setMessage(R.string.download_history_clear_confirmation)
                cancelButton()
                confirmButton(R.string.clear_download_history) { _, _ -> clear() }
            }
            true
        }
    }

    private fun import(folder: Uri) {
        val view = fragment.requireView()
        // The scan can take a while on large folders; it finishes even if the user leaves the page.
        PxEZApp.instance.applicationScope.launch {
            val message =
                try {
                    val added = FileUtil.importHistory(folder)
                    view.resources.getQuantityString(R.plurals.download_history_imported, added, added)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Timber.tag("DownloadHistory").e(e, "Cannot import download history")
                    view.context.getString(R.string.download_files_folder_unavailable)
                }
            withContext(Dispatchers.Main) { view.showSnackbar(message) }
        }
    }

    private fun clear() {
        val view = fragment.requireView()
        PxEZApp.instance.applicationScope.launch {
            DownloadHistory.clear()
            withContext(Dispatchers.Main) { view.showSnackbar(view.context.getString(R.string.download_history_cleared)) }
        }
    }

    private fun View.showSnackbar(message: String) {
        if (isAttachedToWindow) Snackbar.make(this, message, Snackbar.LENGTH_SHORT).show()
    }

    private companion object {
        const val IMPORT = "import_download_history"
        const val CLEAR = "clear_download_history"
    }
}
