package com.perol.asdpl.pixivez.feature.download

import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DownloadLogsTest {
    @Test
    fun importsUrlRecordsWithTheirMetadata() {
        val metadata = """{"id":42,"part":1,"thumbnailUrl":"https://example.com/42_p1.jpg"}"""
        val url = "https://example.com/original/42_p1.png"
        assertEquals(
            listOf(UrlDownloadRecord("42_p1.png", url, metadata, 42)),
            parseUrlDownloadLog(listOf("42_p1.png", url, metadata)),
        )
    }

    @Test
    fun rejectsAnIncompleteUrlRecord() {
        assertThrows(IllegalArgumentException::class.java) {
            parseUrlDownloadLog(listOf("42_p1.png", "https://example.com/42_p1.png"))
        }
    }

    @Test
    fun fullRecordRoundTrips() {
        val record =
            DownloadModel(
                url = "https://example.com/42_p1.png",
                path = "/downloads",
                fileName = "42_p1.png",
                tag = "42",
                id = 7,
                headers = hashMapOf("Referer" to "https://www.pixiv.net/"),
                timeQueued = 1000,
                status = Status.PAUSED,
                total = 2048,
                progress = 50,
                speedInBytePerMs = 0f,
                lastModified = 2000,
                eTag = "",
                metaData = """{"id":42,"part":1}""",
                failureReason = "",
            )
        val encoded = record.toLogJson()
        assertEquals(JsonPrimitive("PAUSED"), encoded["status"])
        assertEquals(JsonPrimitive(50), encoded["progress"])
        assertEquals(
            DownloadLogRecord(record.url, record.path, record.fileName, record.tag, record.headers, record.metaData),
            gson.decodeFromString<DownloadLogRecord>(encoded.toString()),
        )
    }

    @Test
    fun oldUgoiraFramesCollapseIntoOneRequestPerWork() {
        val names = listOf("12345678_ugoira0.jpg", "12345678_ugoira1.jpg", "87654321_p0.png", "87654321_p2.png", "87654321_p2.png")
        val pages = names.mapNotNull { PictureNameParser("{illustid}_p{part}{type}").parse(it) }.map { it.pid to it.part }
        assertEquals(mapOf(12345678 to listOf(0), 87654321 to listOf(0, 2)), groupLoggedPages(pages))
    }
}
