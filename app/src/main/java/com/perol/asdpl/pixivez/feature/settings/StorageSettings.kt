package com.perol.asdpl.pixivez.feature.settings

import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.os.Build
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
import com.perol.asdpl.pixivez.data.storage.AllFilesAccess
import com.perol.asdpl.pixivez.data.storage.DirectAccess
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.getInputField
import com.perol.asdpl.pixivez.ui.common.dialog.setInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

internal class StorageSettings(
    private val fragment: PreferenceFragmentCompat,
) {
    /** Set while the system picker grants a folder chosen in the app, so that direct file access can be turned off. */
    private var turningOffDirectAccess = false

    private val pickStorageRoot =
        fragment.registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            Timber.tag("Storage").i("download folder picked: %s", uri)
            val turnOff = turningOffDirectAccess
            turningOffDirectAccess = false
            uri ?: return@registerForActivityResult
            fragment.lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Storage.setRoot(uri)
                    if (turnOff) {
                        appSettings.directFileAccess = false
                        Storage.revalidate()
                        withContext(Dispatchers.Main) { directAccess.isChecked = false }
                    }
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

    private val directAccess get() = fragment.findPreference<SwitchPreferenceCompat>(AppSettings.DIRECT_FILE_ACCESS)!!

    // Back from the grant screen or the permission dialog: direct access turns on only if it was granted.
    private val grantAllFilesAccess =
        fragment.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { onGrantResult() }
    private val grantLegacyStorage =
        fragment.registerForActivityResult(ActivityResultContracts.RequestPermission()) { onGrantResult() }

    fun bind() {
        fragment.findPreference<Preference>(AppSettings.STORAGE_ROOT)!!.setOnPreferenceClickListener {
            val localStart = if (Storage.canChooseLocally()) Storage.localPickerStart() else null
            if (localStart != null) chooseLocalRoot(localStart) else pickStorageRoot.launch(Storage.pickerStart())
            true
        }
        directAccess.isVisible = Storage.directAccessAvailable
        directAccess.isChecked = appSettings.directFileAccess
        directAccess.setOnPreferenceChangeListener { _, checked ->
            if (checked == true && !AllFilesAccess.isGranted(fragment.requireContext())) {
                requestAllFilesAccess()
                false
            } else if (checked == false && Storage.root.value != null && !Storage.rootIsGranted()) {
                // A folder chosen in the app has no grant: the system picker grants it before SAF takes over.
                turningOffDirectAccess = true
                pickStorageRoot.launch(Storage.pickerStart())
                false
            } else {
                appSettings.directFileAccess = checked == true
                fragment.lifecycleScope.launch(Dispatchers.IO) { Storage.revalidate() }
                true
            }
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
                    combine(Storage.directAccess, Storage.root) { access, root ->
                        when {
                            root == null -> null
                            access == DirectAccess.NO_PERMISSION -> fragment.getString(R.string.direct_file_access_no_permission)
                            access == DirectAccess.UNSUPPORTED_FOLDER -> fragment.getString(R.string.direct_file_access_unsupported_folder)
                            else -> null
                        }
                    }.collect { directAccess.summary = it }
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

    private fun chooseLocalRoot(start: File) {
        LocalFolderChooser(fragment.requireContext(), fragment.viewLifecycleOwner) { folder ->
            fragment.lifecycleScope.launch(Dispatchers.IO) {
                try {
                    Storage.setLocalRoot(folder)
                } catch (e: IOException) {
                    val message = "storage root unavailable"
                    Timber.tag("Settings").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                }
            }
        }.show(start)
    }

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            grantLegacyStorage.launch(AllFilesAccess.LEGACY_PERMISSION)
            return
        }
        val context = fragment.requireContext()
        try {
            grantAllFilesAccess.launch(AllFilesAccess.grantIntent(context))
        } catch (_: ActivityNotFoundException) {
            // Some systems only offer the list of apps.
            grantAllFilesAccess.launch(AllFilesAccess.grantListIntent())
        }
    }

    private fun onGrantResult() {
        if (!AllFilesAccess.isGranted(fragment.requireContext())) return
        directAccess.isChecked = true
        fragment.lifecycleScope.launch(Dispatchers.IO) { Storage.revalidate() }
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
