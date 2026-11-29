package com.perol.asdpl.pixivez.feature.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

class SearchFiltersTest {
    @Test
    fun defaultsAndOldestUseRegularSearch() {
        for (premium in listOf(false, true)) {
            val defaults = SearchFilters().request("ミク", premium)
            assertEquals("ミク", defaults.word)
            assertEquals("date_desc", defaults.sort)
            assertEquals("partial_match_for_tags", defaults.target)
            assertNull(defaults.startDate)
            assertNull(defaults.endDate)
            assertFalse(defaults.preview)

            val oldest = SearchFilters(sort = SearchSort.Oldest).request("ミク", premium)
            assertEquals("date_asc", oldest.sort)
            assertFalse(oldest.preview)
        }
    }

    @Test
    fun onlyNonPremiumPopularUsesThePreviewEndpoint() {
        val filters = SearchFilters(sort = SearchSort.Popular)
        val premium = filters.request("ミク", premium = true)
        val free = filters.request("ミク", premium = false)
        assertEquals("popular_desc", premium.sort)
        assertEquals("popular_desc", free.sort)
        assertFalse(premium.preview)
        assertTrue(free.preview)
    }

    @Test
    fun mapsEveryIllustrationAndNovelTarget() {
        val expected =
            mapOf(
                SearchMatch.PartialTag to "partial_match_for_tags",
                SearchMatch.ExactTag to "exact_match_for_tags",
                SearchMatch.TitleAndCaption to "title_and_caption",
                SearchMatch.Text to "text",
                SearchMatch.Keyword to "keyword",
            )
        assertEquals(SearchMatch.entries.toSet(), expected.keys)
        for ((match, target) in expected) {
            assertEquals(target, SearchFilters(match = match).request("ミク", premium = false).target)
        }
    }

    @Test
    fun presetsUseCalendarDatesAndClampAtTheEndOfTheMonth() {
        val today =
            GregorianCalendar(TimeZone.getTimeZone("Asia/Tokyo")).apply {
                clear()
                set(2024, Calendar.MARCH, 31, 0, 10)
            }
        val starts =
            mapOf(
                SearchPeriod.Day to "2024-03-30",
                SearchPeriod.Week to "2024-03-24",
                SearchPeriod.Month to "2024-02-29",
                SearchPeriod.HalfYear to "2023-09-30",
                SearchPeriod.Year to "2023-03-31",
            )
        for ((period, start) in starts) {
            val request = SearchFilters(period = period).request("ミク", premium = false, today)
            assertEquals(start, request.startDate)
            assertEquals("2024-03-31", request.endDate)
        }
        assertEquals(Calendar.MARCH, today.get(Calendar.MONTH))
        assertEquals(
            "within_last_week",
            SearchFilters(period = SearchPeriod.Week).request("ミク", premium = false, today).previewDuration,
        )
    }

    @Test
    fun customRangeUsesPickerUtcDaysAndAllowsOneDay() {
        val day =
            GregorianCalendar(TimeZone.getTimeZone("UTC"))
                .apply {
                    clear()
                    set(2026, Calendar.NOVEMBER, 28)
                }.timeInMillis
        val request =
            SearchFilters(
                period = SearchPeriod.Custom,
                customRange = SearchDateRange(day, day),
            ).request("ミク", premium = false)
        assertEquals("2026-11-28", request.startDate)
        assertEquals("2026-11-28", request.endDate)
        assertNull(request.previewDuration)
    }

    @Test
    fun bookmarkThresholdOnlyChangesTheRequestAndCanBeRemoved() {
        val query = "初音ミク 風景"
        val filters = SearchFilters(bookmarkCount = 1000)
        assertEquals("初音ミク 風景 1000users入り", filters.request(query, premium = false).word)
        assertEquals("空 1000users入り", filters.request("空", premium = false).word)
        assertEquals(query, filters.copy(bookmarkCount = null).request(query, premium = false).word)
    }

    @Test
    fun eachNonDefaultControlEnablesReset() {
        val defaults = SearchFilters()
        assertFalse(defaults.isActive)
        assertTrue(defaults.copy(sort = SearchSort.Oldest).isActive)
        assertTrue(defaults.copy(match = SearchMatch.Text).isActive)
        assertTrue(defaults.copy(period = SearchPeriod.Day).isActive)
        assertTrue(defaults.copy(bookmarkCount = 100).isActive)
    }
}
