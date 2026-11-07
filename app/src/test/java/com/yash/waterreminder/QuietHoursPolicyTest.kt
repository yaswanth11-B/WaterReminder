package com.yash.waterreminder

import com.yash.waterreminder.alarm.QuietHoursPolicy
import com.yash.waterreminder.data.QuietHoursSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class QuietHoursPolicyTest {
    private val zone = ZoneId.of("UTC")
    private fun at(value: String) = LocalDateTime.parse(value).atZone(zone).toInstant().toEpochMilli()

    @Test fun overnightQuietPeriodContinuesIntoNextDay() {
        val quiet = QuietHoursSettings(enabled = true, startHour = 22, endHour = 7)
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-05T23:15:00"), zone))
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-06T06:59:00"), zone))
        assertFalse(QuietHoursPolicy.isQuiet(quiet, at("2026-01-06T07:00:00"), zone))
    }

    @Test fun fullDayQuietHoursAreSupported() {
        val quiet = QuietHoursSettings(enabled = true, startHour = 0, startMinute = 0, endHour = 0, endMinute = 0)
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-05T12:00:00"), zone))
    }

    @Test fun holidaySuspensionIncludesBothBoundaryDates() {
        val quiet = QuietHoursSettings(holidayEnabled = true, holidayStartDate = "2026-01-10", holidayEndDate = "2026-01-12")
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-10T08:00:00"), zone))
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-12T23:00:00"), zone))
        assertFalse(QuietHoursPolicy.isQuiet(quiet, at("2026-01-13T00:00:00"), zone))
    }

    @Test fun invalidWeekdayOverrideIsRejected() {
        val quiet = QuietHoursSettings(weekdayOverrides = "8,22,0,7,0,true,false")
        assertFalse(QuietHoursPolicy.isValid(quiet))
    }

    @Test fun weekdayOverrideReplacesDefaultWindowForThatDay() {
        val quiet = QuietHoursSettings(
            enabled = true,
            startHour = 22,
            endHour = 7,
            weekdayOverrides = "1,10,0,11,0,true,false"
        )
        assertTrue(QuietHoursPolicy.isQuiet(quiet, at("2026-01-05T10:30:00"), zone))
        assertFalse(QuietHoursPolicy.isQuiet(quiet, at("2026-01-05T23:00:00"), zone))
    }
}
