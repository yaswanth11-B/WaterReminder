package com.yash.waterreminder.alarm

import android.content.Context
import com.yash.waterreminder.data.ReminderDao
import com.yash.waterreminder.data.ReminderExecutionClaim
import com.yash.waterreminder.data.ReminderLog
import com.yash.waterreminder.data.ReminderSchedule
import com.yash.waterreminder.data.ReminderSettings
import com.yash.waterreminder.data.QuietHoursSettings
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Records old slots after reboot or a later user launch; it never initiates catch-up calls. */
object MissedReminderRecovery {
    private const val MAX_RECOVERY_DAYS = 90L
    private const val STALE_MILLIS = 15 * 60_000L

    suspend fun record(context: Context, dao: ReminderDao, settings: ReminderSettings, schedules: List<ReminderSchedule>, quiet: QuietHoursSettings?, from: Long) {
        val now = System.currentTimeMillis()
        if (!settings.enabled || schedules.isNotEmpty() && schedules.none { it.enabled }) return
        val zone = ZoneId.systemDefault()
        val recoveryFrom = from.coerceAtLeast(now - MAX_RECOVERY_DAYS * 24 * 60 * 60 * 1000)
        val days = ChronoUnit.DAYS.between(Instant.ofEpochMilli(recoveryFrom).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate()).toInt().coerceIn(0, MAX_RECOVERY_DAYS.toInt())
        val occurrences = if (schedules.isNotEmpty()) MultiScheduleCalculator.upcoming(schedules, recoveryFrom, days, zone) else
            ScheduleCalculator.upcomingReminderTimes(settings, recoveryFrom, zone, (days + 1).coerceAtLeast(1)).map { ScheduleOccurrence(it, setOf(-1L)) }

        occurrences.filter { it.epochMillis < now - STALE_MILLIS }.forEach { occurrence ->
            if (dao.getLogForScheduledTime(occurrence.epochMillis) != null) return@forEach
            if (dao.claimScheduledReminder(ReminderExecutionClaim(occurrence.epochMillis, now)) == -1L) return@forEach
            val localDate = Instant.ofEpochMilli(occurrence.epochMillis).atZone(zone).toLocalDate()
            val holiday = quiet?.let { QuietHoursPolicy.holidayIncludes(it, localDate) } == true
            val inQuiet = (schedules.isEmpty() && ScheduleCalculator.isInsideDnd(settings, occurrence.epochMillis)) || quiet?.let { QuietHoursPolicy.isQuiet(it, occurrence.epochMillis, zone) } == true
            dao.insertLog(ReminderLog(
                scheduledAt = occurrence.epochMillis,
                executedAt = now,
                callStatus = when { holiday -> "SKIPPED_HOLIDAY"; inQuiet -> "SKIPPED_DND"; else -> "SKIPPED_MISSED" },
                voicePlaybackResult = "SKIPPED",
                smsStatus = "SKIPPED",
                details = "Missed while the device or app was unavailable. No catch-up call or SMS was made.",
                contributingScheduleIds = if (occurrence.scheduleIds.firstOrNull() == -1L) "legacy" else occurrence.scheduleIds.joinToString(","),
                timeZoneId = zone.id
            ))
        }
        if (days >= MAX_RECOVERY_DAYS) AlarmStateStore.recordEvent(context, "Missed-slot history capped at 90 days during recovery")
    }
}
