package com.perol.asdpl.pixivez.ui.settings

import android.net.Uri
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.data.backup.Backup
import com.perol.asdpl.pixivez.data.backup.BackupRestoreResult
import com.perol.asdpl.pixivez.data.backup.BackupSection
import com.perol.asdpl.pixivez.data.backup.UnrecognizedBackupException
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.ThemeUtil
import com.perol.asdpl.pixivez.objects.ToastQ
import com.perol.asdpl.pixivez.services.PxEZApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class BackupSettings(
    private val fragment: PreferenceFragmentCompat,
    private val restart: () -> Unit,
) {
    private var backupIndices = intArrayOf(1)
    private val exportLauncher = fragment.registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri -> uri?.let(::export) }
    private val importLauncher = fragment.registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(::import) }

    fun restoreState(savedInstanceState: Bundle?) {
        savedInstanceState?.getIntArray(STATE_KEY)?.let { backupIndices = it }
    }

    fun saveState(outState: Bundle) {
        outState.putIntArray(STATE_KEY, backupIndices)
    }

    fun bind() {
        fragment.findPreference<Preference>("backup")!!.setOnPreferenceClickListener {
            val sections = fragment.resources.getTextArray(R.array.backup_list)
            val checked = BooleanArray(sections.size) { it in backupIndices }
            MaterialDialogs(fragment.requireContext()).show {
                setTitle(R.string.setting)
                setMultiChoiceItems(sections, checked) { _, index, isChecked ->
                    if (isChecked) {
                        backupIndices += index
                        if (index == BackupSection.ACCOUNTS.ordinal) {
                            MaterialDialogs(fragment.requireContext()).show {
                                setTitle(android.R.string.dialog_alert_title)
                                setMessage(R.string.token_warning)
                                confirmButton(R.string.ok)
                            }
                        }
                    } else {
                        backupIndices = backupIndices.filter { it != index }.toIntArray()
                    }
                }
                confirmButton(R.string.action_export) { _, _ ->
                    if (backupIndices.isNotEmpty()) exportLauncher.launch("PixEzViewer.config")
                }
                setNeutralButton(R.string.action_import) { _, _ ->
                    if (backupIndices.isNotEmpty()) importLauncher.launch(arrayOf("*/*"))
                }
                cancelButton()
            }
            true
        }
    }

    private fun selectedSections() = backupIndices.map { BackupSection.entries[it] }.toSet()

    private fun export(uri: Uri) {
        val sections = selectedSections()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                Backup.export(uri, sections)
                ToastQ.post(R.string.backup_exported)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                CrashHandler.instance.e("Backup", "Export failed", error)
                ToastQ.post(R.string.backup_export_failed)
            }
        }
    }

    private fun import(uri: Uri) {
        val sections = selectedSections()
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            try {
                when (Backup.restore(uri, sections)) {
                    BackupRestoreResult.RESTART_REQUIRED -> {
                        ThemeUtil.resetColor()
                        restart()
                    }
                    BackupRestoreResult.SETTINGS_APPLIED -> {
                        ToastQ.post(R.string.backup_imported)
                        ThemeUtil.resetColor()
                        ThemeUtil.applyNightMode()
                        PxEZApp.ActivityCollector.recreate()
                    }
                    BackupRestoreResult.RESTORED -> ToastQ.post(R.string.backup_imported)
                    BackupRestoreResult.NO_MATCH -> ToastQ.post(R.string.backup_no_match)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: UnrecognizedBackupException) {
                ToastQ.post(R.string.backup_unrecognized)
            } catch (error: Exception) {
                CrashHandler.instance.e("Backup", "Import failed", error)
                ToastQ.post(R.string.backup_import_failed)
            }
        }
    }

    private companion object {
        const val STATE_KEY = "backupIndices"
    }
}
