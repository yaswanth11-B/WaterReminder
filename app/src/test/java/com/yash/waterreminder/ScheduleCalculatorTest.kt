package com.yash.waterreminder

import com.yash.waterreminder.alarm.ScheduleCalculator
import com.yash.waterreminder.alarm.ReminderAlarmIdentity
import com.yash.waterreminder.data.ReminderSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.ZoneId

class ScheduleCalculatorTest {

    private val zoneId = ZoneId.of("UTC")

    private val defaultSettings = ReminderSettings(
        enabled = true,
        recipientNumber = "+1234567890",
        startHour = 9,
        startMinute = 0,
        endHour = 16,
        endMinute = 30,
        intervalMinutes = 60
    )

    private val customUserSettings = ReminderSettings(
        enabled = true,
        recipientNumber = "+9876543210",
        startHour = 11,
        startMinute = 54,
        endHour = 16,
        endMinute = 30,
        intervalMinutes = 60
    )

    private fun createEpochMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long {
        val zdt = ZonedDateTime.of(
            LocalDate.of(year, month, day),
            LocalTime.of(hour, minute),
            zoneId
        )
        return zdt.toInstant().toEpochMilli()
    }

    private fun assertTimeEquals(
        expectedYear: Int,
        expectedMonth: Int,
        expectedDay: Int,
        expectedHour: Int,
        expectedMinute: Int,
        actualEpochMillis: Long?
    ) {
        assertNotNull("Scheduled time should not be null", actualEpochMillis)
        val zdt = ZonedDateTime.ofInstant(
            java.time.Instant.ofEpochMilli(actualEpochMillis!!),
            zoneId
        )
        assertEquals("Year mismatch", expectedYear, zdt.year)
        assertEquals("Month mismatch", expectedMonth, zdt.monthValue)
        assertEquals("Day mismatch", expectedDay, zdt.dayOfMonth)
        assertEquals("Hour mismatch", expectedHour, zdt.hour)
        assertEquals("Minute mismatch", expectedMinute, zdt.minute)
    }

