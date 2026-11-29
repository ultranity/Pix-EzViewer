package com.perol.asdpl.pixivez.feature.download

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadHistoryTableTest {
    private val empty = DownloadHistoryTable.EMPTY

    @Test
    fun singlePageWorkIsCompleteWithoutBitset() {
        val table = empty.record(42, 0, 1)

        assertEquals(HistoryState.complete(1), table.state(42, 1))
        assertTrue(table.isComplete(42))
        assertEquals(HistoryRecord(42, 1, null), table.row(42))
        assertEquals(HistoryState.NONE, table.state(43, 1))
        assertFalse(table.has(43, 0))
    }

    @Test
    fun multiPagePagesInAnyOrderBecomeCompleteWithTheLastPage() {
        var table = empty.record(42, 2, 3)
        assertEquals(HistoryState.partial(1, 3), table.state(42, 3))
        assertFalse(table.isComplete(42))
        assertTrue(table.has(42, 2))
        assertFalse(table.has(42, 0))

        table = table.record(42, 0, 3)
        assertEquals(HistoryState.partial(2, 3), table.state(42, 3))
        assertEquals(listOf(0, 2), pageList(table.row(42)!!.partial!!))

        table = table.record(42, 1, 3)
        assertEquals(HistoryState.complete(3), table.state(42, 3))
        assertEquals(HistoryRecord(42, 3, null), table.row(42))
    }

    @Test
    fun recordingAKnownPageKeepsTheSameTable() {
        val table = empty.record(42, 0, 2).record(42, 1, 2)

        assertSame(table, table.record(42, 1, 2))
        assertSame(table, table.record(42, 0, 0))
    }

    @Test
    fun pagesAddedLaterCountAsNotDownloaded() {
        var table = empty.record(42, 0, 2).record(42, 1, 2)

        assertEquals(HistoryState.partial(2, 4), table.state(42, 4))
        assertFalse(table.has(42, 3))
        assertEquals(HistoryState.complete(2), table.state(42, 2))

        table = table.record(42, 3, 4)
        assertEquals(HistoryState.partial(3, 4), table.state(42, 4))
        table = table.record(42, 2, 4)
        assertEquals(HistoryRecord(42, 4, null), table.row(42))
    }

    @Test
    fun unknownPageCountIsNormalizedOnceKnown() {
        var table = empty.merge(listOf(HistoryRecord.page(42, 0, 0), HistoryRecord.page(42, 1, 0))).table

        assertEquals(HistoryRecord(42, 0, pageBits(listOf(0, 1))), table.row(42))
        assertEquals(HistoryState.complete(2), table.state(42, 2))
        assertEquals(HistoryState.partial(2, 3), table.state(42, 3))
        assertEquals(HistoryState.complete(2), table.state(42, null))

        table = table.record(42, 2, 3)
        assertEquals(HistoryRecord(42, 3, null), table.row(42))

        val single = empty.merge(listOf(HistoryRecord.page(7, 0, 0))).table.record(7, 0, 1)
        assertEquals(HistoryRecord(7, 1, null), single.row(7))
    }

    @Test
    fun bulkMergeUnionsOverlapsAndCountsOnlyNewWorks() {
        val table = empty.record(10, 0, 1).record(30, 1, 3).record(50, 0, 2)
        val merge =
            table.merge(
                listOf(
                    HistoryRecord.page(40, 0, 0),
                    HistoryRecord(30, 3, pageBits(listOf(0, 2))),
                    HistoryRecord.page(10, 0, 0),
                    HistoryRecord.page(20, 4, 0),
                    HistoryRecord.page(20, 5, 0),
                ),
            )

        assertEquals(2, merge.added)
        assertEquals(listOf(20, 30, 40), merge.changed.toList())
        val merged = merge.table
        assertEquals(5, merged.size)
        assertEquals(listOf(10, 20, 30, 40, 50), merged.rows().map { it.pid })
        assertEquals(HistoryRecord(30, 3, null), merged.row(30))
        assertEquals(listOf(4, 5), pageList(merged.row(20)!!.partial!!))
        assertEquals(HistoryState.partial(1, 2), merged.state(50, 2))
        assertFalse(merged.has(50, 1))
        // The source table is unchanged.
        assertEquals(3, table.size)
        assertNull(table.row(20))
    }

    @Test
    fun mergeWithNothingNewKeepsTheTable() {
        val table = empty.record(10, 0, 1)
        val merge = table.merge(listOf(HistoryRecord.page(10, 0, 0)))

        assertSame(table, merge.table)
        assertEquals(0, merge.added)
        assertEquals(0, merge.changed.size)
    }

    @Test
    fun appendsSharingStorageNeverChangeOlderTables() {
        val base = empty.record(1, 0, 1)
        val first = base.record(2, 0, 1)
        val second = base.record(3, 0, 1)

        assertTrue(first.has(2, 0))
        assertFalse(first.has(3, 0))
        assertTrue(second.has(3, 0))
        assertFalse(second.has(2, 0))
        assertEquals(1, base.size)
    }

    @Test
    fun insertsInTheMiddleKeepPidOrder() {
        var table = empty
        for (pid in listOf(500, 100, 300, 200, 400)) table = table.record(pid, 0, 1)

        assertEquals(listOf(100, 200, 300, 400, 500), table.rows().map { it.pid })
        for (pid in 100..500 step 100) assertTrue(table.has(pid, 0))
    }

    @Test
    fun largeWorkIdsAndPagesNearTheLimits() {
        val big = Int.MAX_VALUE
        val table = empty.record(big - 1, 70, 100).record(big, 0, 1).record(1, 0, 1)

        assertEquals(listOf(1, big - 1, big), table.rows().map { it.pid })
        assertTrue(table.has(big, 0))
        assertTrue(table.has(big - 1, 70))
        assertFalse(table.has(big - 1, 69))
        assertEquals(HistoryState.partial(1, 100), table.state(big - 1, 100))
    }

    @Test
    fun pageBitsRoundTripThroughLittleEndianBytes() {
        val bits = pageBits(listOf(0, 9, 63, 64, 130))
        val bytes = pageBitsToBytes(bits)

        assertEquals(0b1, bytes[0].toInt())
        assertEquals(0b10, bytes[1].toInt())
        assertEquals(17, bytes.size)
        assertArrayEquals(bits, pageBitsFromBytes(bytes))
    }
}
