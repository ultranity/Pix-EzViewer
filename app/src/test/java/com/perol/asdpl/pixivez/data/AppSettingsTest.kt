package com.perol.asdpl.pixivez.data

import android.content.SharedPreferences
import com.perol.asdpl.pixivez.data.backup.startupSnapshot
import com.perol.asdpl.pixivez.feature.download.DownloadFolderSplit
import com.perol.asdpl.pixivez.networks.DnsMode
import com.perol.asdpl.pixivez.networks.SniMode
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppSettingsTest {
    @Test
    fun defaultsMatchExistingSettingsAndPreferenceScreenDefaults() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)

        assertEquals(WorkAction.Open, settings.listTapAction)
        assertEquals(WorkAction.Details, settings.listLongPressAction)
        assertFalse(settings.downloadAlsoBookmarks)
        assertFalse(settings.bookmarkAlsoFollows)
        assertTrue(settings.detailIgnoresLinkedActions)
        assertFalse(settings.showQuickAction)
        assertTrue(settings.privateAdultBookmarks)
        assertFalse(settings.restrictFolder)
        assertEquals("xRestrict/", settings.restrictFolderPath)
        assertEquals(8, settings.restrictSanity)
        assertEquals("#", settings.tagSeparator)
        assertEquals("{illustid}({userid}_{name})_{title}_[{tags}]_{part}{type}", settings.saveFormat)
        assertEquals(-1, settings.nightMode)
        assertTrue(settings.crashReport)
        assertTrue(settings.resumeUnfinishedTask)
        assertEquals(4, settings.simultaneousDownloads)
        assertEquals(DownloadFolderSplit.NONE, settings.downloadFolderSplit)
        assertEquals(2, settings.downloadQuality)
        assertEquals(0, settings.imageQuality)
        assertFalse(settings.adultContent)
        assertEquals(RelatedAutoLoad.All, settings.relatedAutoLoad)
        assertTrue(settings.dynamicColor)
        assertTrue(settings.harmonizeColor)
        assertEquals(-16738310, settings.seedColor)
        assertEquals("1", settings.colorTheme)
        assertFalse(settings.refreshTab)
        assertEquals(0, settings.firstPage)
        assertTrue(settings.bannerAutoLoop)
        assertFalse(settings.showPictureActionBar)
        assertFalse(settings.showPictureStatusBar)
        assertFalse(settings.checkClipboard)
        assertEquals("", settings.lastClipboard)
        assertFalse(settings.novelMode)
        assertEquals(16f, settings.novelTextSize)
        assertEquals(0, settings.novelBackground)
        assertEquals(1.4f, settings.novelLineSpacing)
        assertNull(settings.novelProgressJson)
        assertFalse(settings.downloadNotificationRequested)
        assertFalse(settings.downloadFilterExplained)
        assertEquals(0L, settings.lastUpdateCheck)
        assertEquals(DnsMode.SYSTEM, settings.dnsMode)
        assertEquals(SniMode.ECH, settings.sniMode)
        assertTrue(settings.verifyCertificates)
        assertEquals("pixiv.me", settings.replacementSniHost)
        assertEquals("https://1dot1dot1dot1.cloudflare-dns.com", settings.dohProvider)
        assertNull(settings.directApiIps)
        assertTrue(settings.shuffleImageIps)
        assertNull(settings.customImageIps)
        assertFalse(settings.imageMirrorEnabled)
        assertEquals("i.pximg.net", settings.imageMirrorHost)
        assertEquals("{host}/{params}", settings.imageMirrorFormat)
        assertNull(settings.storageRoot)
        assertNull(settings.imageManagerDirectory)
        assertEquals(settings.saveFormat, settings.imageManagerSaveFormat)
        assertEquals(settings.tagSeparator, settings.imageManagerTagSeparator)
        assertEquals(0, settings.selectedAccountIndex)
        assertFalse(settings.firstInfoSeen)
        assertNull(settings.lastSupportPromptAt)
        assertNull(settings.supportDownloadCount)

        settings.initializeMainPreferences()
        settings.initializeThemePreferences()
        assertEquals(7, settings.restrictSanity)
        assertFalse(settings.bannerAutoLoop)
        assertTrue(settings.showPictureActionBar)
    }

    @Test
    fun legacyOneTapModeBecomesTheListTapAction() {
        val preferences = MemoryPreferences().apply { edit().putString("CollectMode", "2").apply() }
        val settings = AppSettings(preferences)

        settings.migrateLegacySettings()

        assertEquals(WorkAction.BookmarkDownloadFollow, settings.listTapAction)
        assertEquals(WorkAction.Open, settings.listLongPressAction)
        assertFalse(settings.downloadAlsoBookmarks)
        assertFalse(preferences.contains("CollectMode"))
    }

    @Test
    fun legacySettingsCarryOverUnlessSetSince() {
        val preferences =
            MemoryPreferences().apply {
                edit()
                    .putString("CollectMode", "1")
                    .putBoolean("needcreatefold", true)
                    .putBoolean("AutoLoadRelatedIllust", false)
                    .putBoolean("ShowDownloadToast", false)
                    .putString("storepath1", "/storage/emulated/0/Pictures/PxEz")
                    .putString(AppSettings.RELATED_AUTO_LOAD, RelatedAutoLoad.FirstPage.name)
                    .apply()
            }
        val settings = AppSettings(preferences)

        settings.migrateLegacySettings()

        assertTrue(settings.downloadAlsoBookmarks)
        assertEquals(WorkAction.Open, settings.listTapAction)
        assertEquals(DownloadFolderSplit.ARTIST, settings.downloadFolderSplit)
        assertEquals(RelatedAutoLoad.FirstPage, settings.relatedAutoLoad)
        assertFalse(settings.remindDownloadQueued)
        assertFalse(settings.remindDownloadSaved)
        for (key in listOf("CollectMode", "needcreatefold", "AutoLoadRelatedIllust", "ShowDownloadToast")) {
            assertFalse(key, preferences.contains(key))
        }
        // The old path stays for the folder picker until a download folder is picked.
        assertEquals("/storage/emulated/0/Pictures/PxEz", settings.legacyDownloadPath)
        settings.forgetLegacyDownloadPath()
        assertNull(settings.legacyDownloadPath)
    }

    @Test
    fun legacyDefaultsChangeNothing() {
        val preferences =
            MemoryPreferences().apply {
                edit()
                    .putString("CollectMode", "0")
                    .putBoolean("needcreatefold", false)
                    .putBoolean("AutoLoadRelatedIllust", true)
                    .putBoolean("ShowDownloadToast", true)
                    .apply()
            }
        val settings = AppSettings(preferences)

        settings.migrateLegacySettings()

        assertTrue(preferences.all.isEmpty())
    }

    @Test
    fun allRemindersAreEnabledByDefault() {
        val settings = AppSettings(MemoryPreferences())
        assertTrue(settings.remindDownloadQueued)
        assertTrue(settings.remindDownloadSaved)
        assertTrue(settings.remindBookmark)
        assertTrue(settings.remindFollow)
        assertTrue(settings.remindClipboard)
        assertTrue(settings.remindComment)
    }

    @Test
    fun eachReminderFollowsOnlyItsOwnPersistedSetting() {
        val switches =
            mapOf(
                FeedbackKind.DownloadQueued to AppSettings::remindDownloadQueued,
                FeedbackKind.DownloadSaved to AppSettings::remindDownloadSaved,
                FeedbackKind.Bookmark to AppSettings::remindBookmark,
                FeedbackKind.Follow to AppSettings::remindFollow,
                FeedbackKind.Clipboard to AppSettings::remindClipboard,
                FeedbackKind.Comment to AppSettings::remindComment,
            )
        assertEquals(FeedbackKind.entries.toSet(), switches.keys)
        for ((changedKind, setting) in switches) {
            val preferences = MemoryPreferences()
            val settings = AppSettings(preferences)
            setting.set(settings, false)
            val reloaded = AppSettings(preferences)
            for (kind in FeedbackKind.entries) {
                assertEquals("$kind with $changedKind off", kind != changedKind, kind.isEnabled(reloaded))
            }
            setting.set(settings, true)
            assertTrue(changedKind.isEnabled(reloaded))
        }
    }

    @Test
    fun propertiesRoundTripTheirSharedPreferencesTypes() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)

        settings.relatedAutoLoad = RelatedAutoLoad.All
        settings.restrictSanity = 4
        settings.novelTextSize = 19.5f
        settings.lastUpdateCheck = 123456789L
        settings.lastClipboard = "clipboard"
        settings.novelProgressJson = "{}"
        assertEquals("{}", settings.novelProgressJson)
        settings.novelProgressJson = null
        settings.lastSupportPromptAt = 0L
        assertEquals(0L, settings.lastSupportPromptAt)
        settings.lastSupportPromptAt = null
        assertNull(settings.lastSupportPromptAt)
        settings.dnsMode = DnsMode.DIRECT
        settings.sniMode = SniMode.REPLACE
        settings.replacementSniHost = "  example.org  "
        settings.dohProvider = ""

        assertEquals(RelatedAutoLoad.All, AppSettings(preferences).relatedAutoLoad)
        assertEquals("All", preferences.getString("related_auto_load", null))
        assertEquals(4, preferences.getInt("restrictSanity", 0))
        assertEquals(19.5f, preferences.getFloat("novel_text_size", 0f))
        assertEquals(123456789L, preferences.getLong("last_check_update", 0))
        assertEquals("clipboard", preferences.getString("lastclip2", null))
        assertNull(preferences.getString("novel_progress", null))
        assertEquals("direct", preferences.getString("apiDnsMode", null))
        assertEquals(DnsMode.DIRECT, settings.dnsMode)
        assertEquals("replace", preferences.getString("apiSniMode", null))
        assertEquals(SniMode.REPLACE, settings.sniMode)
        assertEquals("example.org", settings.replacementSniHost)
        assertEquals("https://1dot1dot1dot1.cloudflare-dns.com", settings.dohProvider)
    }

    @Test
    fun workActionsPersistIndependentlyAndStayObservable() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)

        settings.listTapAction = WorkAction.Download
        settings.listLongPressAction = WorkAction.Select
        settings.downloadAlsoBookmarks = true
        settings.bookmarkAlsoFollows = true
        settings.showQuickAction = true

        val reopened = AppSettings(preferences)
        assertEquals(WorkAction.Download, reopened.listTapActionState.value)
        assertEquals(WorkAction.Select, reopened.listLongPressAction)
        assertTrue(reopened.downloadAlsoBookmarks)
        assertTrue(reopened.bookmarkAlsoFollows)
        assertTrue(reopened.showQuickActionState.value)

        preferences.edit().putString(AppSettings.LIST_TAP_ACTION, WorkAction.Bookmark.name).apply()
        preferences.edit().putBoolean(AppSettings.SHOW_QUICK_ACTION, false).apply()
        assertEquals(WorkAction.Bookmark, settings.listTapActionState.value)
        assertFalse(settings.showQuickActionState.value)
        assertEquals(WorkAction.Select, settings.listLongPressAction)
    }

    @Test
    fun namingOverridesFollowSharedDefaultsAndGroupedWrites() {
        val settings = AppSettings(MemoryPreferences())
        settings.setDownloadNaming("new-format", "~")

        assertEquals("new-format", settings.imageManagerSaveFormat)
        assertEquals("~", settings.imageManagerTagSeparator)

        settings.setImageManagerNaming("manager-format", "_")
        assertEquals("manager-format", settings.imageManagerSaveFormat)
        assertEquals("_", settings.imageManagerTagSeparator)
        assertEquals("new-format", settings.saveFormat)
        assertEquals("~", settings.tagSeparator)
    }

    @Test
    fun groupedNetworkAndThemeWritesRoundTrip() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)
        settings.saveNetworkConfig(
            DnsMode.DOH,
            SniMode.PLAIN,
            "  ",
            false,
            false,
            "192.0.2.1",
            true,
            "cdn.example",
            "{host}/{params}",
        )
        settings.setThemeColor("Blue", 0x123456)

        assertEquals(DnsMode.DOH, settings.dnsMode)
        assertEquals(SniMode.PLAIN, settings.sniMode)
        assertEquals("https://1dot1dot1dot1.cloudflare-dns.com", settings.dohProvider)
        assertFalse(settings.verifyCertificates)
        assertFalse(settings.shuffleImageIps)
        assertEquals("192.0.2.1", settings.customImageIps)
        assertTrue(settings.imageMirrorEnabled)
        assertEquals("cdn.example", settings.imageMirrorHost)
        assertEquals("Blue", settings.colorTheme)
        assertEquals(0x123456, settings.seedColor)
    }

    @Test
    fun storageFolderPreferencesAndDnsCacheRetainTheirNativeTypes() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)
        settings.saveStorageFolder(downloadRoot = true, uri = "content://downloads")
        settings.saveStorageFolder(downloadRoot = false, uri = "content://images")
        assertEquals("content://downloads", settings.storageRoot)
        assertEquals("content://images", settings.imageManagerDirectory)
        settings.saveStorageFolder(downloadRoot = true, uri = null)
        assertNull(settings.storageRoot)
        assertEquals("content://images", settings.imageManagerDirectory)

        assertNull(settings.readImageDnsCache("i.pximg.net"))
        settings.writeImageDnsCache("i.pximg.net", 12L, "192.0.2.1")
        assertEquals(AppSettings.ImageDnsCache(12L, "192.0.2.1"), settings.readImageDnsCache("i.pximg.net"))
        assertEquals(12L, preferences.getLong("imageDns.i.pximg.net.at", 0L))
        assertNull(settings.readImageDnsCache("s.pximg.net"))
    }

    @Test
    fun backupOnlyRequiresProcessRestartWhenStartupSettingsChange() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)
        val before = settings.startupSnapshot()
        preferences
            .edit()
            .putString("qualityDownload", "1")
            .putString("dark_mode", "2")
            .apply()
        assertEquals(before, settings.startupSnapshot())

        preferences.edit().putString("apiDnsMode", "direct").apply()
        assertEquals(before.copy(dns = DnsMode.DIRECT), settings.startupSnapshot())
        preferences.edit().putBoolean("crashreport", false).apply()
        assertEquals(before.copy(dns = DnsMode.DIRECT, crashReport = false), settings.startupSnapshot())
    }

    @Test
    fun downloadProgressNotificationsDefaultToEnabledAndObserveTheSwitch() =
        runTest {
            val preferences = MemoryPreferences()
            val settings = AppSettings(preferences)
            val values = mutableListOf<Boolean>()
            val collection =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    settings.downloadProgressNotificationChanges.take(2).toList(values)
                }

            assertTrue(settings.showDownloadProgressNotification)
            preferences.edit().putBoolean(AppSettings.DOWNLOAD_PROGRESS_NOTIFICATION, false).apply()
            collection.join()

            assertEquals(listOf(true, false), values)
            assertFalse(AppSettings(preferences).showDownloadProgressNotification)
        }

    @Test
    fun cardStylePublishesAndPersistsAsOneSetting() {
        val preferences = MemoryPreferences()
        val settings = AppSettings(preferences)
        assertEquals(CardStyle(), settings.cardStyle.value)

        val style =
            CardStyle(
                avatarVisible = false,
                avatarPosition = CardPosition(0.38f, 0.76f),
                avatarOpacity = 71,
                avatarSize = CardSize.LARGE,
                avatarRadius = 0.35f,
                avatarDocked = true,
                bookmarkVisible = false,
                bookmarkPosition = CardPosition(0.71f, 0.29f),
                bookmarkOpacity = 29,
                bookmarkSize = CardSize.SMALL,
                bookmarkRadius = 0.2f,
                titleVisible = true,
                authorVisible = true,
                badgePosition = CardPosition(0.8f, 0.2f),
                badgeVisible = false,
                badgeOpacity = 66,
                badgeSize = CardSize.LARGE,
                badgeRadius = 0.4f,
            )
        settings.setCardStyle(style)

        assertEquals(style, settings.cardStyle.value)
        assertEquals(style, AppSettings(preferences).cardStyle.value)
    }

    @Test
    fun oldAndUnknownCardStyleValuesUseCurrentDefaults() {
        val preferences = MemoryPreferences()
        preferences
            .edit()
            .putString(
                "card_style",
                """{"avatarVisible":true,"avatarPosition":{"x":0,"y":0},"avatarSize":"FUTURE_SIZE","downloadStyle":"DONE_ONLY","obsolete":true}""",
            ).apply()

        assertEquals(CardStyle(avatarPosition = CardPosition(0f, 0f)), AppSettings(preferences).cardStyle.value)
    }

    @Test
    fun invalidCardOpacityAndRadiusValuesUseDefaults() {
        val preferences = MemoryPreferences()
        preferences
            .edit()
            .putString(
                "card_style",
                """{"avatarOpacity":101,"avatarRadius":1.5,"bookmarkOpacity":0,"bookmarkRadius":-0.1,"badgeOpacity":-5,"badgeRadius":NaN}""",
            ).apply()

        assertEquals(CardStyle(), AppSettings(preferences).cardStyle.value)
    }

    @Test
    fun nonFiniteCardPositionsUseDefaultPlacement() {
        val preferences = MemoryPreferences()
        preferences
            .edit()
            .putString(
                "card_style",
                """{"avatarPosition":{"x":NaN,"y":0},"bookmarkPosition":{"x":1,"y":Infinity},"badgePosition":{"x":0,"y":NaN}}""",
            ).apply()

        assertEquals(CardStyle(), AppSettings(preferences).cardStyle.value)
    }

    @Test
    fun listFiltersKeepTheirDefaultsAndPersistIndependentlyByList() {
        val settings = AppSettings(MemoryPreferences())
        val filter = settings.listFilter("ranking")
        assertEquals(7, filter.localSanity)
        assertFalse(filter.showBlocked)
        assertTrue(filter.showBookmarked && filter.showNotBookmarked)
        assertTrue(filter.showDownloaded && filter.showNotDownloaded)
        assertTrue(filter.showIllust && filter.showManga && filter.showUgoira)
        assertTrue(filter.showFollowed && filter.showNotFollowed)
        assertTrue(filter.showAI && filter.showNotAI)
        assertTrue(filter.showPrivate && filter.showPublic)

        filter.showManga = false
        settings.saveListFilter("ranking", filter)

        assertEquals(filter, settings.listFilter("ranking"))
        assertEquals(ListFilterSettings(), settings.listFilter("search"))
    }

    @Test
    fun settingFlowsEmitInitialAndExternalPreferenceChangesThenUnregister() =
        runTest {
            val preferences = MemoryPreferences()
            val settings = AppSettings(preferences)
            val values = mutableListOf<String>()
            val collection =
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    settings.restrictFolderPathChanges.take(2).toList(values)
                }

            assertEquals(listOf("xRestrict/"), values)
            preferences.edit().putString("R18FolderPath", "custom/").apply()
            collection.join()

            assertEquals(listOf("xRestrict/", "custom/"), values)
            assertEquals(1, preferences.listenerCount)
        }
}

