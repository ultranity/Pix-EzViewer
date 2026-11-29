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

package com.perol.asdpl.pixivez.feature.settings

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.illust.actionLabel
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.launch

class SettingsFragment : PreferenceFragmentCompat() {
    private val backup = BackupSettings(this) { promptProcessRestart(Snackbar.LENGTH_INDEFINITE) }
    private val storage = StorageSettings(this)
    private val network = NetworkSettings(this)
    private val launcherIcon = LauncherIconSettings(this)
    private val info = SettingsInfo(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        backup.restoreState(savedInstanceState)
        super.onCreate(savedInstanceState)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        backup.saveState(outState)
    }

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        appSettings.initializeMainPreferences()
        addPreferencesFromResource(R.xml.pref_settings)
        findPreference<Preference>("card_style_screen")!!.setOnPreferenceClickListener {
            FragmentActivity.start(requireContext(), "CardStyle")
            true
        }
        bindGeneralPreferences()
        backup.bind()
        storage.bind()
        network.bind()
        launcherIcon.bind()
        info.bind()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        storage.observeSummaries()
        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                appSettings.restrictSanityChanges.collect { sanity ->
                    findPreference<SeekBarPreference>(AppSettings.RESTRICT_SANITY)!!.value = sanity
                }
            }
        }
    }

    private fun bindWorkAction(
        key: String,
        actions: List<WorkAction>,
        selected: WorkAction,
    ) {
        findPreference<ListPreference>(key)!!.apply {
            entries = actions.map { getString(it.actionLabel) }.toTypedArray()
            entryValues = actions.map { it.name }.toTypedArray()
            value = selected.name
        }
    }

    private fun bindGeneralPreferences() {
        listValue(AppSettings.FIRST_PAGE, appSettings.firstPage)
        listValue(AppSettings.IMAGE_QUALITY, appSettings.imageQuality)
        listValue(AppSettings.DOWNLOAD_QUALITY, appSettings.downloadQuality)
        findPreference<ListPreference>("language")!!.apply {
            value = AppCompatDelegate.getApplicationLocales()[0]?.toLanguageTag().orEmpty()
            setOnPreferenceChangeListener { _, selected ->
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(selected as String))
                true
            }
        }
        bindWorkAction(AppSettings.LIST_TAP_ACTION, WorkAction.tapActions, appSettings.listTapAction)
        bindWorkAction(AppSettings.LIST_LONG_PRESS_ACTION, WorkAction.longPressActions, appSettings.listLongPressAction)
        switchValue(AppSettings.DOWNLOAD_ALSO_BOOKMARKS, appSettings.downloadAlsoBookmarks)
        switchValue(AppSettings.BOOKMARK_ALSO_FOLLOWS, appSettings.bookmarkAlsoFollows)
        switchValue(AppSettings.SHOW_QUICK_ACTION, appSettings.showQuickAction)
        switchValue(AppSettings.ADULT_CONTENT, appSettings.adultContent).setOnPreferenceChangeListener { _, _ ->
            promptActivityRecreation()
            true
        }
        switchValue(AppSettings.RESUME_TASKS, appSettings.resumeUnfinishedTask).setOnPreferenceChangeListener { _, _ ->
            Toasty.show(R.string.needtorestart, context = requireContext())
            true
        }
        switchValue(AppSettings.CHECK_CLIPBOARD, appSettings.checkClipboard)
        switchValue(AppSettings.SHOW_DOWNLOAD_TOAST, appSettings.showDownloadToast)
        switchValue(AppSettings.DOWNLOAD_PROGRESS_NOTIFICATION, appSettings.showDownloadProgressNotification)
        switchValue(AppSettings.LOAD_RELATED, appSettings.loadRelatedIllust)
        switchValue(AppSettings.ARTIST_FOLDER, appSettings.separateArtistFolder)
        switchValue(AppSettings.RESTRICT_FOLDER, appSettings.restrictFolder)
        switchValue(AppSettings.R18_PRIVATE, appSettings.privateAdultBookmarks)
        switchValue(AppSettings.CRASH_REPORT, appSettings.crashReport)
        findPreference<SeekBarPreference>(AppSettings.RESTRICT_SANITY)!!.apply {
            val account = AppDataRepo.accountState.value as? AccountState.Ready
            if (account != null) max = account.user.x_restrict + 6
            value = appSettings.restrictSanity
            setOnPreferenceChangeListener { _, newValue ->
                appSettings.restrictSanity = newValue as Int
                true
            }
        }
    }
}

internal fun PreferenceFragmentCompat.switchValue(
    key: String,
    checked: Boolean,
) = findPreference<SwitchPreferenceCompat>(key)!!.apply { isChecked = checked }

internal fun PreferenceFragmentCompat.listValue(
    key: String,
    selected: Int,
) = findPreference<ListPreference>(key)!!.apply { value = selected.toString() }

internal fun PreferenceFragmentCompat.promptProcessRestart(duration: Int = Snackbar.LENGTH_SHORT) {
    Snackbar
        .make(requireView(), getString(R.string.needtorestart), duration)
        .setAction(R.string.restart_now) {
            val context = requireContext().applicationContext
            context.packageManager
                .getLaunchIntentForPackage(context.packageName)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ?.let(context::startActivity)
            Runtime.getRuntime().exit(0)
        }.show()
}

internal fun PreferenceFragmentCompat.promptActivityRecreation(message: Int = R.string.needtorestart) {
    Snackbar
        .make(requireView(), getString(message), Snackbar.LENGTH_SHORT)
        .setAction(R.string.restart_now) { PxEZApp.ActivityCollector.recreate() }
        .show()
}
