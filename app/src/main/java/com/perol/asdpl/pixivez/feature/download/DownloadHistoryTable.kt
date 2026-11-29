package com.perol.asdpl.pixivez.feature.download

/**
 * One work in download history, as stored in Room and in backups.
 *
 * [pages] is the page count known when the work was recorded, 0 when unknown (found by file name).
 * [partial] is null when pages 0 until [pages] are all downloaded; otherwise a page bitset.
 * `pages = 0` with `partial = null` is a whole work with an unknown page count, as old download records list works.
 */
internal class HistoryRecord(
    val pid: Int,
    val pages: Int,
    val partial: LongArray?,
) {
    override fun equals(other: Any?): Boolean =
        other is HistoryRecord &&
            pid == other.pid &&
            pages == other.pages &&
            (partial?.let { other.partial?.contentEquals(it) } ?: (other.partial == null))

    override fun hashCode(): Int = (pid * 31 + pages) * 31 + (partial?.contentHashCode() ?: 0)

    override fun toString(): String = "HistoryRecord($pid, $pages, ${partial?.let(::pageList)})"

    companion object {
        /** [pid] downloaded in full, page count unknown. */
        fun wholeWork(pid: Int) = HistoryRecord(pid, 0, null)

        /** Page [part] of [pid]; null for a page number outside [MAX_PAGES]. */
        fun page(
            pid: Int,
            part: Int,
            pages: Int,
        ): HistoryRecord? = if (isValidPage(part)) HistoryRecord(pid, pages, pageBits(listOf(part))) else null
    }
}

/** Upper bound (exclusive) for page numbers and counts; pixiv works have at most 200 pages. */
internal const val MAX_PAGES = 1000

internal fun isValidPage(part: Int) = part in 0 until MAX_PAGES

/** Download state of one work as recorded in history; a value class so lookups do not allocate. */
@JvmInline
internal value class HistoryState private constructor(
    private val bits: Long,
) {
    val isNone: Boolean get() = bits == 0L
    val isComplete: Boolean get() = (bits ushr 32) == COMPLETE
    val isPartial: Boolean get() = (bits ushr 32) == PARTIAL
    val downloaded: Int get() = ((bits ushr 16) and 0xFFFF).toInt()
    val pages: Int get() = (bits and 0xFFFF).toInt()

    override fun toString(): String =
        when {
            isNone -> "None"
            isComplete -> "Complete($pages)"
            else -> "Partial($downloaded/$pages)"
        }

    companion object {
        private const val COMPLETE = 1L
        private const val PARTIAL = 2L
        val NONE = HistoryState(0)

        fun complete(pages: Int) = HistoryState((COMPLETE shl 32) or clampPages(pages).toLong())

        fun partial(
            downloaded: Int,
            pages: Int,
        ) = HistoryState((PARTIAL shl 32) or (clampPages(downloaded).toLong() shl 16) or clampPages(pages).toLong())
    }
}

/** Result of [DownloadHistoryTable.merge]: the new table, the works whose rows changed, and how many works are new. */
internal class HistoryMerge(
    val table: DownloadHistoryTable,
    val changed: IntArray,
    val added: Int,
)

/**
 * Immutable download history: one sorted `long` per work plus page bitsets for partially downloaded works.
 *
 * ```
 *  63              32 31  30         16 15            0
 * ┌──────────────────┬───┬─────────────┬───────────────┐
 * │    pid           │ P │  reserved   │  pages        │
 * └──────────────────┴───┴─────────────┴───────────────┘
 * ```
 * P = 0: pages 0 until `pages` are downloaded; with `pages` = 0, every page of a work whose page count is unknown.
 * P = 1: the downloaded pages are in [partial].
 * Sorting the longs sorts by pid. Queries never lock or allocate; writes return a new table.
 */
