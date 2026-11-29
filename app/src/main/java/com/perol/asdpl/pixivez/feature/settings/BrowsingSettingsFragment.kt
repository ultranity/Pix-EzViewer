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

import android.os.Bundle
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.RelatedAutoLoad
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.illust.workActionText
import kotlinx.coroutines.launch

class BrowsingSettingsFragment : PreferenceFragmentCompat() {
    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        setPreferencesFromResource(R.xml.pref_browsing, rootKey)
        listValue(AppSettings.FIRST_PAGE, appSettings.firstPage)
        listValue(AppSettings.IMAGE_QUALITY, appSettings.imageQuality)
        bindWorkAction(AppSettings.LIST_TAP_ACTION, WorkAction.tapActions, appSettings.listTapAction)
        bindWorkAction(AppSettings.LIST_LONG_PRESS_ACTION, WorkAction.longPressActions, appSettings.listLongPressAction)
        switchValue(AppSettings.DOWNLOAD_ALSO_BOOKMARKS, appSettings.downloadAlsoBookmarks)
        switchValue(AppSettings.BOOKMARK_ALSO_FOLLOWS, appSettings.bookmarkAlsoFollows)
        switchValue(AppSettings.DETAIL_IGNORES_LINKED_ACTIONS, appSettings.detailIgnoresLinkedActions)
        switchValue(AppSettings.SHOW_QUICK_ACTION, appSettings.showQuickAction)
        switchValue(AppSettings.ADULT_CONTENT, appSettings.adultContent).setOnPreferenceChangeListener { _, _ ->
            promptActivityRecreation()
            true
        }
        switchValue(AppSettings.CHECK_CLIPBOARD, appSettings.checkClipboard)
        switchValue(AppSettings.REMIND_DOWNLOAD_QUEUED, appSettings.remindDownloadQueued)
        switchValue(AppSettings.REMIND_DOWNLOAD_SAVED, appSettings.remindDownloadSaved)
        switchValue(AppSettings.REMIND_BOOKMARK, appSettings.remindBookmark)
        switchValue(AppSettings.REMIND_FOLLOW, appSettings.remindFollow)
        switchValue(AppSettings.REMIND_CLIPBOARD, appSettings.remindClipboard)
        switchValue(AppSettings.REMIND_COMMENT, appSettings.remindComment)
        findPreference<ListPreference>(AppSettings.RELATED_AUTO_LOAD)!!.apply {
            entries = RelatedAutoLoad.entries.map { getString(it.label) }.toTypedArray()
            entryValues = RelatedAutoLoad.entries.map { it.name }.toTypedArray()
            value = appSettings.relatedAutoLoad.name
        }
        switchValue(AppSettings.R18_PRIVATE, appSettings.privateAdultBookmarks)
        switchValue(AppSettings.PICTURE_STATUS_BAR, appSettings.showPictureStatusBar)
        switchValue(AppSettings.PICTURE_ACTION_BAR, appSettings.showPictureActionBar)
        listOf(
            switchValue(AppSettings.REFRESH_TAB, appSettings.refreshTab),
            switchValue(AppSettings.BANNER_AUTO_LOOP, appSettings.bannerAutoLoop),
        ).forEach {
            it.setOnPreferenceChangeListener { _, _ ->
                promptActivityRecreation()
                true
            }
        }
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

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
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
            entries = actions.map { requireContext().workActionText(it) }.toTypedArray()
            entryValues = actions.map { it.name }.toTypedArray()
            value = selected.name
        }
    }
}

private val RelatedAutoLoad.label: Int
    get() =
        when (this) {
            RelatedAutoLoad.Off -> R.string.related_auto_load_off
            RelatedAutoLoad.FirstPage -> R.string.related_auto_load_first_page
            RelatedAutoLoad.All -> R.string.related_auto_load_all
        }
