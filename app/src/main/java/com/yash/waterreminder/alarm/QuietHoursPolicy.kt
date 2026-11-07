package com.yash.waterreminder.alarm

import com.yash.waterreminder.data.QuietHoursSettings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** weekdayOverrides encoding: one row per line, weekday(1=Mon)..startHour,startMinute,endHour,endMinute,enabled,fullDay. */
object QuietHoursPolicy {
    private data class Window(val start: LocalTime, val end: LocalTime, val enabled: Boolean, val fullDay: Boolean)

    fun isQuiet(settings: QuietHoursSettings, epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val local = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDateTime()
        if (settings.holidayEnabled && holidayIncludes(settings, local.toLocalDate())) return true
        if (!settings.enabled) return false
        val current = windowFor(settings, local.toLocalDate().dayOfWeek.value)
        val previous = windowFor(settings, local.toLocalDate().minusDays(1).dayOfWeek.value)
        val time = local.toLocalTime()
        if (current.enabled && (current.fullDay || contains(time, current.start, current.end))) return true
        return previous.enabled && !previous.fullDay && previous.end < previous.start && time < previous.end
    }

    fun holidayIncludes(settings: QuietHoursSettings, date: LocalDate): Boolean {
        if (!settings.holidayEnabled) return false
        val start = runCatching { LocalDate.parse(settings.holidayStartDate) }.getOrNull() ?: return false
        val end = runCatching { LocalDate.parse(settings.holidayEndDate) }.getOrNull() ?: return false
        return !date.isBefore(start) && !date.isAfter(end)
    }

    fun isValid(settings: QuietHoursSettings): Boolean {
        if (settings.startHour !in 0..23 || settings.endHour !in 0..23 || settings.startMinute !in 0..59 || settings.endMinute !in 0..59) return false
        val overridesValid = settings.weekdayOverrides.lineSequence().filter(String::isNotBlank).all { line ->
            val p = line.split(',')
            val values = p.take(5).map(String::toIntOrNull)
            p.size in 6..7 && values.all { it != null } && values[0]!! in 1..7 && values[1]!! in 0..23 && values[2]!! in 0..59 && values[3]!! in 0..23 && values[4]!! in 0..59 && p[5].toBooleanStrictOrNull() != null && (p.size == 6 || p[6].toBooleanStrictOrNull() != null)
        }
        if (!overridesValid) return false
        if (!settings.holidayEnabled) return true
        val start = runCatching { LocalDate.parse(settings.holidayStartDate) }.getOrNull() ?: return false
        val end = runCatching { LocalDate.parse(settings.holidayEndDate) }.getOrNull() ?: return false
        return !end.isBefore(start)
    }

    private fun windowFor(settings: QuietHoursSettings, day: Int): Window {
        val override = settings.weekdayOverrides.lineSequence().firstNotNullOfOrNull { line ->
            val parts = line.split(',')
            if (parts.size >= 6 && parts[0].toIntOrNull() == day) parts else null
        }
        if (override != null) return Window(
            LocalTime.of(override[1].toIntOrNull()?.coerceIn(0,23) ?: 22, override[2].toIntOrNull()?.coerceIn(0,59) ?: 0),
            LocalTime.of(override[3].toIntOrNull()?.coerceIn(0,23) ?: 7, override[4].toIntOrNull()?.coerceIn(0,59) ?: 0),
            override[5].toBooleanStrictOrNull() ?: true,
            override.getOrNull(6)?.toBooleanStrictOrNull() ?: false
        )
        return Window(LocalTime.of(settings.startHour, settings.startMinute), LocalTime.of(settings.endHour, settings.endMinute), true, false)
    }

    private fun contains(time: LocalTime, start: LocalTime, end: LocalTime): Boolean =
        if (start == end) true else if (end > start) time >= start && time < end else time >= start
}
