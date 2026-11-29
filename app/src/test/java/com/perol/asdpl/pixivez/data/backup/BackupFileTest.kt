package com.perol.asdpl.pixivez.data.backup

import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.entity.BlockUserEntity
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.entity.SearchHistoryEntity
import com.perol.asdpl.pixivez.data.entity.UserEntity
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
