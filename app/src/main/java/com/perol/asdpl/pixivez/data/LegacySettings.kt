package com.perol.asdpl.pixivez.data

import androidx.core.content.edit
import com.perol.asdpl.pixivez.feature.download.DownloadFolderSplit

// Keys of 2.3.0 and earlier that no current setting reads.
private const val COLLECT_MODE = "CollectMode"
private const val ARTIST_FOLDERS = "needcreatefold"
private const val AUTO_LOAD_RELATED = "AutoLoadRelatedIllust"
private const val DOWNLOAD_TOAST = "ShowDownloadToast"
private const val STORE_PATH = "storepath1"

/**
 * Carries the settings of 2.3.0 and earlier whose key or meaning changed over to the current settings, then removes
 * the old keys. A current setting the user has set since keeps its value. Runs at launch and after a settings restore,
 * and does nothing once the old keys are gone. The old download path is kept until a download folder is picked; see
 * [legacyDownloadPath].
 */
internal fun AppSettings.migrateLegacySettings() {
    val old = preferences.all

    fun unset(vararg keys: String) = keys.none(preferences::contains)
    when (old[COLLECT_MODE]) {
        // "Download also bookmarks" on the list's download button.
        "1" -> if (unset(AppSettings.DOWNLOAD_ALSO_BOOKMARKS)) downloadAlsoBookmarks = true
        // A tap bookmarks, downloads and follows; a long press opens the work.
        "2" ->
            if (unset(AppSettings.LIST_TAP_ACTION, AppSettings.LIST_LONG_PRESS_ACTION)) {
                listTapAction = WorkAction.BookmarkDownloadFollow
                listLongPressAction = WorkAction.Open
            }
    }
    if (old[ARTIST_FOLDERS] == true && unset(AppSettings.DOWNLOAD_FOLDER_SPLIT)) {
        downloadFolderSplit = DownloadFolderSplit.ARTIST
    }
    if (old[AUTO_LOAD_RELATED] == false && unset(AppSettings.RELATED_AUTO_LOAD)) {
        relatedAutoLoad = RelatedAutoLoad.Off
    }
    // One switch covered the toasts for a queued and for a saved download.
    if (old[DOWNLOAD_TOAST] == false && unset(AppSettings.REMIND_DOWNLOAD_QUEUED, AppSettings.REMIND_DOWNLOAD_SAVED)) {
        remindDownloadQueued = false
        remindDownloadSaved = false
    }
    val stale = listOf(COLLECT_MODE, ARTIST_FOLDERS, AUTO_LOAD_RELATED, DOWNLOAD_TOAST).filter(old::containsKey)
    if (stale.isNotEmpty()) preferences.edit { stale.forEach(::remove) }
}

/**
 * The file path 2.3.0 and earlier saved downloads into, if the user changed it there. The folder picker opens at it
 * until a download folder is picked.
 */
internal val AppSettings.legacyDownloadPath: String? get() = preferences.getString(STORE_PATH, null)

internal fun AppSettings.forgetLegacyDownloadPath() = preferences.edit { remove(STORE_PATH) }
