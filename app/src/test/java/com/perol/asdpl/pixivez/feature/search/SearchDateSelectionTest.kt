package com.perol.asdpl.pixivez.feature.search

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SearchDateSelectionTest {
    @Test
    fun materialPickerSelectionKeepsTheLocalCalendarDay() {
        val localDate =
            Calendar.getInstance(TimeZone.getTimeZone("Pacific/Auckland")).apply {
                clear()
                set(2026, Calendar.NOVEMBER, 28)
            }
        val pickerDate =
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                timeInMillis = localDate.utcDateSelection()
            }

        assertEquals(2026, pickerDate.get(Calendar.YEAR))
        assertEquals(Calendar.NOVEMBER, pickerDate.get(Calendar.MONTH))
        assertEquals(28, pickerDate.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, pickerDate.get(Calendar.HOUR_OF_DAY))
    }
}
