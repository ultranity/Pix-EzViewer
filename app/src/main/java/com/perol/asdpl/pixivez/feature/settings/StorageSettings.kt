package com.perol.asdpl.pixivez.feature.settings

import android.content.DialogInterface
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreferenceCompat
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.getInputField
import com.perol.asdpl.pixivez.ui.common.dialog.setInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import timber.log.Timber
import java.io.IOException

internal class StorageSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    private val pickStorageRoot =
        fragment.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            Timber.tag("Storage").i("download folder picked: %s", uri)
            uri ?: return@registerForActivityResult
            fragment.lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Storage.setRoot(uri)
                } catch (e: SecurityException) {
                    val message = "storage root rejected"
                    Timber.tag("Settings").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                } catch (e: IOException) {
                    val message = "storage root unavailable"
                    Timber.tag("Settings").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                }
            }
        }

    fun bind() {
        fragment.findPreference<Preference>(AppSettings.STORAGE_ROOT)!!.setOnPreferenceClickListener {
            pickStorageRoot.launch(Storage.root.value)
            true
        }
        fragment.findPreference<Preference>(AppSettings.SAVE_FORMAT)!!.setOnPreferenceClickListener {
            showSaveFormatDialog(
                fragment.requireContext(),
                fragment.viewLifecycleOwner,
                appSettings.saveFormat,
                appSettings.tagSeparator,
            ) { format, separator -> appSettings.setDownloadNaming(format, separator) }
            true
        }
        fragment.findPreference<SwitchPreferenceCompat>(AppSettings.RESTRICT_FOLDER)!!.setOnPreferenceClickListener {
            if (appSettings.restrictFolder) showRestrictedFolderDialog()
            true
        }
    }

    fun observeSummaries() {
        val owner = fragment.viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch(Dispatchers.IO) { Storage.revalidate() }
                launch {
                    Storage.root.collect {
                        fragment.findPreference<Preference>(AppSettings.STORAGE_ROOT)!!.summary =
                            Storage.displayPath ?: fragment.getString(R.string.download_folder_not_set)
                    }
                }
                launch {
                    appSettings.restrictFolderPathChanges.collect {
                        fragment.findPreference<Preference>(AppSettings.RESTRICT_FOLDER)!!.summary = it
                    }
                }
                launch {
                    appSettings.saveFormatChanges.collect {
                        fragment.findPreference<Preference>(AppSettings.SAVE_FORMAT)!!.summary = it
                    }
                }
            }
        }
    }

    private fun showRestrictedFolderDialog() {
        MaterialDialogs(fragment.requireContext()).show(fragment.viewLifecycleOwner) {
            setTitle(R.string.block_tag)
            setMessage(R.string.R18_folder)
            setInput(showIME = true) {
                hint = AppSettings.DEFAULT_RESTRICT_FOLDER_PATH
                editText!!.apply {
                    setSingleLine()
                    setText(appSettings.restrictFolderPath)
                    setSelection(length())
                }
            }
            onShow { dialog ->
                val saveButton = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                val input = getInputField(dialog)
                saveButton.isEnabled = input.length() > 0
                input.addTextChangedListener { saveButton.isEnabled = !it.isNullOrEmpty() }
            }
            confirmButton(R.string.save) { dialog, _ ->
                val path = normalizeRestrictFolderPath(getInputField(dialog).text.toString())
                appSettings.restrictFolderPath = path
            }
            cancelButton()
        }
    }
}

internal fun normalizeRestrictFolderPath(text: String): String =
    if (text.isBlank()) {
        AppSettings.DEFAULT_RESTRICT_FOLDER_PATH
    } else {
        text.removePrefix("/").removeSuffix("/") + "/"
    }
