package com.perol.asdpl.pixivez.data.backup

import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.entity.BlockUserEntity
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.entity.SearchHistoryEntity
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.feature.download.DownloadHistoryTable
import com.perol.asdpl.pixivez.feature.download.HistoryRecord
import com.perol.asdpl.pixivez.feature.download.HistoryState
import com.perol.asdpl.pixivez.feature.download.pageBits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class BackupFileTest {
    @Test
    fun restoresEveryPreferenceType() {
        val preferences =
            mapOf(
                "text" to "ピクシブ",
                "int" to 42,
                "smallLong" to 42L,
                "largeLong" to Long.MAX_VALUE,
                "float" to 42f,
                "fraction" to 1.25f,
                "negativeZero" to -0.0f,
                "infinity" to Float.POSITIVE_INFINITY,
                "nan" to Float.fromBits(0x7fc00001),
                "flag" to false,
                "set" to setOf("一", "二"),
                "emptySet" to emptySet<String>(),
            )
        val file = BackupFile(settings = PreferenceValue.fromPreferences(preferences))
        val restored = BackupFile.decode(file.encode()).settings!!.mapValues { it.value.value }

        assertEquals(preferences, restored)
        assertEquals(0x7fc00001, (restored.getValue("nan") as Float).toRawBits())
    }

    @Test
    fun roundTripsEverySectionAndEntityField() {
        val file =
            BackupFile(
                accounts =
                    listOf(
                        UserEntity(101, "artist", "user@example.test", true, 1, "avatar", "device", "refresh", "access", 7),
                    ),
                settings = PreferenceValue.fromPreferences(mapOf("format" to "{title}")),
                searchHistory = listOf(SearchHistoryEntity("冬", 9)),
                viewHistory =
                    listOf(
                        HistoryEntity(12, "work", "image", false, 4, 1000L, 2000L),
                        HistoryEntity(12, "artist", "avatar", true, 1, 3000L, 4000L),
                    ),
                blocks = BlockList(listOf(BlockTagEntity("虫", "insect", 8)), listOf(BlockUserEntity(123, 5000L))),
            )

        val encoded = file.encode()
        val restored = BackupFile.decode(encoded)

        assertEquals(encoded, restored.encode())
        assertEquals("refresh", restored.accounts!!.single().Refresh_token)
        assertEquals(7, restored.accounts.single().Id)
        assertEquals(9, restored.searchHistory!!.single().id)
        assertEquals(2, restored.viewHistory!!.size)
        assertEquals(2000L, restored.viewHistory.first().modifiedAt)
        assertEquals(
            "insect",
            restored.blocks!!
                .tags
                .single()
                .translateName,
        )
        assertEquals(
            5000L,
            restored.blocks.users
                .single()
                .createdAt,
        )
    }

    @Test
    fun downloadHistoryRoundTripsAndRestoreMergesPages() {
        val exported =
            DownloadHistoryTable.EMPTY
                .record(100, 0, 1)
                .record(200, 1, 4)
                .record(200, 3, 4)
                .rows()
        val encoded = BackupFile(downloadHistory = exported.map(DownloadHistoryRow::of)).encode()
        val rows = BackupFile.decode(encoded).downloadHistory!!

        assertEquals(listOf(DownloadHistoryRow(100, 1), DownloadHistoryRow(200, 4, listOf(1, 3))), rows)
        assertEquals(exported, rows.map { it.toRecord() })
        assertNull(DownloadHistoryRow(1, 0, listOf(1_700_000_000)).toRecord())
        assertEquals(HistoryRecord(1, 0, pageBits(listOf(2))), DownloadHistoryRow(1, 0, listOf(2, 5000)).toRecord())

        val current = DownloadHistoryTable.EMPTY.record(200, 0, 4).record(300, 0, 1)
        val restored = current.merge(rows.mapNotNull { it.toRecord() }).table
        assertEquals(HistoryState.partial(3, 4), restored.state(200, 4))
        assertEquals(HistoryRecord(200, 4, pageBits(listOf(0, 1, 3))), restored.row(200))
        assertEquals(HistoryState.complete(1), restored.state(300, 1))
        assertEquals(HistoryState.complete(1), restored.state(100, 1))
    }

    @Test
    fun distinguishesAnOmittedSectionFromAnEmptyOne() {
        val restored = BackupFile.decode(BackupFile(accounts = emptyList()).encode())

        assertEquals(emptyList<UserEntity>(), restored.accounts)
        assertNull(restored.settings)
        assertNull(restored.blocks)
    }

    @Test
    fun rejectsMalformedLegacyAndUnsupportedFiles() {
        val inputs =
            listOf(
                "",
                "{",
                """{"setting":{"animation":true}}""",
                """{"settings":{}}""",
                """{"version":2,"settings":{}}""",
                """{"version":1}""",
                """{"version":1,"settings":{"n":{"type":"long","value":"wrong"}}}""",
                """{"version":1,"searchHistory":[{"word":"missing id"}]}""",
            )

        inputs.forEach { input ->
            assertThrows(UnrecognizedBackupException::class.java) { BackupFile.decode(input) }
        }
    }
}
