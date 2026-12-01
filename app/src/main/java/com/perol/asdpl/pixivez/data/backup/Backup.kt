package com.perol.asdpl.pixivez.data.backup

import android.net.Uri
import androidx.room.withTransaction
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.AppDatabase
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.HistoryDatabase
import com.perol.asdpl.pixivez.data.migrateLegacySettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.download.DownloadHistory
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.networks.DnsMode
import com.perol.asdpl.pixivez.networks.SniMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

// Ordinals index R.array.backup_list.
internal enum class BackupSection { ACCOUNTS, SETTINGS, SEARCH_HISTORY, VIEW_HISTORY, BLOCKS, DOWNLOAD_HISTORY }

internal enum class BackupRestoreResult { RESTORED, SETTINGS_APPLIED, RESTART_REQUIRED, NO_MATCH }

internal object Backup {
    suspend fun export(
        uri: Uri,
        sections: Set<BackupSection>,
    ) = withContext(Dispatchers.IO) {
        val app = PxEZApp.instance
        val appDb = AppDatabase.getInstance(app)
        val historyDb = HistoryDatabase.getInstance(app)
        val backup =
            BackupFile(
                accounts = if (BackupSection.ACCOUNTS in sections) appDb.userDao().getUsers() else null,
                settings =
                    if (BackupSection.SETTINGS in sections) {
                        PreferenceValue.fromPreferences(app.settings.preferences.all)
                    } else {
                        null
                    },
                searchHistory =
                    if (BackupSection.SEARCH_HISTORY in sections) {
                        historyDb.searchHistoryDao().getAll()
                    } else {
                        null
                    },
                viewHistory =
                    if (BackupSection.VIEW_HISTORY in sections) {
                        historyDb.viewHistoryDao().getAll()
                    } else {
                        null
                    },
                blocks =
                    if (BackupSection.BLOCKS in sections) {
                        appDb.withTransaction {
                            BlockList(appDb.blockTagDao().getAll(), appDb.blockUserDao().getAll())
                        }
                    } else {
                        null
                    },
                downloadHistory =
                    if (BackupSection.DOWNLOAD_HISTORY in sections) {
                        DownloadHistory.awaitLoaded()
                        DownloadHistory.rows().map(DownloadHistoryRow::of)
                    } else {
                        null
                    },
            )
        val text = backup.encode()
        val stream =
            app.contentResolver.openOutputStream(uri, "wt")
                ?: throw IOException("Could not open backup for writing")
        stream.bufferedWriter().use { it.write(text) }
    }

