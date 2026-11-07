package com.yash.waterreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.yash.waterreminder.calling.CallInitiationResult
import com.yash.waterreminder.calling.CallManager
import com.yash.waterreminder.calling.CallService
import com.yash.waterreminder.data.ReminderLog
import com.yash.waterreminder.data.ReminderExecutionClaim
import com.yash.waterreminder.data.WaterReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "ReminderAlarmReceiver"
        private const val STALE_THRESHOLD_MILLIS = 15 * 60 * 1000L // 15 minutes
    }

    override fun onReceive(context: Context, intent: Intent) {
        Log.i(TAG, "Alarm received with action: ${intent.action}")
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = WaterReminderDatabase.getDatabase(context.applicationContext)
                val dao = db.reminderDao()
                val settings = dao.getSettingsOnce()
                val schedules = dao.getSchedulesOnce()
                val quietHours = dao.getQuietHours()
                val now = System.currentTimeMillis()
                val scheduledTimeMillis = intent.getLongExtra(
                    ReminderScheduler.EXTRA_SCHEDULED_TIME,
                    now
                )
                if (intent.action == ReminderScheduler.ACTION_RETRY_CALL) {
                    handleRetry(context, dao, settings, schedules, quietHours, intent.getLongExtra(ReminderScheduler.EXTRA_RETRY_LOG_ID, -1L), now)
                    return@launch
                }
                if (intent.getBooleanExtra(ReminderScheduler.EXTRA_PRE_NOTIFICATION, false)) {
                    val active = settings?.enabled == true && (schedules.isEmpty() || schedules.any { it.enabled })
                    val legacyQuiet = schedules.isEmpty() && settings?.let { ScheduleCalculator.isInsideDnd(it, now) || ScheduleCalculator.isInsideDnd(it, scheduledTimeMillis) } == true
                    val configuredQuiet = quietHours?.let { QuietHoursPolicy.isQuiet(it, now) || QuietHoursPolicy.isQuiet(it, scheduledTimeMillis) } == true
                    if (settings != null && active && !legacyQuiet && !configuredQuiet) {
                        NotificationHelper.showUpcomingNotification(context, scheduledTimeMillis, 5)
                    }
                    return@launch
                }
                AlarmStateStore.clearIfNextMatches(context, scheduledTimeMillis, "Alarm delivered to receiver")

                val activeSchedule = settings?.enabled == true && (schedules.isEmpty() || schedules.any { it.enabled })
                if (settings == null || !activeSchedule || settings.recipientNumber.isBlank()) {
                    Log.w(TAG, "Alarm triggered but settings are disabled or recipient is blank. Skipping execution.")
                    return@launch
                }

                // A wall-clock change can make a previously registered RTC alarm appear to
                // fire before its saved instant. Re-arm that same upcoming slot without claiming it.
                if (scheduledTimeMillis > now) {
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                    return@launch
                }

                // 1. Duplicate Execution Protection
                val existingLog = dao.getLogForScheduledTime(scheduledTimeMillis)
                if (existingLog != null) {
                    Log.w(TAG, "Duplicate execution suppressed for scheduledAt: $scheduledTimeMillis")
                    return@launch
                }
                if (dao.claimScheduledReminder(ReminderExecutionClaim(scheduledTimeMillis, now)) == -1L) {
                    Log.w(TAG, "Duplicate or previously claimed reminder suppressed for $scheduledTimeMillis")
                    return@launch
                }

                // Settings may have changed after this alarm was created, or delivery may
                // have been delayed into quiet hours. Never catch up a quiet-hours slot.
                if ((schedules.isEmpty() && (ScheduleCalculator.isInsideDnd(settings, scheduledTimeMillis) || ScheduleCalculator.isInsideDnd(settings, now))) ||
                    quietHours?.let { QuietHoursPolicy.isQuiet(it, scheduledTimeMillis) || QuietHoursPolicy.isQuiet(it, now) } == true
                ) {
                    dao.insertLog(
                        ReminderLog(
                            scheduledAt = scheduledTimeMillis,
                            executedAt = now,
                            callStatus = "SKIPPED_DND",
                            voicePlaybackResult = "SKIPPED",
                            smsStatus = if (settings.smsEnabled) "SKIPPED_DND" else "DISABLED",
                            details = if (quietHours?.let { QuietHoursPolicy.holidayIncludes(it, java.time.Instant.ofEpochMilli(scheduledTimeMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()) } == true) "Reminder skipped during holiday mode. No call or SMS was started." else "Reminder skipped during quiet hours. No call or SMS was started.",
                            contributingScheduleIds = MultiScheduleCalculator.upcoming(schedules, scheduledTimeMillis - 86_400_000L, 2).firstOrNull { it.epochMillis == scheduledTimeMillis }?.scheduleIds?.joinToString(",") ?: "legacy",
                            timeZoneId = java.time.ZoneId.systemDefault().id
                        )
                    )
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                    return@launch
                }

                val scheduleStillEligible = if (schedules.isNotEmpty()) MultiScheduleCalculator.upcoming(schedules, scheduledTimeMillis - 86_400_000L, 2).any { it.epochMillis == scheduledTimeMillis } else ScheduleCalculator.isEligibleReminderTime(settings, scheduledTimeMillis)
                if (!scheduleStillEligible) {
                    dao.insertLog(
                        ReminderLog(
                            scheduledAt = scheduledTimeMillis,
                            executedAt = now,
                            callStatus = "SKIPPED_SCHEDULE_CHANGED",
                            voicePlaybackResult = "SKIPPED",
                            smsStatus = if (settings.smsEnabled) "SKIPPED_SCHEDULE_CHANGED" else "DISABLED",
                            details = "This alarm no longer matches the saved weekly schedule. No call or SMS was started.",
                            contributingScheduleIds = "",
                            timeZoneId = java.time.ZoneId.systemDefault().id
                        )
                    )
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                    return@launch
                }

                // 2. Stale Alarm Protection
                if (now - scheduledTimeMillis > STALE_THRESHOLD_MILLIS) {
                    Log.w(TAG, "Stale alarm detected (scheduled $scheduledTimeMillis vs now $now). Marking skipped.")
                    val staleLog = ReminderLog(
                        scheduledAt = scheduledTimeMillis,
                        executedAt = now,
                        callStatus = "SKIPPED_STALE",
                        voicePlaybackResult = "SKIPPED",
                        smsStatus = "SKIPPED",
                        details = "Alarm execution skipped because it was stale (>15 min late)."
                    )
                    dao.insertLog(staleLog)
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                    return@launch
                }

                // Keep the recurring schedule alive even if the call-monitor process is
                // killed after this reminder. The stable PendingIntent allows one next alarm.
                ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)

                val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
                val timeFormatted = sdf.format(Date(scheduledTimeMillis))

                // 3. Insert initial log record in Room
                val initialLog = ReminderLog(
                    scheduledAt = scheduledTimeMillis,
                    executedAt = now,
                    callInitiatedAt = null,
                    callConnectedAt = null,
                    callCompletedAt = null,
                    callStatus = "CALL_INITIATION_PENDING",
                    voicePlaybackResult = "NOT_STARTED",
                    smsSubmittedAt = null,
                    smsStatus = if (settings.smsEnabled) "WAITING_FOR_CALL_END" else "DISABLED",
                    details = "Automated reminder call initiated at $timeFormatted.",
                    contributingScheduleIds = MultiScheduleCalculator.upcoming(schedules, scheduledTimeMillis - 86_400_000L, 2).firstOrNull { it.epochMillis == scheduledTimeMillis }?.scheduleIds?.joinToString(",") ?: "legacy",
                    timeZoneId = java.time.ZoneId.systemDefault().id
                )
                val insertedLogId = dao.insertLog(initialLog)
                dao.insertCallAttempt(com.yash.waterreminder.data.ReminderCallAttempt(executionLogId = insertedLogId, attemptNumber = 1, startedAt = now, simSubscriptionId = settings.simSubscriptionId))
                NotificationHelper.showUpcomingNotification(context, scheduledTimeMillis, 0)

                // 4. Start CallService (Foreground Service for process survival during call)
                try {
                    CallService.startService(
                        context = context,
                        logId = insertedLogId,
                        scheduledAt = scheduledTimeMillis,
                        recipientNumber = settings.recipientNumber
                    )
                } catch (e: Exception) {
                    val currentLog = dao.getLogById(insertedLogId) ?: initialLog.copy(id = insertedLogId)
                    dao.insertLog(currentLog.copy(
                        callStatus = "CALL_MONITOR_START_FAILED",
                        callCompletedAt = System.currentTimeMillis(),
                        smsStatus = if (settings.smsEnabled) "NOT_SENT_CALL_END_UNVERIFIED" else "DISABLED",
                        details = "Call monitoring service could not start (${e.javaClass.simpleName}). Call outcome is unknown; no SMS was sent."
                    ))
                    dao.finishCallAttempt(insertedLogId, 1, System.currentTimeMillis(), "SERVICE_START_FAILED")
                    scheduleCallRetry(context, dao, settings, schedules, quietHours, insertedLogId)
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                    return@launch
                }

                // The foreground service is the sole owner of call-state callbacks.
                // Register it before dialing so an immediate state transition is not missed.
                // 6. Place direct call via CallManager
                if (CallManager.hasCallPermission(context)) {
                    val callResult = CallManager.placeCall(
                        context = context,
                        phoneNumber = settings.recipientNumber,
                        simSubscriptionId = settings.simSubscriptionId
                    )

                    if (callResult !is CallInitiationResult.Success) {
                        val currentLog = dao.getLogById(insertedLogId) ?: initialLog.copy(id = insertedLogId)
                        dao.insertLog(currentLog.copy(callStatus = "INITIATION_FAILED", callCompletedAt = System.currentTimeMillis(), smsStatus = if (settings.smsEnabled) "NOT_SENT_CALL_NOT_ESTABLISHED" else "DISABLED", details = "Call initiation failed: $callResult"))
                        dao.finishCallAttempt(insertedLogId, 1, System.currentTimeMillis(), "INITIATION_FAILED")
                        CallService.stopService(context)
                        scheduleCallRetry(context, dao, settings, schedules, quietHours, insertedLogId)
                    } else {
                        dao.markCallRequestDispatched(insertedLogId, System.currentTimeMillis())
                        NotificationHelper.showEvent(context, "Call started", "Water reminder call request sent. Connection is not confirmed.", 20_000 + insertedLogId.toInt())
                    }
                } else {
                    dao.finishCallAttempt(insertedLogId, 1, System.currentTimeMillis(), "NO_CALL_PERMISSION")
                    val noPermLog = initialLog.copy(
                        id = insertedLogId,
                        callStatus = "NO_CALL_PERMISSION",
                        callCompletedAt = System.currentTimeMillis(),
                        smsStatus = if (settings.smsEnabled) "NOT_SENT_CALL_NOT_ESTABLISHED" else "DISABLED",
                        details = "Calling skipped due to missing CALL_PHONE permission."
                    )
                    dao.insertLog(noPermLog)
                    CallService.stopService(context)
                    ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error executing alarm broadcast receiver", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleRetry(
        context: Context,
        dao: com.yash.waterreminder.data.ReminderDao,
        settings: com.yash.waterreminder.data.ReminderSettings?,
        schedules: List<com.yash.waterreminder.data.ReminderSchedule>,
        quiet: com.yash.waterreminder.data.QuietHoursSettings?,
        logId: Long,
        now: Long
    ) {
        val log = dao.getLogById(logId) ?: return
        if (settings == null || log.callStatus != "RETRY_SCHEDULED" || log.retryAt == null || log.retryAt > now) return
        val active = settings.enabled && (schedules.isEmpty() || schedules.any { it.enabled })
        val legacy = schedules.isEmpty()
        val retryAt = log.retryAt
        val inQuiet = (legacy && (ScheduleCalculator.isInsideDnd(settings, now) || retryAt?.let { ScheduleCalculator.isInsideDnd(settings, it) } == true)) || quiet?.let { QuietHoursPolicy.isQuiet(it, now) || retryAt?.let { time -> QuietHoursPolicy.isQuiet(it, time) } == true } == true
        if (retryAt != null && now - retryAt > STALE_THRESHOLD_MILLIS) {
            dao.clearRetryTime(logId)
            dao.finalizeCallRecord(logId, now, "RETRY_SKIPPED_STALE", "Retry was skipped because its alarm was too late; catch-up calling is disabled.")
            return
        }
        if (!active || inQuiet) {
            dao.clearRetryTime(logId)
            dao.finalizeCallRecord(logId, now, if (inQuiet) "RETRY_SKIPPED_QUIET_HOURS" else "RETRY_SKIPPED_PAUSED", "Retry skipped because automation is paused or quiet hours are active.")
            return
        }
        if (!CallManager.hasCallPermission(context)) {
            dao.clearRetryTime(logId)
            dao.finalizeCallRecord(logId, now, "RETRY_NO_CALL_PERMISSION", "The one retry was skipped because CALL_PHONE permission was revoked.")
            return
        }
        if (dao.claimRetryAttempt(logId) != 1) return
        dao.clearRetryTime(logId)
        dao.insertCallAttempt(com.yash.waterreminder.data.ReminderCallAttempt(executionLogId = logId, attemptNumber = 2, startedAt = now, simSubscriptionId = settings.simSubscriptionId))
        try {
            CallService.startService(context, logId, log.scheduledAt, settings.recipientNumber, 2)
            val result = CallManager.placeCall(context, settings.recipientNumber, settings.simSubscriptionId)
            if (result is CallInitiationResult.Success) {
                dao.markCallRequestDispatched(logId, now)
                NotificationHelper.showEvent(context, "Call retry started", "The one allowed retry was requested.", 60_000 + logId.toInt())
            } else {
                dao.finishCallAttempt(logId, 2, System.currentTimeMillis(), "RETRY_INITIATION_FAILED")
                dao.markSmsNotSent(logId, "NOT_SENT_CALL_NOT_ESTABLISHED")
                dao.finalizeCallRecord(logId, System.currentTimeMillis(), "RETRY_INITIATION_FAILED", "The one allowed retry could not be initiated: $result")
                CallService.stopService(context)
            }
        } catch (e: Exception) {
            dao.finishCallAttempt(logId, 2, System.currentTimeMillis(), "RETRY_SERVICE_FAILED")
            dao.markSmsNotSent(logId, "NOT_SENT_CALL_NOT_ESTABLISHED")
            dao.finalizeCallRecord(logId, System.currentTimeMillis(), "RETRY_SERVICE_FAILED", "Retry monitoring could not start. Outcome unknown; no further retry.")
        }
    }

    private suspend fun scheduleCallRetry(
        context: Context,
        dao: com.yash.waterreminder.data.ReminderDao,
        settings: com.yash.waterreminder.data.ReminderSettings,
        schedules: List<com.yash.waterreminder.data.ReminderSchedule>,
        quiet: com.yash.waterreminder.data.QuietHoursSettings?,
        logId: Long
    ) {
        val retryAt = System.currentTimeMillis() + 15 * 60_000L
        val legacyQuiet = schedules.isEmpty() && ScheduleCalculator.isInsideDnd(settings, retryAt)
        if (legacyQuiet || quiet?.let { QuietHoursPolicy.isQuiet(it, retryAt) } == true) {
            dao.finalizeCallRecord(logId, System.currentTimeMillis(), "RETRY_SKIPPED_QUIET_HOURS", "Retry skipped because it falls during quiet hours.")
        } else if (dao.scheduleRetry(logId, retryAt) == 1 && !ReminderScheduler.scheduleRetry(context, logId, retryAt)) {
            dao.finalizeCallRecord(logId, System.currentTimeMillis(), "RETRY_NOT_SCHEDULED", "Retry could not be scheduled. No additional call was attempted.")
        }
    }
}
