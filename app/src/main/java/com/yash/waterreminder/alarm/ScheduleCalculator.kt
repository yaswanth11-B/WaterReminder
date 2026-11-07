package com.yash.waterreminder.alarm

import com.yash.waterreminder.data.ReminderSettings
import java.time.Instant
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

object ScheduleCalculator {
    fun calculateNextReminderTime(
        settings: ReminderSettings,
        fromEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? {
        if (!settings.enabled || settings.recipientNumber.isBlank()) return null

        return upcomingReminderTimes(settings, fromEpochMillis, zoneId, daysAhead = 9).firstOrNull()
    }

    /** Returns real eligible slots in the next calendar days; never includes past catch-up slots. */
    fun upcomingReminderTimes(
        settings: ReminderSettings,
        fromEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        daysAhead: Int = 7
    ): List<Long> {
        if (!settings.enabled || settings.recipientNumber.isBlank() || (settings.daysOfWeekMask and 0x7f) == 0) return emptyList()
        val fromDate = Instant.ofEpochMilli(fromEpochMillis).atZone(zoneId).toLocalDate()
        val horizonDays = daysAhead.coerceAtLeast(1).toLong()
        val horizonEnd = fromDate.plusDays(horizonDays)
        return (-1L..horizonDays).flatMap { offset ->
            val anchorDate = fromDate.plusDays(offset)
            if (!isDayEnabled(settings.daysOfWeekMask, anchorDate.dayOfWeek)) emptyList()
            else slotsForAnchor(settings, anchorDate, zoneId)
        }.asSequence()
            .filter { it > fromEpochMillis }
            .filter { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() < horizonEnd }
            .filterNot { isInsideDnd(settings, it, zoneId) }
            .distinct()
            .sorted()
            .toList()
    }

    private fun slotsForAnchor(settings: ReminderSettings, anchorDate: LocalDate, zoneId: ZoneId): List<Long> {
        val start = safeTime(settings.startHour, settings.startMinute)
        val end = safeTime(settings.endHour, settings.endMinute)
        val startMinute = start.hour * 60 + start.minute
        val endMinute = end.hour * 60 + end.minute
        val finalMinute = if (start > end) endMinute + 24 * 60 else endMinute
        val interval = settings.intervalMinutes.coerceAtLeast(1)
        val slots = ArrayList<Long>()
        var offset = startMinute
        while (offset <= finalMinute) {
            val date = anchorDate.plusDays((offset / (24 * 60)).toLong())
            val minuteOfDay = offset % (24 * 60)
            val time = LocalTime.of(minuteOfDay / 60, minuteOfDay % 60)
            slots += ZonedDateTime.of(date, time, zoneId).toInstant().toEpochMilli()
            offset += interval
        }
        return slots
    }

    private fun isDayEnabled(mask: Int, day: DayOfWeek): Boolean = (mask and (1 shl (day.value - 1))) != 0

    fun isEligibleReminderTime(
        settings: ReminderSettings,
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!settings.enabled || settings.recipientNumber.isBlank()) return false
        val date = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalDate()
        return sequenceOf(date, date.minusDays(1))
            .filter { isDayEnabled(settings.daysOfWeekMask, it.dayOfWeek) }
            .any { anchor -> epochMillis in slotsForAnchor(settings, anchor, zoneId) }
    }

    /** DND uses [start, end): its start is quiet and its end is eligible. */
    fun isInsideDnd(
        settings: ReminderSettings,
        epochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (!settings.dndEnabled) return false
        val start = safeTime(settings.dndStartHour, settings.dndStartMinute)
        val end = safeTime(settings.dndEndHour, settings.dndEndMinute)
        val time = Instant.ofEpochMilli(epochMillis).atZone(zoneId).toLocalTime()
        return when {
            start == end -> true // Equal endpoints mean a full-day quiet period.
            start < end -> !time.isBefore(start) && time.isBefore(end)
            else -> !time.isBefore(start) || time.isBefore(end) // Crosses midnight.
        }
    }

    fun maySendPostCallSms(settings: ReminderSettings, epochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): Boolean =
        !isInsideDnd(settings, epochMillis, zoneId)

    private fun safeTime(hour: Int, minute: Int) = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun getRequestCodeForSlot(slotEpochMillis: Long, zoneId: ZoneId = ZoneId.systemDefault()): Int {
        val zdt = ZonedDateTime.ofInstant(Instant.ofEpochMilli(slotEpochMillis), zoneId)
        return String.format(Locale.US, "%02d%02d%02d%02d", zdt.monthValue, zdt.dayOfMonth, zdt.hour, zdt.minute).toInt()
    }
}
