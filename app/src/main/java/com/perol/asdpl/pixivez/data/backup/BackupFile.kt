package com.perol.asdpl.pixivez.data.backup

import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.entity.BlockUserEntity
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.entity.SearchHistoryEntity
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.feature.download.HistoryRecord
import com.perol.asdpl.pixivez.feature.download.isValidPage
import com.perol.asdpl.pixivez.feature.download.pageBits
import com.perol.asdpl.pixivez.feature.download.pageList
import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal class UnrecognizedBackupException : Exception()

@Serializable
internal data class BackupFile(
    @Required val version: Int = VERSION,
    val accounts: List<UserEntity>? = null,
    val settings: Map<String, PreferenceValue>? = null,
    val searchHistory: List<SearchHistoryEntity>? = null,
    val viewHistory: List<HistoryEntity>? = null,
    val blocks: BlockList? = null,
    val downloadHistory: List<DownloadHistoryRow>? = null,
) {
    fun encode(): String = Json.encodeToString(this)

    companion object {
        private const val VERSION = 1

        fun decode(text: String): BackupFile {
            val backup =
                try {
                    Json.decodeFromString<BackupFile>(text)
                } catch (_: SerializationException) {
                    // A parser error can include the original text, including account tokens.
                    throw UnrecognizedBackupException()
                }
            if (backup.version != VERSION ||
                (
                    backup.accounts == null &&
                        backup.settings == null &&
                        backup.searchHistory == null &&
                        backup.viewHistory == null &&
                        backup.blocks == null &&
                        backup.downloadHistory == null
                )
            ) {
                throw UnrecognizedBackupException()
            }
            return backup
        }
    }
}

@Serializable
internal data class BlockList(
    val tags: List<BlockTagEntity>,
    val users: List<BlockUserEntity>,
)

/** One downloaded work; [partial] lists the downloaded pages, null when pages 0 until [pages] are all downloaded. */
@Serializable
internal data class DownloadHistoryRow(
    val pid: Int,
    val pages: Int,
    val partial: List<Int>? = null,
) {
    /** Null when the row lists pages but none is a valid page number. */
    fun toRecord(): HistoryRecord? {
        val valid = partial?.filter(::isValidPage)
        if (valid?.isEmpty() == true) return null
        return HistoryRecord(pid, pages, valid?.let(::pageBits))
    }

    companion object {
        fun of(record: HistoryRecord) = DownloadHistoryRow(record.pid, record.pages, record.partial?.let(::pageList))
    }
}