internal class DownloadHistoryTable private constructor(
    private val buffer: Buffer,
    /** Number of works. */
    val size: Int,
    private val partial: Map<Int, LongArray>,
) {
    /** Entry storage that later tables may share: a write appends in place only if nobody appended past [used] yet. */
    private class Buffer(
        val entries: LongArray,
        var used: Int,
    )

    private val entries get() = buffer.entries

    /**
     * State of [pid] for a work that now has [currentPages] pages. Pages past the count known when the work was
     * recorded count as not downloaded. Without any known page count, a recorded work counts as complete.
     */
    fun state(
        pid: Int,
        currentPages: Int?,
    ): HistoryState {
        val index = indexOf(pid)
        if (index < 0) return HistoryState.NONE
        val entry = entries[index]
        val recorded = pagesOf(entry)
        val total = currentPages?.takeIf { it > 0 } ?: recorded
        if (!isPartial(entry)) {
            return if (total <= recorded || recorded == 0) HistoryState.complete(total) else HistoryState.partial(recorded, total)
        }
        val bits = partial.getValue(pid)
        if (total <= 0) return HistoryState.complete(countPages(bits, Int.MAX_VALUE))
        val downloaded = countPages(bits, total)
        return when {
            downloaded >= total -> HistoryState.complete(total)
            downloaded == 0 -> HistoryState.NONE
            else -> HistoryState.partial(downloaded, total)
        }
    }

    fun has(
        pid: Int,
        part: Int,
    ): Boolean {
        val index = indexOf(pid)
        if (index < 0 || part < 0) return false
        val entry = entries[index]
        if (isPartial(entry)) return hasPage(partial.getValue(pid), part)
        val recorded = pagesOf(entry)
        return recorded == 0 || part < recorded
    }

    /** Whether every page known for [pid] is downloaded. */
    fun isComplete(pid: Int): Boolean {
        val index = indexOf(pid)
        return index >= 0 && !isPartial(entries[index])
    }

    fun row(pid: Int): HistoryRecord? {
        val index = indexOf(pid)
        return if (index < 0) null else rowAt(index)
    }

    fun rows(): List<HistoryRecord> = List(size, ::rowAt)

    /** Adds page [part] of [pid]; [pages] is the work's page count, or 0 when unknown. */
    fun record(
        pid: Int,
        part: Int,
        pages: Int,
    ): DownloadHistoryTable {
        require(pid > 0) { "Invalid work ID $pid" }
        val page = part.coerceAtLeast(0)
        if (!isValidPage(page)) return this
        val count = clampPages(pages)
        val index = indexOf(pid)
        if (index >= 0 && has(pid, page) && count <= pagesOf(entries[index])) return this
        val merged = if (index < 0) Pages.of(count, pageBits(listOf(page))) else Pages.at(this, index).union(count, pageBits(listOf(page)))
        return if (index >= 0) replaceAt(index, pid, merged) else insert(-index - 1, pid, merged)
    }

    /** Unions [records] into the table in one pass and publishes them as one new table. */
    fun merge(records: Collection<HistoryRecord>): HistoryMerge {
        val incoming = collapse(records)
        if (incoming.isEmpty()) return HistoryMerge(this, IntArray(0), 0)
        val merged = LongArray(size + incoming.size)
        val bits = HashMap(partial)
        val changed = IntArray(incoming.size)
        var changedCount = 0
        var added = 0
        var out = 0
        var old = 0

        fun put(
            pid: Int,
            pages: Pages,
        ) {
            merged[out++] = encode(pid, pages.bits != null, pages.count)
            if (pages.bits == null) bits.remove(pid) else bits[pid] = pages.bits
        }
        for ((pid, pages) in incoming) {
            while (old < size && pidOf(entries[old]) < pid) merged[out++] = entries[old++]
            if (old < size && pidOf(entries[old]) == pid) {
                val current = Pages.at(this, old++)
                val union = current.union(pages.count, pages.bits)
                if (union != current) changed[changedCount++] = pid
                put(pid, union)
            } else {
                added++
                changed[changedCount++] = pid
                put(pid, pages)
            }
        }
        while (old < size) merged[out++] = entries[old++]
        if (changedCount == 0) return HistoryMerge(this, IntArray(0), 0)
        return HistoryMerge(DownloadHistoryTable(Buffer(merged, out), out, bits), changed.copyOf(changedCount), added)
    }

    private fun rowAt(index: Int): HistoryRecord {
        val entry = entries[index]
        val pid = pidOf(entry)
        return HistoryRecord(pid, pagesOf(entry), if (isPartial(entry)) partial.getValue(pid).copyOf() else null)
    }

    private fun indexOf(pid: Int): Int {
        var low = 0
        var high = size - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            val value = pidOf(entries[mid])
            when {
                value < pid -> low = mid + 1
                value > pid -> high = mid - 1
                else -> return mid
            }
        }
        return -(low + 1)
    }

    private fun replaceAt(
        index: Int,
        pid: Int,
        pages: Pages,
    ): DownloadHistoryTable {
        val copy = entries.copyOf(size)
        copy[index] = encode(pid, pages.bits != null, pages.count)
        return DownloadHistoryTable(Buffer(copy, size), size, partialWith(pid, pages.bits))
    }

    private fun insert(
        at: Int,
        pid: Int,
        pages: Pages,
    ): DownloadHistoryTable {
        val entry = encode(pid, pages.bits != null, pages.count)
        val bits = partialWith(pid, pages.bits)
        if (at == size) {
            val appended =
                synchronized(buffer) {
                    if (buffer.used == size && size < entries.size) {
                        entries[size] = entry
                        buffer.used = size + 1
                        true
                    } else {
                        false
                    }
                }
            if (appended) return DownloadHistoryTable(buffer, size + 1, bits)
        }
        val grown = LongArray(size + 1 + (size shr 1).coerceAtLeast(16))
        entries.copyInto(grown, 0, 0, at)
        grown[at] = entry
        entries.copyInto(grown, at + 1, at, size)
        return DownloadHistoryTable(Buffer(grown, size + 1), size + 1, bits)
    }

    private fun partialWith(
        pid: Int,
        bits: LongArray?,
    ): Map<Int, LongArray> =
        when {
            bits != null -> HashMap(partial).apply { put(pid, bits) }
            pid in partial -> HashMap(partial).apply { remove(pid) }
            else -> partial
        }

    /** A normalized page set: [bits] null means pages 0 until [count] are all downloaded. */
    private class Pages private constructor(
        val count: Int,
        val bits: LongArray?,
    ) {
        /** A whole work with an unknown page count. */
        val isWholeWork get() = bits == null && count == 0

        /**
         * Union of two page sets. A whole work of unknown size absorbs page records of unknown size; the first known
         * page count makes it complete with that count, since the whole work was downloaded when it had that many pages.
         */
        fun union(
            otherCount: Int,
            otherBits: LongArray?,
        ): Pages {
            if (isWholeWork || (otherBits == null && otherCount == 0)) {
                val known = maxOf(count, clampPages(otherCount))
                return if (known > 0) Pages(known, null) else WHOLE_WORK
            }
            return of(maxOf(count, otherCount), or(bits ?: fullBits(count), otherBits ?: fullBits(otherCount)))
        }

        override fun equals(other: Any?): Boolean =
            other is Pages &&
                count == other.count &&
                (bits?.let { other.bits?.contentEquals(it) } ?: (other.bits == null))

        override fun hashCode(): Int = count * 31 + (bits?.contentHashCode() ?: 0)

        companion object {
            val WHOLE_WORK = Pages(0, null)

            fun at(
                table: DownloadHistoryTable,
                index: Int,
            ): Pages {
                val entry = table.entries[index]
                return Pages(pagesOf(entry), if (isPartial(entry)) table.partial.getValue(pidOf(entry)) else null)
            }

            /**
             * Pages 0 until k and nothing else become complete with k pages unless a larger count is known, so works
             * found by file name (count unknown) stay out of the bitset map. Both forms answer every query alike.
             */
            fun of(
                count: Int,
                bits: LongArray?,
            ): Pages {
                val pages = clampPages(count)
                if (bits == null) return if (pages == 0) WHOLE_WORK else Pages(pages, null)
                val valid = trim(limit(bits))
                if (valid.isEmpty()) return of(pages, pageBits(listOf(0)))
                val leading = leadingPages(valid)
                return if (leading == countPages(valid, MAX_PAGES) && pages <= leading) Pages(leading, null) else Pages(pages, valid)
            }
        }
    }

    companion object {
        val EMPTY = DownloadHistoryTable(Buffer(LongArray(0), 0), 0, emptyMap())

        private const val PARTIAL_FLAG = 1L shl 31
        private const val PAGES_MASK = 0xFFFFL

        private fun encode(
            pid: Int,
            partial: Boolean,
            pages: Int,
        ): Long = (pid.toLong() shl 32) or (if (partial) PARTIAL_FLAG else 0L) or (pages.toLong() and PAGES_MASK)

        private fun pidOf(entry: Long): Int = (entry ushr 32).toInt()

        private fun pagesOf(entry: Long): Int = (entry and PAGES_MASK).toInt()

        private fun isPartial(entry: Long): Boolean = entry and PARTIAL_FLAG != 0L

        /** Sorts by pid and unions duplicates; invalid IDs are dropped. */
        private fun collapse(records: Collection<HistoryRecord>): List<Pair<Int, Pages>> {
            // A primitive comparison: sortedBy would box both IDs on every comparison of ~200k records.
            val sorted = records.filter { it.pid > 0 }.sortedWith { a, b -> a.pid.compareTo(b.pid) }
            val result = ArrayList<Pair<Int, Pages>>(sorted.size)
            for (record in sorted) {
                val last = result.lastOrNull()
                if (last?.first == record.pid) {
                    result[result.lastIndex] = record.pid to last.second.union(record.pages, record.partial)
                } else {
                    result += record.pid to Pages.of(record.pages, record.partial)
                }
            }
            return result
        }
    }
}

