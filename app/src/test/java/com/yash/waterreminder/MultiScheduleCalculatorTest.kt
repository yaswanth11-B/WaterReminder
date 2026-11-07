package com.yash.waterreminder

import com.yash.waterreminder.alarm.MultiScheduleCalculator
import com.yash.waterreminder.data.ReminderSchedule
import com.yash.waterreminder.data.QuietHoursSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class MultiScheduleCalculatorTest {
    private val zone = ZoneId.of("UTC")

    @Test fun mergesOverlappingSchedules() {
        val now = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val first = ReminderSchedule(id = 1, startHour = 9, endHour = 9, intervalMinutes = 60)
        val second = first.copy(id = 2, name = "second")
        val hit = MultiScheduleCalculator.upcoming(listOf(first, second), now, 1, zone).first()
        assertEquals(setOf(1L, 2L), hit.scheduleIds)
    }

    @Test fun specificTimesHonorWeekdayMask() {
        val monday = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_SPECIFIC, specificTimes = "09:00,13:00", daysOfWeekMask = 1)
        assertEquals(2, MultiScheduleCalculator.upcoming(listOf(schedule), monday, 0, zone).size)
    }

    @Test fun skipsNonexistentDaylightSavingTime() {
        val zoneId = ZoneId.of("America/New_York")
        val start = LocalDate.of(2026, 3, 8).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_SPECIFIC, specificTimes = "02:30")
        assertTrue(MultiScheduleCalculator.upcoming(listOf(schedule), start, 0, zoneId).isEmpty())
    }

    @Test fun overnightIntervalKeepsItsStartingWeekdaySelection() {
        val mondayAtMidnight = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val mondayOnly = ReminderSchedule(startHour = 23, startMinute = 0, endHour = 2, endMinute = 0, intervalMinutes = 60, daysOfWeekMask = 1)
        val times = MultiScheduleCalculator.upcoming(listOf(mondayOnly), mondayAtMidnight, 1, zone).map { java.time.Instant.ofEpochMilli(it.epochMillis).atZone(zone).toLocalDateTime().toString() }
        assertTrue(times.contains("2026-01-06T01:00"))
    }

    @Test fun fixedIntervalUsesOneHourSteps() {
        val mondayAtMidnight = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_FIXED_INTERVAL, startHour = 9, endHour = 12, intervalMinutes = 30)
        val times = MultiScheduleCalculator.upcoming(listOf(schedule), mondayAtMidnight, 0, zone).map { java.time.Instant.ofEpochMilli(it.epochMillis).atZone(zone).hour }
        assertEquals(listOf(9, 10, 11, 12), times)
    }

    @Test fun customIntervalUsesConfiguredStepAndIncludesEnd() {
        val monday = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_CUSTOM_INTERVAL, startHour = 9, endHour = 11, intervalMinutes = 45)
        val times = MultiScheduleCalculator.upcoming(listOf(schedule), monday, 0, zone).map { java.time.Instant.ofEpochMilli(it.epochMillis).atZone(zone).toLocalTime().toString() }
        assertEquals(listOf("09:00", "09:45", "10:30"), times)
    }

    @Test fun pausedScheduleProducesNoOccurrences() {
        val monday = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(enabled = false)
        assertTrue(MultiScheduleCalculator.upcoming(listOf(schedule), monday, 7, zone).isEmpty())
    }

    @Test fun quietHoursFilterSchedulePreviews() {
        val monday = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_SPECIFIC, specificTimes = "06:30,09:00")
        val quiet = QuietHoursSettings(enabled = true, startHour = 22, endHour = 7)
        val times = MultiScheduleCalculator.upcoming(listOf(schedule), monday, 0, zone, quiet).map { java.time.Instant.ofEpochMilli(it.epochMillis).atZone(zone).hour }
        assertEquals(listOf(9), times)
    }

    @Test fun repeatedFallBackWallClockTimeRunsOnlyOnce() {
        val zoneId = ZoneId.of("America/New_York")
        val start = LocalDate.of(2026, 11, 1).atStartOfDay(zoneId).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_SPECIFIC, specificTimes = "01:30")
        val hits = MultiScheduleCalculator.upcoming(listOf(schedule), start, 0, zoneId)
        assertEquals(1, hits.size)
    }

    @Test fun scheduleRetainsLocalWallClockTimeAcrossZones() {
        val local = LocalDate.of(2026, 1, 5).atStartOfDay(zone).toInstant().toEpochMilli()
        val schedule = ReminderSchedule(mode = ReminderSchedule.MODE_SPECIFIC, specificTimes = "09:00")
        val utc = MultiScheduleCalculator.upcoming(listOf(schedule), local, 0, ZoneId.of("UTC")).single().epochMillis
        val kolkata = MultiScheduleCalculator.upcoming(listOf(schedule), local, 0, ZoneId.of("Asia/Kolkata")).single().epochMillis
        assertTrue(utc != kolkata)
        assertEquals(9, java.time.Instant.ofEpochMilli(utc).atZone(ZoneId.of("UTC")).hour)
        assertEquals(9, java.time.Instant.ofEpochMilli(kolkata).atZone(ZoneId.of("Asia/Kolkata")).hour)
    }
}
