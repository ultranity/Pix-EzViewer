package com.perol.asdpl.pixivez.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.feature.download.DownloadFolderSplit
import com.perol.asdpl.pixivez.networks.DnsMode
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.networks.SniMode
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable
import java.io.IOException
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

internal val appSettings: AppSettings get() = PxEZApp.instance.settings

internal class AppSettings(
    internal val preferences: SharedPreferences,
) {
    var remindDownloadQueued by boolean(REMIND_DOWNLOAD_QUEUED, true)
    var remindDownloadSaved by boolean(REMIND_DOWNLOAD_SAVED, true)
    var remindBookmark by boolean(REMIND_BOOKMARK, true)
    var remindFollow by boolean(REMIND_FOLLOW, true)
    var remindClipboard by boolean(REMIND_CLIPBOARD, true)
    var remindComment by boolean(REMIND_COMMENT, true)
    var listTapAction by enumValue(LIST_TAP_ACTION, WorkAction.Open)
    var listLongPressAction by enumValue(LIST_LONG_PRESS_ACTION, WorkAction.Details)
    var downloadAlsoBookmarks by boolean(DOWNLOAD_ALSO_BOOKMARKS, false)
    var bookmarkAlsoFollows by boolean(BOOKMARK_ALSO_FOLLOWS, false)
    var detailIgnoresLinkedActions by boolean(DETAIL_IGNORES_LINKED_ACTIONS, false)
    var showQuickAction by boolean(SHOW_QUICK_ACTION, false)
    var showDownloadProgressNotification by boolean(DOWNLOAD_PROGRESS_NOTIFICATION, true)

    private val _listTapActionState = MutableStateFlow(listTapAction)
    val listTapActionState = _listTapActionState.asStateFlow()
    private val _showQuickActionState = MutableStateFlow(showQuickAction)
    val showQuickActionState = _showQuickActionState.asStateFlow()

    private val workActionListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == LIST_TAP_ACTION) _listTapActionState.value = listTapAction
            if (key == null || key == SHOW_QUICK_ACTION) _showQuickActionState.value = showQuickAction
        }

    init {
        preferences.registerOnSharedPreferenceChangeListener(workActionListener)
    }

    var privateAdultBookmarks by boolean(R18_PRIVATE, true)
    var restrictFolder by boolean(RESTRICT_FOLDER, false)
    var restrictFolderPath by text(RESTRICT_FOLDER_PATH, DEFAULT_RESTRICT_FOLDER_PATH)
    var restrictSanity by integer(RESTRICT_SANITY, 8)
    var tagSeparator by text(TAG_SEPARATOR, "#")
    var saveFormat by text(SAVE_FORMAT, "{illustid}({userid}_{name})_{title}_[{tags}]_{part}{type}")
    var nightMode by listInt(NIGHT_MODE, -1)
    var crashReport by boolean(CRASH_REPORT, true)
    var resumeUnfinishedTask by boolean(RESUME_TASKS, true)
    var simultaneousDownloads by binding(
        // Clamped so an imported value cannot stop every download.
        read = { preferences.getInt(SIMULTANEOUS_DOWNLOADS, 3).coerceIn(SIMULTANEOUS_DOWNLOADS_RANGE) },
        write = { preferences.edit { putInt(SIMULTANEOUS_DOWNLOADS, it) } },
    )
    var downloadFolderSplit by listInt(DOWNLOAD_FOLDER_SPLIT, DownloadFolderSplit.NONE)
    var downloadQuality by listInt(DOWNLOAD_QUALITY, 2)
    var imageQuality by listInt(IMAGE_QUALITY, 0)
    var adultContent by boolean(ADULT_CONTENT, false)
    var relatedAutoLoad by enumValue(RELATED_AUTO_LOAD, RelatedAutoLoad.All)

    var dynamicColor by boolean(DYNAMIC_COLOR, true)
    var harmonizeColor by boolean(HARMONIZE_COLOR, true)
    var seedColor by integer(SEED_COLOR, -16738310)
    var colorTheme by text(COLOR_THEME, "1")
    var workHighlightColor by text(WORK_HIGHLIGHT_COLOR, WorkColorChoice.THEME)
    var workBookmarkColor by text(WORK_BOOKMARK_COLOR, WorkColorChoice.THEME)
    var refreshTab by boolean(REFRESH_TAB, false)
    var firstPage by listInt(FIRST_PAGE, 0)
    var bannerAutoLoop by boolean(BANNER_AUTO_LOOP, true)
    var showPictureActionBar by boolean(PICTURE_ACTION_BAR, false)
    var showPictureStatusBar by boolean(PICTURE_STATUS_BAR, false)

    var checkClipboard by boolean(CHECK_CLIPBOARD, false)
    var lastClipboard by text("lastclip2", "")
    var novelMode by binding(
        read = { preferences.getString(MAIN_MODE, "illust") == "novel" },
        write = { preferences.edit { putString(MAIN_MODE, if (it) "novel" else "illust") } },
    )
    var novelTextSize by decimal("novel_text_size", 16f)
    var novelBackground by integer("novel_bg", 0)
    var novelLineSpacing by decimal("novel_line_space", 1.4f)
    var novelProgressJson by nullableText("novel_progress")
    var downloadNotificationRequested by boolean("download_notification_permission_requested", false)
    var downloadFilterExplained by boolean("init_download_filter", false)
    var lastUpdateCheck by long("last_check_update", 0)

    var disabledImageSearchEngines by binding(
        read = { preferences.getStringSet("disabled_image_search_engines", emptySet())!! },
        write = { value -> preferences.edit { putStringSet("disabled_image_search_engines", value) } },
    )
    var sauceNaoApiKey by nullableText("saucenao_api_key")

    var dnsMode by binding(
        read = { DnsMode.fromCode(preferences.getString(DNS_MODE, null)) },
        write = { preferences.edit { putString(DNS_MODE, it.code) } },
    )
    var sniMode by binding(
        read = { SniMode.fromCode(preferences.getString(SNI_MODE, null)) },
        write = { preferences.edit { putString(SNI_MODE, it.code) } },
    )
    var verifyCertificates by boolean(VERIFY_CERTIFICATES, true)
    var replacementSniHost by binding(
        read = { preferences.getString(SNI_HOST, DEFAULT_SNI_HOST)!!.trim().ifBlank { DEFAULT_SNI_HOST } },
        write = { preferences.edit { putString(SNI_HOST, it) } },
    )
    var dohProvider by binding(
        read = { preferences.getString(DOH_PROVIDER, DEFAULT_DOH_PROVIDER)!!.ifBlank { DEFAULT_DOH_PROVIDER } },
        write = { preferences.edit { putString(DOH_PROVIDER, it) } },
    )
    var directApiIps by nullableText(DIRECT_API_IPS)
    var shuffleImageIps by boolean(SHUFFLE_IMAGE_IPS, true)
    var customImageIps by nullableText(CUSTOM_IMAGE_IPS)
    var imageMirrorEnabled by boolean(IMAGE_MIRROR_ENABLED, false)
    var imageMirrorHost by text(IMAGE_MIRROR_HOST, DEFAULT_IMAGE_HOST)
    var imageMirrorFormat by text(IMAGE_MIRROR_FORMAT, DEFAULT_MIRROR_FORMAT)

    val storageRoot by nullableText(STORAGE_ROOT)

    /** The user's storage backend choice: direct file access instead of SAF; see `Storage.directAccess` for the effect. */
    var directFileAccess by boolean(DIRECT_FILE_ACCESS, false)

    /** Size and modification time of the old download record last merged into history, so it is read once. */
    var legacyDownloadLogStamp by nullableText(LEGACY_DOWNLOAD_LOG_STAMP)
    val imageManagerDirectory by nullableText(IMAGE_MANAGER_DIRECTORY)
    private var imageManagerSaveFormatOverride by nullableText(IMAGE_MANAGER_SAVE_FORMAT)
    private var imageManagerTagSeparatorOverride by nullableText(IMAGE_MANAGER_TAG_SEPARATOR)
    val imageManagerSaveFormat get() = imageManagerSaveFormatOverride ?: saveFormat
    val imageManagerTagSeparator get() = imageManagerTagSeparatorOverride ?: tagSeparator

    var selectedAccountIndex by integer(SELECTED_ACCOUNT_INDEX, 0)
    var firstInfoSeen by boolean("firstinfo", false)
    val supportDownloadCount: Int?
        get() =
            if (preferences.contains(SUPPORT_DOWNLOAD_COUNT)) {
                preferences.getInt(SUPPORT_DOWNLOAD_COUNT, 0)
            } else {
                null
            }
    var lastSupportPromptAt by binding<Long?>(
        read = {
            if (preferences.contains(LAST_SUPPORT_PROMPT)) {
                preferences.getLong(LAST_SUPPORT_PROMPT, 0)
            } else {
                null
            }
        },
        write = { value ->
            preferences.edit {
                if (value == null) remove(LAST_SUPPORT_PROMPT) else putLong(LAST_SUPPORT_PROMPT, value)
            }
        },
    )

    private val _cardStyle =
        MutableStateFlow(
            preferences.getString(CARD_STYLE, null)?.let { gson.decodeFromString<CardStyle>(it).sanitized() } ?: CardStyle(),
        )
    val cardStyle = _cardStyle.asStateFlow()

    fun setCardStyle(style: CardStyle) {
        if (style == _cardStyle.value) return
        preferences.edit { putString(CARD_STYLE, gson.encodeToString(style)) }
        _cardStyle.value = style
    }

    val downloadProgressNotificationChanges = changes(DOWNLOAD_PROGRESS_NOTIFICATION) { showDownloadProgressNotification }
    val simultaneousDownloadsChanges: Flow<Int> = changes(SIMULTANEOUS_DOWNLOADS) { simultaneousDownloads }
    val restrictSanityChanges: Flow<Int> = changes(RESTRICT_SANITY) { restrictSanity }
    val restrictFolderPathChanges: Flow<String> = changes(RESTRICT_FOLDER_PATH) { restrictFolderPath }
    val saveFormatChanges: Flow<String> = changes(SAVE_FORMAT) { saveFormat }

    // These three defaults were previously persisted by XML when the respective screen first opened.
    fun initializeMainPreferences() {
        if (!preferences.contains(RESTRICT_SANITY)) restrictSanity = 7
    }

    fun initializeThemePreferences() {
        if (!preferences.contains(BANNER_AUTO_LOOP)) bannerAutoLoop = false
        if (!preferences.contains(PICTURE_ACTION_BAR)) showPictureActionBar = true
    }

    fun setDownloadNaming(
        format: String,
        separator: String,
    ) = preferences.edit {
        putString(SAVE_FORMAT, format)
        putString(TAG_SEPARATOR, separator)
    }

    fun setImageManagerNaming(
        format: String,
        separator: String,
    ) = preferences.edit {
        putString(IMAGE_MANAGER_SAVE_FORMAT, format)
        putString(IMAGE_MANAGER_TAG_SEPARATOR, separator)
    }

    fun setThemeColor(
        label: String,
        color: Int,
    ) = preferences.edit {
        putString(COLOR_THEME, label)
        putInt(SEED_COLOR, color)
    }

    fun saveNetworkConfig(
        dns: DnsMode,
        sni: SniMode,
        doh: String,
        verify: Boolean,
        shuffle: Boolean,
        customIps: String,
        mirrorEnabled: Boolean,
        mirrorHost: String,
        mirrorFormat: String,
    ) = preferences.edit {
        putString(DNS_MODE, dns.code)
        putString(SNI_MODE, sni.code)
        putString(DOH_PROVIDER, doh.trim().ifBlank { DEFAULT_DOH_PROVIDER })
        putBoolean(VERIFY_CERTIFICATES, verify)
        putBoolean(SHUFFLE_IMAGE_IPS, shuffle)
        putString(CUSTOM_IMAGE_IPS, customIps)
        putBoolean(IMAGE_MIRROR_ENABLED, mirrorEnabled)
        putString(IMAGE_MIRROR_HOST, mirrorHost)
        putString(IMAGE_MIRROR_FORMAT, mirrorFormat)
    }

    fun saveStorageFolder(
        downloadRoot: Boolean,
        uri: String?,
    ) {
        val key = if (downloadRoot) STORAGE_ROOT else IMAGE_MANAGER_DIRECTORY
        if (!preferences.edit().putString(key, uri).commit()) {
            throw IOException("Could not save the selected storage folder")
        }
    }

    fun listFilter(tag: String): ListFilterSettings =
        preferences.getString(listFilterKey(tag), null)?.let { gson.decodeFromString(it) }
            ?: ListFilterSettings()

    fun saveListFilter(
        tag: String,
        filter: ListFilterSettings,
    ) = preferences.edit {
        putString(listFilterKey(tag), gson.encodeToString(filter))
    }

    private fun listFilterKey(tag: String) = "listFilter.$tag"

    data class ImageDnsCache(
        val timestamp: Long,
        val addresses: String,
    )

    fun readImageDnsCache(host: String): ImageDnsCache? =
        preferences.getString(imageDnsAddressesKey(host), null)?.let {
            ImageDnsCache(preferences.getLong(imageDnsTimestampKey(host), 0), it)
        }

    fun writeImageDnsCache(
        host: String,
        timestamp: Long,
        addresses: String,
    ) = preferences.edit {
        putLong(imageDnsTimestampKey(host), timestamp)
        putString(imageDnsAddressesKey(host), addresses)
    }

    private fun imageDnsAddressesKey(host: String) = "imageDns.$host.addresses"

    private fun imageDnsTimestampKey(host: String) = "imageDns.$host.at"

    private fun boolean(
        key: String,
        default: Boolean,
    ) = binding({ preferences.getBoolean(key, default) }, { preferences.edit { putBoolean(key, it) } })

    private fun integer(
        key: String,
        default: Int,
    ) = binding({ preferences.getInt(key, default) }, { preferences.edit { putInt(key, it) } })

    private fun long(
        key: String,
        default: Long,
    ) = binding({ preferences.getLong(key, default) }, { preferences.edit { putLong(key, it) } })

    private fun decimal(
        key: String,
        default: Float,
    ) = binding({ preferences.getFloat(key, default) }, { preferences.edit { putFloat(key, it) } })

    private fun text(
        key: String,
        default: String,
    ) = binding({ preferences.getString(key, default)!! }, { preferences.edit { putString(key, it) } })

    private fun nullableText(key: String) = binding({ preferences.getString(key, null) }, { preferences.edit { putString(key, it) } })

    // Enum settings persist the constant's name, which is also the ListPreference entry value.
    private inline fun <reified E : Enum<E>> enumValue(
        key: String,
        default: E,
    ) = binding(
        { enumValueOf<E>(preferences.getString(key, default.name)!!) },
        { preferences.edit { putString(key, it.name) } },
    )

    // ListPreference persists the entry value as a String, even for a numeric setting.
    private fun listInt(
        key: String,
        default: Int,
    ) = binding(
        { preferences.getString(key, default.toString())!!.toInt() },
        { preferences.edit { putString(key, it.toString()) } },
    )

    private fun <T> binding(
        read: () -> T,
        write: (T) -> Unit,
    ) = object : ReadWriteProperty<AppSettings, T> {
        override fun getValue(
            thisRef: AppSettings,
            property: KProperty<*>,
        ) = read()

        override fun setValue(
            thisRef: AppSettings,
            property: KProperty<*>,
            value: T,
        ) = write(value)
    }

    private fun <T> changes(
        key: String,
        read: () -> T,
    ): Flow<T> =
        callbackFlow {
            val listener =
                SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
                    if (changed == null || changed == key) trySend(read())
                }
            preferences.registerOnSharedPreferenceChangeListener(listener)
            trySend(read())
            awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
        }.conflate().distinctUntilChanged()

    companion object {
        const val SELECTED_ACCOUNT_INDEX = "usernum"
        const val STORAGE_ROOT = "storage_root"
        const val DIRECT_FILE_ACCESS = "direct_file_access"
        const val IMAGE_MANAGER_DIRECTORY = "ImgManagerDir"
        const val SAVE_FORMAT = "filesaveformat"
        const val RESTRICT_FOLDER = "R18Folder"
        const val RESTRICT_SANITY = "restrictSanity"
        const val LIST_TAP_ACTION = "list_tap_action"
        const val LIST_LONG_PRESS_ACTION = "list_long_press_action"
        const val DOWNLOAD_ALSO_BOOKMARKS = "download_also_bookmarks"
        const val BOOKMARK_ALSO_FOLLOWS = "bookmark_also_follows"
        const val DETAIL_IGNORES_LINKED_ACTIONS = "detail_ignores_linked_actions"
        const val SHOW_QUICK_ACTION = "show_quick_action"
        const val R18_PRIVATE = "R18Private"
        const val ADULT_CONTENT = "r18on"
        const val NIGHT_MODE = "dark_mode"
        const val RESUME_TASKS = "resume_unfinished_task"
        const val SIMULTANEOUS_DOWNLOADS = "simultaneous_downloads"
        val SIMULTANEOUS_DOWNLOADS_RANGE = 1..8
        const val CHECK_CLIPBOARD = "check_clipboard"
        const val DOWNLOAD_PROGRESS_NOTIFICATION = "download_progress_notification"
        private const val CARD_STYLE = "card_style"
        const val REMIND_DOWNLOAD_QUEUED = "remind_download_queued"
        const val REMIND_DOWNLOAD_SAVED = "remind_download_saved"
        const val REMIND_BOOKMARK = "remind_bookmark"
        const val REMIND_FOLLOW = "remind_follow"
        const val REMIND_CLIPBOARD = "remind_clipboard"
        const val REMIND_COMMENT = "remind_comment"
        const val RELATED_AUTO_LOAD = "related_auto_load"
        const val DOWNLOAD_FOLDER_SPLIT = "download_folder_split"
        private const val LEGACY_DOWNLOAD_LOG_STAMP = "legacy_download_log_stamp"
        const val FIRST_PAGE = "firstpage"
        const val IMAGE_QUALITY = "quality"
        const val DOWNLOAD_QUALITY = "qualityDownload"
        const val CRASH_REPORT = "crashreport"
        const val DYNAMIC_COLOR = "dynamicColor"
        const val HARMONIZE_COLOR = "harmonizeColor"
        const val PICTURE_STATUS_BAR = "needstatusbar"
        const val PICTURE_ACTION_BAR = "needactionbar"
        const val REFRESH_TAB = "refreshTab"
        const val BANNER_AUTO_LOOP = "banner_auto_loop"
        const val WORK_HIGHLIGHT_COLOR = "work_highlight_color"
        const val WORK_BOOKMARK_COLOR = "work_bookmark_color"

        const val DEFAULT_RESTRICT_FOLDER_PATH = "xRestrict/"
        const val DEFAULT_IMAGE_HOST = "i.pximg.net"
        const val DEFAULT_MIRROR_FORMAT = "{host}/{params}"
        private const val DEFAULT_DOH_PROVIDER = "https://1dot1dot1dot1.cloudflare-dns.com"
        private const val DEFAULT_SNI_HOST = "pixiv.me"
        private const val TAG_SEPARATOR = "TagSeparator"
        private const val RESTRICT_FOLDER_PATH = "R18FolderPath"
        private const val MAIN_MODE = "main_mode"
        private const val SEED_COLOR = "color_int"
        private const val COLOR_THEME = "color_theme"
        private const val DNS_MODE = "apiDnsMode"
        private const val SNI_MODE = "apiSniMode"
        private const val VERIFY_CERTIFICATES = "apiVerifyCert"
        private const val SNI_HOST = "apiSniReplaceHost"
        private const val DOH_PROVIDER = "apiDohProvider"
        private const val DIRECT_API_IPS = "apiDirectIPs"
        private const val SHUFFLE_IMAGE_IPS = "shuffleIP"
        private const val CUSTOM_IMAGE_IPS = "customIPs"
        private const val IMAGE_MIRROR_ENABLED = "enableMirror"
        private const val IMAGE_MIRROR_HOST = "mirrorURL"
        private const val IMAGE_MIRROR_FORMAT = "mirrorFormat"
        private const val IMAGE_MANAGER_SAVE_FORMAT = "ImgManagerSaveFormat"
        private const val IMAGE_MANAGER_TAG_SEPARATOR = "ImgManagerTagSeparator"
        private const val SUPPORT_DOWNLOAD_COUNT = "totaldownloadcount"
        private const val LAST_SUPPORT_PROMPT = "last_time_ms"
    }
}