    suspend fun restore(
        uri: Uri,
        sections: Set<BackupSection>,
    ): BackupRestoreResult =
        withContext(Dispatchers.IO) {
            val app = PxEZApp.instance
            val stream =
                app.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open backup for reading")
            val backup = BackupFile.decode(stream.bufferedReader().use { it.readText() })
            val accounts = backup.accounts?.takeIf { BackupSection.ACCOUNTS in sections }
            val settings = backup.settings?.takeIf { BackupSection.SETTINGS in sections }
            val search = backup.searchHistory?.takeIf { BackupSection.SEARCH_HISTORY in sections }
            val views = backup.viewHistory?.takeIf { BackupSection.VIEW_HISTORY in sections }
            val blocks = backup.blocks?.takeIf { BackupSection.BLOCKS in sections }
            val downloads = backup.downloadHistory?.takeIf { BackupSection.DOWNLOAD_HISTORY in sections }

            val startupSettings = settings?.let { app.settings.startupSnapshot() }
            val oldRoot = app.settings.storageRoot
            val restoredAccountIndex = (settings?.get(AppSettings.SELECTED_ACCOUNT_INDEX) as? PreferenceValue.Integer)?.value
            val restoresAccountSelection = restoredAccountIndex != null
            val importedPixivUserId = restoredAccountIndex?.let { accounts?.getOrNull(it)?.userid }

            if (accounts != null || blocks != null) {
                val appDb = AppDatabase.getInstance(app)
                val restore =
                    suspend {
                        appDb.withTransaction {
                            if (accounts != null) {
                                val dao = appDb.userDao()
                                val existing = dao.getUsers().associateBy { it.userid }
                                for (account in accounts) {
                                    account.Id = existing[account.userid]?.Id ?: 0
                                    dao.insert(account)
                                }
                            }
                            if (blocks != null) {
                                val tags = appDb.blockTagDao()
                                val existing = tags.getAll().associateBy { it.name }
                                for (tag in blocks.tags) {
                                    if (existing.isNotEmpty()) tag.Id = existing[tag.name]?.Id ?: 0
                                    tags.insert(tag)
                                }
                                for (user in blocks.users) appDb.blockUserDao().insert(user)
                            }
                        }
                    }
                if (accounts != null) {
                    AppDataRepo.restoreAccounts(
                        preferCurrentAccount = !restoresAccountSelection,
                        importedPixivUserId = importedPixivUserId,
                    ) {
                        restore()
                        if (settings != null && restoresAccountSelection) restorePreferences(app, settings)
                    }
                } else {
                    restore()
                }
                if (blocks != null) BlockViewModel.reloadAfterRestore()
            }

            if (search != null || views != null) {
                val historyDb = HistoryDatabase.getInstance(app)
                historyDb.withTransaction {
                    if (search != null) {
                        val dao = historyDb.searchHistoryDao()
                        val existing = dao.getAll().associateBy { it.word }
                        for (entry in search) {
                            if (existing.isNotEmpty()) entry.id = existing[entry.word]?.id ?: 0
                            dao.insert(entry)
                        }
                    }
                    if (views != null) {
                        val dao = historyDb.viewHistoryDao()
                        for (entry in views) dao.insert(entry)
                    }
                }
            }

            // Restoring adds pages to the current history and never removes any.
            if (downloads != null) {
                DownloadHistory.awaitLoaded()
                DownloadHistory.merge(downloads.mapNotNull(DownloadHistoryRow::toRecord))
            }

            if (settings != null) {
                if (!restoresAccountSelection) {
                    restorePreferences(app, settings)
                } else if (accounts == null) {
                    AppDataRepo.restoreAccounts(preferCurrentAccount = false) {
                        restorePreferences(app, settings)
                    }
                }
                if (app.settings.storageRoot != oldRoot) Storage.revalidate()
            }
            when {
                settings != null && app.settings.startupSnapshot() != startupSettings ->
                    BackupRestoreResult.RESTART_REQUIRED
                settings != null -> BackupRestoreResult.SETTINGS_APPLIED
                accounts != null || search != null || views != null || blocks != null || downloads != null ->
                    BackupRestoreResult.RESTORED
                else -> BackupRestoreResult.NO_MATCH
            }
        }

    private fun restorePreferences(
        app: PxEZApp,
        settings: Map<String, PreferenceValue>,
    ) {
        val editor = app.settings.preferences.edit()
        val grantedTrees =
            app.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission && it.isWritePermission }
                .map { it.uri.toString() }
                .toSet()

        for ((key, value) in settings) {
            if ((key == AppSettings.STORAGE_ROOT || key == AppSettings.IMAGE_MANAGER_DIRECTORY) && value.value !in grantedTrees) {
                continue
            }
            when (value) {
                is PreferenceValue.Text -> editor.putString(key, value.value)
                is PreferenceValue.Integer -> editor.putInt(key, value.value)
                is PreferenceValue.LongInteger -> editor.putLong(key, value.value)
                is PreferenceValue.Decimal -> editor.putFloat(key, value.value)
                is PreferenceValue.Flag -> editor.putBoolean(key, value.value)
                is PreferenceValue.TextSet -> editor.putStringSet(key, value.value)
            }
        }
        if (!editor.commit()) throw IOException("Could not save restored settings")
        app.settings.migrateLegacySettings()
    }
}

// These settings are consumed during process or client initialization.
internal data class StartupSettings(
    val novelMode: Boolean,
    val crashReport: Boolean,
    val resumeUnfinishedTask: Boolean,
    val dns: DnsMode,
    val sni: SniMode,
    val verify: Boolean,
    val replacementHost: String,
    val dohProvider: String,
)

internal fun AppSettings.startupSnapshot() =
    StartupSettings(
        novelMode,
        crashReport,
        resumeUnfinishedTask,
        dnsMode,
        sniMode,
        verifyCertificates,
        replacementSniHost,
        dohProvider,
    )