private fun clampPages(pages: Int): Int = pages.coerceIn(0, MAX_PAGES)

/** Bitset of [pages]; page numbers outside [MAX_PAGES] are ignored. */
internal fun pageBits(pages: Iterable<Int>): LongArray {
    val valid = pages.filter(::isValidPage)
    val max = valid.maxOrNull() ?: return LongArray(0)
    val bits = LongArray(max / 64 + 1)
    for (page in valid) bits[page / 64] = bits[page / 64] or (1L shl (page % 64))
    return bits
}

/** Drops pages at or above [MAX_PAGES], such as from a damaged row. */
private fun limit(bits: LongArray): LongArray {
    val words = (MAX_PAGES + 63) / 64
    val tail = MAX_PAGES % 64
    if (bits.size < words || (bits.size == words && (tail == 0 || bits[words - 1] ushr tail == 0L))) return bits
    return bits.copyOf(words).also { if (tail != 0) it[words - 1] = it[words - 1] and ((1L shl tail) - 1) }
}

/** Number of pages set from page 0 without a gap. */
private fun leadingPages(bits: LongArray): Int {
    var count = 0
    for (word in bits) {
        if (word == -1L) {
            count += 64
        } else {
            return count + java.lang.Long.numberOfTrailingZeros(word.inv())
        }
    }
    return count
}