private class MemoryPreferences : SharedPreferences {
    private val values = mutableMapOf<String, Any?>()
    private val listeners = mutableSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()
    val listenerCount get() = listeners.size

    override fun getAll(): MutableMap<String, *> = values.toMutableMap()

    override fun getString(
        key: String,
        defValue: String?,
    ): String? = values[key] as? String ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(
        key: String,
        defValues: MutableSet<String>?,
    ): MutableSet<String>? = (values[key] as? Set<String>)?.toMutableSet() ?: defValues

    override fun getInt(
        key: String,
        defValue: Int,
    ): Int = values[key] as? Int ?: defValue

    override fun getLong(
        key: String,
        defValue: Long,
    ): Long = values[key] as? Long ?: defValue

    override fun getFloat(
        key: String,
        defValue: Float,
    ): Float = values[key] as? Float ?: defValue

    override fun getBoolean(
        key: String,
        defValue: Boolean,
    ): Boolean = values[key] as? Boolean ?: defValue

    override fun contains(key: String): Boolean = key in values

    override fun edit(): SharedPreferences.Editor = MemoryEditor()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners += listener
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners -= listener
    }

    private inner class MemoryEditor : SharedPreferences.Editor {
        private val updates = mutableMapOf<String, Any?>()
        private val removals = mutableSetOf<String>()
        private var clear = false

        override fun putString(
            key: String,
            value: String?,
        ): SharedPreferences.Editor = update(key, value)

        override fun putStringSet(
            key: String,
            values: MutableSet<String>?,
        ): SharedPreferences.Editor = update(key, values?.toSet())

        override fun putInt(
            key: String,
            value: Int,
        ): SharedPreferences.Editor = update(key, value)

        override fun putLong(
            key: String,
            value: Long,
        ): SharedPreferences.Editor = update(key, value)

        override fun putFloat(
            key: String,
            value: Float,
        ): SharedPreferences.Editor = update(key, value)

        override fun putBoolean(
            key: String,
            value: Boolean,
        ): SharedPreferences.Editor = update(key, value)

        override fun remove(key: String): SharedPreferences.Editor =
            apply {
                updates.remove(key)
                removals += key
            }

        override fun clear(): SharedPreferences.Editor = apply { clear = true }

        override fun commit(): Boolean {
            val changed = (if (clear) values.keys.toSet() else emptySet()) + removals + updates.keys
            if (clear) values.clear()
            removals.forEach(values::remove)
            updates.forEach { (key, value) ->
                if (value == null) values.remove(key) else values[key] = value
            }
            changed.forEach { key -> listeners.toList().forEach { it.onSharedPreferenceChanged(this@MemoryPreferences, key) } }
            return true
        }

        override fun apply() {
            commit()
        }

        private fun update(
            key: String,
            value: Any?,
        ): SharedPreferences.Editor =
            apply {
                removals.remove(key)
                updates[key] = value
            }
    }
}
