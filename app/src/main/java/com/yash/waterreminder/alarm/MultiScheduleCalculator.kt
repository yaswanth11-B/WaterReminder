package com.yash.waterreminder.alarm

import com.yash.waterreminder.data.ReminderSchedule
import com.yash.waterreminder.data.QuietHoursSettings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

data class ScheduleOccurrence(val epochMillis: Long, val scheduleIds: Set<Long>)

/** Uses local wall-clock values and ZoneRules; nonexistent DST times are skipped and repeated
 * wall-clock values collapse to one instant per local date/time. */
object MultiScheduleCalculator {
    fun upcoming(schedules: List<ReminderSchedule>, fromMillis: Long, daysAhead: Int = 8, zone: ZoneId = ZoneId.systemDefault(), quietHours: QuietHoursSettings? = null): List<ScheduleOccurrence> {
        val from = Instant.ofEpochMilli(fromMillis)
        val startDate = from.atZone(zone).toLocalDate()
        val merged = sortedMapOf<Long, MutableSet<Long>>()
        schedules.filter { it.enabled && it.daysOfWeekMask and 0x7f != 0 && (it.mode == ReminderSchedule.MODE_SPECIFIC || it.intervalMinutes in 1..1440) }.forEach { schedule ->
            for (offset in 0..daysAhead) {
                val date = startDate.plusDays(offset.toLong())
                if ((schedule.daysOfWeekMask and (1 shl (date.dayOfWeek.value - 1))) == 0) continue
                val dateTimes = if (schedule.mode == ReminderSchedule.MODE_SPECIFIC) {
                    schedule.specificTimes.split(',').mapNotNull { raw -> runCatching { date.atTime(LocalTime.parse(raw.trim())) }.getOrNull() }
                } else {
                    val begin = LocalTime.of(schedule.startHour.coerceIn(0,23), schedule.startMinute.coerceIn(0,59))
                    val end = LocalTime.of(schedule.endHour.coerceIn(0,23), schedule.endMinute.coerceIn(0,59))
                    val result = mutableListOf<LocalDateTime>()
                    var minute = begin.toSecondOfDay() / 60
                    val endMinute = end.toSecondOfDay() / 60
                    val span = if (endMinute < minute) endMinute + 1440 else endMinute
                    val interval = if (schedule.mode == ReminderSchedule.MODE_FIXED_INTERVAL) 60 else schedule.intervalMinutes
                    while (minute <= span) { result += date.atStartOfDay().plusMinutes(minute.toLong()); minute += interval }
                    result
                }
                dateTimes.distinct().forEach { dateTime ->
                    val valid = zone.rules.getValidOffsets(dateTime)
                    if (valid.isNotEmpty() && quietHours?.let { !QuietHoursPolicy.isQuiet(it, dateTime.atOffset(valid.first()).toInstant().toEpochMilli(), zone) } != false) {
                        val instant = dateTime.atOffset(valid.first()).toInstant()
                        if (!instant.isBefore(from)) merged.getOrPut(instant.toEpochMilli()) { linkedSetOf() }.add(schedule.id)
                    }
                }
            }
        }
        return merged.map { ScheduleOccurrence(it.key, it.value) }
    }

    fun next(schedules: List<ReminderSchedule>, fromMillis: Long, zone: ZoneId = ZoneId.systemDefault(), quietHours: QuietHoursSettings? = null): ScheduleOccurrence? {
        upcoming(schedules, fromMillis, 8, zone, quietHours).firstOrNull()?.let { return it }
        if (quietHours?.holidayEnabled == true) {
            val end = runCatching { LocalDate.parse(quietHours.holidayEndDate) }.getOrNull() ?: return null
            val afterHoliday = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli().coerceAtLeast(fromMillis)
            return upcoming(schedules, afterHoliday, 8, zone, quietHours).firstOrNull()
        }
        return null
    }
}