internal fun pageList(bits: LongArray): List<Int> = (0 until bits.size * 64).filter { hasPage(bits, it) }

private fun hasPage(
    bits: LongArray,
    page: Int,
): Boolean = page / 64 < bits.size && bits[page / 64] and (1L shl (page % 64)) != 0L

/** Number of set pages below [limit]. */
private fun countPages(
    bits: LongArray,
    limit: Int,
): Int {
    var count = 0
    for (word in bits.indices) {
        val start = word * 64
        if (start >= limit) break
        val remaining = limit - start
        val mask = if (remaining >= 64) -1L else (1L shl remaining) - 1
        count += java.lang.Long.bitCount(bits[word] and mask)
    }
    return count
}

private fun fullBits(pages: Int): LongArray = pageBits(0 until pages)

private fun or(
    a: LongArray,
    b: LongArray,
): LongArray = LongArray(maxOf(a.size, b.size)) { (a.getOrElse(it) { 0L }) or (b.getOrElse(it) { 0L }) }

private fun trim(bits: LongArray): LongArray {
    var size = bits.size
    while (size > 0 && bits[size - 1] == 0L) size--
    return if (size == bits.size) bits else bits.copyOf(size)
}

/** Little-endian bytes of a page bitset, without trailing zero bytes. */
internal fun pageBitsToBytes(bits: LongArray): ByteArray {
    val bytes = ByteArray(bits.size * 8) { (bits[it / 8] ushr (8 * (it % 8))).toByte() }
    var size = bytes.size
    while (size > 0 && bytes[size - 1] == 0.toByte()) size--
    return bytes.copyOf(size)
}

internal fun pageBitsFromBytes(bytes: ByteArray): LongArray =
    LongArray((bytes.size + 7) / 8) { word ->
        var value = 0L
        for (byte in 0 until 8) {
            val index = word * 8 + byte
            if (index < bytes.size) value = value or ((bytes[index].toLong() and 0xFF) shl (8 * byte))
        }
        value
    }
