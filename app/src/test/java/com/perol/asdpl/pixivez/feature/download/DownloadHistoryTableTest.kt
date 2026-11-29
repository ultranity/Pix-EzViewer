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

    private fun page(
        pid: Int,
        part: Int,
        pages: Int,
    ) = HistoryRecord.page(pid, part, pages)!!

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
        var table = empty.merge(listOf(page(42, 0, 0), page(42, 1, 0))).table

        // Contiguous pages with an unknown count are stored as complete, outside the bitset map.
        assertEquals(HistoryRecord(42, 2, null), table.row(42))
        assertTrue(table.isComplete(42))
        assertEquals(HistoryState.complete(2), table.state(42, 2))
        assertEquals(HistoryState.partial(2, 3), table.state(42, 3))
        assertEquals(HistoryState.complete(2), table.state(42, null))

        table = table.record(42, 2, 3)
        assertEquals(HistoryRecord(42, 3, null), table.row(42))

        val single = empty.merge(listOf(page(7, 0, 0))).table.record(7, 0, 1)
        assertEquals(HistoryRecord(7, 1, null), single.row(7))

        val gap = empty.merge(listOf(page(9, 0, 0), page(9, 2, 0))).table
        // The first name stored the work as one complete page, so the bitset keeps that count.
        assertEquals(HistoryRecord(9, 1, pageBits(listOf(0, 2))), gap.row(9))
        assertEquals(HistoryState.partial(2, 3), gap.state(9, 3))
    }

    @Test
    fun pagesFoundByNameAndRecordedPagesAnswerAlike() {
        // Pages 0..2 as found by file name (count unknown) and as recorded with a known count of 3.
        val byName = empty.merge(listOf(page(5, 0, 0), page(5, 1, 0), page(5, 2, 0))).table
        val recorded = empty.record(5, 0, 3).record(5, 1, 3).record(5, 2, 3)
        val followUps =
            listOf<(DownloadHistoryTable) -> DownloadHistoryTable>(
                { it },
                { it.record(5, 4, 5) },
                { it.record(5, 3, 0) },
                { it.record(5, 7, 0) },
                { it.merge(listOf(page(5, 6, 0))).table },
                { it.record(5, 1, 2) },
            )
        for (followUp in followUps) {
            val a = followUp(byName)
            val b = followUp(recorded)
            for (pages in listOf(null, 1, 2, 3, 4, 5, 8)) assertEquals("pages $pages", a.state(5, pages), b.state(5, pages))
            for (part in 0..9) assertEquals("part $part", a.has(5, part), b.has(5, part))
        }
    }

    @Test
    fun wholeWorkWithUnknownPageCountIsCompleteForAnyCount() {
        val table = empty.merge(listOf(HistoryRecord.wholeWork(42))).table

        assertEquals(HistoryRecord(42, 0, null), table.row(42))
        for (pages in listOf(1, 3, 200)) assertEquals(HistoryState.complete(pages), table.state(42, pages))
        assertEquals(HistoryState.complete(0), table.state(42, null))
        assertTrue(table.has(42, 0))
        assertTrue(table.has(42, 150))
        assertTrue(table.isComplete(42))
    }

    @Test
    fun wholeWorkAbsorbsUnknownCountsAndTakesTheFirstKnownCount() {
        val whole = empty.merge(listOf(HistoryRecord.wholeWork(42))).table

        // Pages found by file name (count unknown) change nothing.
        assertSame(whole, whole.merge(listOf(page(42, 5, 0))).table)
        assertSame(whole, whole.record(42, 3, 0))
        // A page recorded with a known count makes the work complete with that count.
        val known = whole.record(42, 1, 4)
        assertEquals(HistoryRecord(42, 4, null), known.row(42))
        assertEquals(HistoryState.partial(4, 6), known.state(42, 6))

        // The same in the other order: an old record of the whole work completes known pages.
        val partial = empty.record(7, 0, 3)
        assertEquals(HistoryRecord(7, 3, null), partial.merge(listOf(HistoryRecord.wholeWork(7))).table.row(7))
        val byName = empty.merge(listOf(page(8, 0, 0), page(8, 2, 0))).table
        assertEquals(HistoryRecord(8, 1, null), byName.merge(listOf(HistoryRecord.wholeWork(8))).table.row(8))
        val unknownGap = empty.merge(listOf(HistoryRecord(9, 0, pageBits(listOf(1, 3))), HistoryRecord.wholeWork(9))).table
        assertEquals(HistoryRecord(9, 0, null), unknownGap.row(9))
    }

    @Test
    fun pageNumbersOutsideTheLimitAreIgnored() {
        assertNull(HistoryRecord.page(1, MAX_PAGES, 0))
        assertNull(HistoryRecord.page(1, 1_700_000_000, 0))
        assertSame(empty, empty.record(1, 1_700_000_000, 0))
        assertEquals(0, pageBits(listOf(-1, MAX_PAGES, Int.MAX_VALUE)).size)

        val damaged = LongArray(1000) { -1L }
        val table = empty.merge(listOf(HistoryRecord(2, 0, damaged))).table
        assertEquals(HistoryRecord(2, MAX_PAGES, null), table.row(2))
        assertFalse(table.has(2, MAX_PAGES))
    }

    @Test
    fun picturesFoundByNameBecomeHistoryOnlyWhenNotGuessed() {
        assertNull(PictureName(20231115, 3, guessed = true).toHistoryRecord())
        assertEquals(HistoryRecord(42, 1, null), PictureName(42, null).toHistoryRecord())
        assertEquals(HistoryRecord(42, 0, pageBits(listOf(4))), PictureName(42, 4).toHistoryRecord())
    }

    @Test
    fun bulkMergeUnionsOverlapsAndCountsOnlyNewWorks() {
        val table = empty.record(10, 0, 1).record(30, 1, 3).record(50, 0, 2)
        val merge =
            table.merge(
                listOf(
                    page(40, 0, 0),
                    HistoryRecord(30, 3, pageBits(listOf(0, 2))),
                    page(10, 0, 0),
                    page(20, 4, 0),
                    page(20, 5, 0),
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
        val merge = table.merge(listOf(page(10, 0, 0)))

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