    @Test
    fun testBefore9AM_Schedules9AMToday() {
        val fromTime = createEpochMillis(2025, 5, 10, 8, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(defaultSettings, fromTime, zoneId)
        assertTimeEquals(2025, 5, 10, 9, 0, result)
    }

    @Test
    fun testCustomUserStartTime_1154AM_Schedules1154AMToday() {
        val fromTime = createEpochMillis(2025, 5, 10, 8, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(customUserSettings, fromTime, zoneId)
        assertTimeEquals(2025, 5, 10, 11, 54, result)
    }

    @Test
    fun testCustomUserStartTime_1154AM_At1200_Schedules1254PMToday() {
        val fromTime = createEpochMillis(2025, 5, 10, 12, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(customUserSettings, fromTime, zoneId)
        assertTimeEquals(2025, 5, 10, 12, 54, result)
    }

    @Test
    fun testAt1530_Schedules1600Today() {
        val fromTime = createEpochMillis(2025, 5, 10, 15, 30)
        val result = ScheduleCalculator.calculateNextReminderTime(defaultSettings, fromTime, zoneId)
        assertTimeEquals(2025, 5, 10, 16, 0, result)
    }

    @Test
    fun testAt1630_Schedules1154AMTomorrowForCustomSettings() {
        val fromTime = createEpochMillis(2025, 5, 10, 16, 31)
        val result = ScheduleCalculator.calculateNextReminderTime(customUserSettings, fromTime, zoneId)
        assertTimeEquals(2025, 5, 11, 11, 54, result)
    }

    @Test
    fun testYearRollover_Dec31ToJan1() {
        val fromTime = createEpochMillis(2025, 12, 31, 23, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(customUserSettings, fromTime, zoneId)
        assertTimeEquals(2026, 1, 1, 11, 54, result)
    }

    @Test
    fun testDisabledSettings_ReturnsNull() {
        val disabledSettings = customUserSettings.copy(enabled = false)
        val fromTime = createEpochMillis(2025, 5, 10, 8, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(disabledSettings, fromTime, zoneId)
        assertNull("Disabled settings must return null", result)
    }

    @Test
    fun testBlankRecipient_ReturnsNull() {
        val blankSettings = customUserSettings.copy(recipientNumber = "   ")
        val fromTime = createEpochMillis(2025, 5, 10, 8, 0)
        val result = ScheduleCalculator.calculateNextReminderTime(blankSettings, fromTime, zoneId)
        assertNull("Blank recipient must return null", result)
    }

    private fun dndSettings(startHour: Int, endHour: Int, reminderStart: Int = 9, reminderEnd: Int = 16) =
        ReminderSettings(enabled = true, recipientNumber = "+1234567890", startHour = reminderStart,
            endHour = reminderEnd, intervalMinutes = 60, dndEnabled = true,
            dndStartHour = startHour, dndEndHour = endHour)

    @Test
    fun dndDisabled_preservesNormalSchedule() {
        val settings = defaultSettings.copy(dndEnabled = false)
        assertTimeEquals(2025, 5, 10, 9, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 8, 0), zoneId))
    }

    @Test
    fun reminderExactlyAtDndStart_isSkipped() {
        val settings = dndSettings(12, 14)
        assertTrue(ScheduleCalculator.isInsideDnd(settings, createEpochMillis(2025, 5, 10, 12, 0), zoneId))
        assertTimeEquals(2025, 5, 10, 14, 0,
            ScheduleCalculator.calculateNextReminderTime(settings.copy(startHour = 11), createEpochMillis(2025, 5, 10, 11, 0), zoneId))
    }

    @Test
    fun reminderExactlyAtDndEnd_isEligible() {
        val settings = dndSettings(12, 14)
        assertFalse(ScheduleCalculator.isInsideDnd(settings, createEpochMillis(2025, 5, 10, 14, 0), zoneId))
        assertTimeEquals(2025, 5, 10, 14, 0,
            ScheduleCalculator.calculateNextReminderTime(settings.copy(startHour = 11), createEpochMillis(2025, 5, 10, 13, 59), zoneId))
    }

    @Test
    fun dndInsideWindow_skipsSlotsThenResumesAtFirstValidInterval() {
        val settings = dndSettings(12, 14, reminderStart = 11, reminderEnd = 16)
        assertTimeEquals(2025, 5, 10, 11, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 10, 59), zoneId))
        assertTimeEquals(2025, 5, 10, 14, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 11, 0), zoneId))
    }

    @Test
    fun dndCoversEntireWindow_returnsNoReminderAndNoCatchUp() {
        val settings = dndSettings(8, 18, reminderStart = 9, reminderEnd = 12)
        assertNull(ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 9, 30), zoneId))
    }

    @Test
    fun dndCrossesMidnight_andEndBoundaryIsEligible() {
        val settings = dndSettings(22, 6, reminderStart = 5, reminderEnd = 7)
        assertTrue(ScheduleCalculator.isInsideDnd(settings, createEpochMillis(2025, 5, 10, 23, 0), zoneId))
        assertFalse(ScheduleCalculator.isInsideDnd(settings, createEpochMillis(2025, 5, 10, 6, 0), zoneId))
        assertTimeEquals(2025, 5, 10, 6, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 5, 0), zoneId))
    }

    @Test
    fun postCallSms_isBlockedDuringQuietHoursAndAllowedAtEnd() {
        val settings = dndSettings(12, 14)
        assertFalse(ScheduleCalculator.maySendPostCallSms(settings, createEpochMillis(2025, 5, 10, 13, 59), zoneId))
        assertTrue(ScheduleCalculator.maySendPostCallSms(settings, createEpochMillis(2025, 5, 10, 14, 0), zoneId))
    }

    @Test
    fun dndSettingsChange_replacesNextSlotCalculation() {
        val settings = dndSettings(13, 14, reminderStart = 11, reminderEnd = 16)
        assertTimeEquals(2025, 5, 10, 12, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 11, 1), zoneId))
    }

    @Test
    fun noCatchUpAfterQuietHours_returnsNextFutureSlotOnly() {
        val settings = dndSettings(12, 14, reminderStart = 11, reminderEnd = 16)
        assertTimeEquals(2025, 5, 10, 14, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 13, 20), zoneId))
    }

    @Test
    fun settingsChangesKeepTheSameAlarmPendingIntentIdentity() {
        val first = ReminderAlarmIdentity.forSlot(createEpochMillis(2025, 5, 10, 12, 0))
        val replacement = ReminderAlarmIdentity.forSlot(createEpochMillis(2025, 5, 10, 14, 0))
        assertEquals(first.requestCode, replacement.requestCode)
        assertEquals(first.action, replacement.action)
        assertTrue(first.scheduledAt != replacement.scheduledAt)
    }

    @Test
    fun timezoneRecalculation_usesSavedLocalReminderTime() {
        val settings = defaultSettings.copy(startHour = 9, endHour = 12)
        val zone = ZoneId.of("America/Los_Angeles")
        val instant = ZonedDateTime.of(2025, 5, 10, 2, 30, 0, 0, zone).toInstant().toEpochMilli()
        val next = ScheduleCalculator.calculateNextReminderTime(settings, instant, zone)!!
        assertEquals(9, ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(next), zone).hour)
    }

    @Test
    fun rebootRecalculation_resumesAtNextEligibleInterval() {
        val settings = dndSettings(12, 14, reminderStart = 11, reminderEnd = 16)
        val afterRestart = ScheduleCalculator.calculateNextReminderTime(
            settings,
            createEpochMillis(2025, 5, 10, 13, 5),
            zoneId
        )!!
        assertEquals(createEpochMillis(2025, 5, 10, 14, 0), afterRestart)
        assertFalse(ScheduleCalculator.isInsideDnd(settings, afterRestart, zoneId))
    }

    @Test
    fun equalDndEndpoints_areFullDayQuiet() {
        val settings = dndSettings(12, 12)
        assertTrue(ScheduleCalculator.isInsideDnd(settings, createEpochMillis(2025, 5, 10, 11, 59), zoneId))
        assertNull(ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 8, 0), zoneId))
    }

    @Test
    fun overnightReminderWindow_stillHonorsItsEndAndDnd() {
        val settings = dndSettings(23, 2, reminderStart = 22, reminderEnd = 3)
        assertTimeEquals(2025, 5, 11, 2, 0,
            ScheduleCalculator.calculateNextReminderTime(settings, createEpochMillis(2025, 5, 10, 23, 0), zoneId))
    }

    @Test
    fun weeklyMask_skipsUnselectedDaysAndResumesOnSelectedDay() {
        val mondayOnly = defaultSettings.copy(daysOfWeekMask = 1 shl 0)
        val fromTuesday = createEpochMillis(2025, 5, 13, 8, 0)
        assertTimeEquals(2025, 5, 19, 9, 0,
            ScheduleCalculator.calculateNextReminderTime(mondayOnly, fromTuesday, zoneId))
    }

    @Test
    fun weeklyMask_keepsSelectedToday() {
        val mondayOnly = defaultSettings.copy(daysOfWeekMask = 1)
        assertTimeEquals(2025, 5, 12, 9, 0,
            ScheduleCalculator.calculateNextReminderTime(mondayOnly, createEpochMillis(2025, 5, 12, 8, 0), zoneId))
    }

    @Test
    fun staleAlarmForDisabledWeekday_isNoLongerEligible() {
        val mondayOnly = defaultSettings.copy(daysOfWeekMask = 1)
        assertFalse(ScheduleCalculator.isEligibleReminderTime(mondayOnly, createEpochMillis(2025, 5, 13, 9, 0), zoneId))
        assertTrue(ScheduleCalculator.isEligibleReminderTime(mondayOnly, createEpochMillis(2025, 5, 12, 9, 0), zoneId))
    }

    @Test
    fun weeklyOvernightWindow_usesTheSelectedStartDay() {
        val mondayOnly = dndSettings(12, 13, reminderStart = 22, reminderEnd = 2).copy(daysOfWeekMask = 1)
        assertTimeEquals(2025, 5, 13, 0, 0,
            ScheduleCalculator.calculateNextReminderTime(mondayOnly, createEpochMillis(2025, 5, 12, 23, 0), zoneId))
    }

    @Test
    fun noSelectedDays_hasNoScheduledSlots() {
        assertNull(ScheduleCalculator.calculateNextReminderTime(defaultSettings.copy(daysOfWeekMask = 0), createEpochMillis(2025, 5, 10, 8, 0), zoneId))
    }

    @Test
    fun upcomingPreviewContainsOnlyNextSevenCalendarDays() {
        val dailyAtNine = defaultSettings.copy(startHour = 9, endHour = 9, intervalMinutes = 60, daysOfWeekMask = 127)
        val slots = ScheduleCalculator.upcomingReminderTimes(dailyAtNine, createEpochMillis(2025, 5, 10, 8, 0), zoneId, daysAhead = 7)
        assertEquals(7, slots.size)
        assertEquals(createEpochMillis(2025, 5, 16, 9, 0), slots.last())
    }

}
