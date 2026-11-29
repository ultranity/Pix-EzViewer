package com.perol.asdpl.pixivez.feature.search

import java.io.Serializable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal enum class SearchSort(
    val apiValue: String,
) {
    Newest("date_desc"),
    Oldest("date_asc"),
    Popular("popular_desc"),
}

internal enum class SearchMatch(
    val apiValue: String,
) {
    PartialTag("partial_match_for_tags"),
    ExactTag("exact_match_for_tags"),
    TitleAndCaption("title_and_caption"),
    Text("text"),
    Keyword("keyword"),
}

internal data class SearchDateRange(
    val start: Long,
    val end: Long,
) : Serializable

internal enum class SearchPeriod(
    val previewDuration: String? = null,
) {
    Any,
    Day("within_last_day"),
    Week("within_last_week"),
    Month("within_last_month"),
    HalfYear,
    Year,
    Custom,
    ;

    fun resolve(
        today: Calendar,
        custom: SearchDateRange?,
    ): Pair<String?, String?> =
        when (this) {
            Any -> null to null
            Custom -> requireNotNull(custom).let { pickerDate(it.start) to pickerDate(it.end) }
            else -> {
                val start =
                    (today.clone() as Calendar).apply {
                        when (this@SearchPeriod) {
                            Day -> add(Calendar.DAY_OF_MONTH, -1)
                            Week -> add(Calendar.DAY_OF_MONTH, -7)
                            Month -> add(Calendar.MONTH, -1)
                            HalfYear -> add(Calendar.MONTH, -6)
                            Year -> add(Calendar.YEAR, -1)
                            Any, Custom -> error("Expected a date preset")
                        }
                    }
                apiDate(start.time, start.timeZone) to apiDate(today.time, today.timeZone)
            }
        }
}

private fun pickerDate(millis: Long) = apiDate(Date(millis), TimeZone.getTimeZone("UTC"))

private fun apiDate(
    date: Date,
    zone: TimeZone,
) = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = zone }.format(date)

internal data class SearchFilters(
    val sort: SearchSort = SearchSort.Newest,
    val match: SearchMatch = SearchMatch.PartialTag,
    val period: SearchPeriod = SearchPeriod.Any,
    val customRange: SearchDateRange? = null,
    val bookmarkCount: Int? = null,
) : Serializable {
    val isActive: Boolean
        get() =
            sort != SearchSort.Newest ||
                match != SearchMatch.PartialTag ||
                period != SearchPeriod.Any ||
                bookmarkCount != null

    fun request(
        query: String,
        premium: Boolean,
        today: Calendar = Calendar.getInstance(),
    ): SearchRequest {
        val (start, end) = period.resolve(today, customRange)
        return SearchRequest(
            word = bookmarkCount?.let { "$query ${it}users入り" } ?: query,
            sort = sort.apiValue,
            target = match.apiValue,
            startDate = start,
            endDate = end,
            preview = sort == SearchSort.Popular && !premium,
            previewDuration = period.previewDuration,
        )
    }
}

internal data class SearchRequest(
    val word: String,
    val sort: String,
    val target: String,
    val startDate: String?,
    val endDate: String?,
    val preview: Boolean,
    val previewDuration: String?,
)