private fun CardStyle.sanitized(): CardStyle {
    val defaults = CardStyle()
    return copy(
        avatarPosition = avatarPosition?.takeIf { it.x.isFinite() && it.y.isFinite() },
        avatarOpacity = avatarOpacity.takeIf { it in 10..100 } ?: defaults.avatarOpacity,
        avatarRadius = avatarRadius.takeIf { it in 0f..1f } ?: defaults.avatarRadius,
        bookmarkPosition = bookmarkPosition?.takeIf { it.x.isFinite() && it.y.isFinite() },
        bookmarkOpacity = bookmarkOpacity.takeIf { it in 10..100 } ?: defaults.bookmarkOpacity,
        bookmarkRadius = bookmarkRadius.takeIf { it in 0f..1f } ?: defaults.bookmarkRadius,
        badgePosition = badgePosition?.takeIf { it.x.isFinite() && it.y.isFinite() },
        badgeOpacity = badgeOpacity.takeIf { it in 10..100 } ?: defaults.badgeOpacity,
        badgeRadius = badgeRadius.takeIf { it in 0f..1f } ?: defaults.badgeRadius,
    )
}

@Serializable
internal data class ListFilterSettings(
    var localSanity: Int = 7,
    var showBlocked: Boolean = false,
    var showBookmarked: Boolean = true,
    var showNotBookmarked: Boolean = true,
    var showDownloaded: Boolean = true,
    var showNotDownloaded: Boolean = true,
    var showIllust: Boolean = true,
    var showManga: Boolean = true,
    var showUgoira: Boolean = true,
    var showFollowed: Boolean = true,
    var showNotFollowed: Boolean = true,
    var showAINone: Boolean = true,
    var showAIHalf: Boolean = true,
    var showAIFull: Boolean = true,
    var showPrivate: Boolean = true,
    var showPublic: Boolean = true,
)
