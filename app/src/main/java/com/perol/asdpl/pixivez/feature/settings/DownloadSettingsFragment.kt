package com.perol.asdpl.pixivez.feature.settings

import android.os.Bundle
import android.view.View
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.ui.common.Toasty

class DownloadSettingsFragment : PreferenceFragmentCompat() {
    private val storage = StorageSettings(this)
    private val history = DownloadHistorySettings(this)
    private val idRangeFolders = IdRangeFolderSettings(this)

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        setPreferencesFromResource(R.xml.pref_downloads, rootKey)
        listValue(AppSettings.DOWNLOAD_QUALITY, appSettings.downloadQuality)
        listValue(AppSettings.DOWNLOAD_FOLDER_SPLIT, appSettings.downloadFolderSplit)
        switchValue(AppSettings.RESTRICT_FOLDER, appSettings.restrictFolder)
        switchValue(AppSettings.DOWNLOAD_PROGRESS_NOTIFICATION, appSettings.showDownloadProgressNotification)
        findPreference<SeekBarPreference>(AppSettings.SIMULTANEOUS_DOWNLOADS)!!.apply {
            min = AppSettings.SIMULTANEOUS_DOWNLOADS_RANGE.first
            max = AppSettings.SIMULTANEOUS_DOWNLOADS_RANGE.last
            value = appSettings.simultaneousDownloads
        }
        switchValue(AppSettings.RESUME_TASKS, appSettings.resumeUnfinishedTask).setOnPreferenceChangeListener { _, _ ->
            Toasty.show(R.string.needtorestart, context = requireContext())
            true
        }
        storage.bind()
        history.bind()
        idRangeFolders.bind()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        storage.observeSummaries()
        idRangeFolders.observe()
    }
}
