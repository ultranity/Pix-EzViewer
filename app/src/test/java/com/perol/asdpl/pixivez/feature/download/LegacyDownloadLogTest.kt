package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.roaringbitmap.RoaringBitmap
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class LegacyDownloadLogTest {
    private fun serialized(vararg ids: Int): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { RoaringBitmap.bitmapOf(*ids).serialize(it) }
        return bytes.toByteArray()
    }

    @Test
    fun readsEveryWorkAsWholeWithUnknownPageCount() {
        val records = readLegacyDownloadLog(ByteArrayInputStream(serialized(12345678, 3, 130_000_001, 99_999_999)))

        assertEquals(listOf(3, 12345678, 99_999_999, 130_000_001), records.map { it.pid })
        assertTrue(records.all { it == HistoryRecord.wholeWork(it.pid) })
    }

    @Test
    fun corruptOrTruncatedFilesAreSkipped() {
        val bytes = serialized(*IntArray(5000) { 10_000_000 + it * 7 })

        assertEquals(emptyList<HistoryRecord>(), readLegacyDownloadLog(ByteArrayInputStream(bytes.copyOf(bytes.size / 2))))
        assertEquals(emptyList<HistoryRecord>(), readLegacyDownloadLog(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4, 5))))
    }
}
