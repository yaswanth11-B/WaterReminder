package com.yash.waterreminder.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.yash.waterreminder.data.ReminderSettings
import com.yash.waterreminder.data.ReminderSchedule
import com.yash.waterreminder.data.QuietHoursSettings
import com.yash.waterreminder.data.ReminderDao

sealed class SchedulingResult {
    data class Scheduled(val scheduledEpochMillis: Long) : SchedulingResult()
    object Disabled : SchedulingResult()
    object InvalidSettings : SchedulingResult()
    object MissingExactAlarmPermission : SchedulingResult()
    data class Error(val exception: Exception) : SchedulingResult()
}

object ReminderScheduler {

    private const val TAG = "ReminderScheduler"
    const val ACTION_TRIGGER_REMINDER = ReminderAlarmIdentity.ACTION
    const val EXTRA_SCHEDULED_TIME = "extra_scheduled_time"
    const val EXTRA_PRE_NOTIFICATION = "extra_pre_notification"
    const val ACTION_PRE_NOTIFICATION = "com.yash.waterreminder.PRE_REMINDER"
    const val ACTION_RETRY_CALL = "com.yash.waterreminder.RETRY_CALL"
    const val EXTRA_RETRY_LOG_ID = "extra_retry_log_id"

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    /**
     * Calculates and schedules the next eligible reminder alarm.
     */
    @Synchronized
    fun scheduleNextAlarm(context: Context, settings: ReminderSettings, schedules: List<ReminderSchedule> = emptyList(), quietHours: QuietHoursSettings? = null): SchedulingResult {
        cancelAlarms(context)

        if (!settings.enabled) {
            AlarmStateStore.recordEvent(context, "Reminders disabled")
            Log.d(TAG, "Reminders are disabled in settings.")
            return SchedulingResult.Disabled
        }

        if (settings.recipientNumber.isBlank()) {
            Log.d(TAG, "Recipient phone number is blank.")
            return SchedulingResult.InvalidSettings
        }

        if (!canScheduleExactAlarms(context)) {
            AlarmStateStore.recordEvent(context, "Exact alarm access unavailable")
            Log.w(TAG, "Exact alarm permission missing.")
            return SchedulingResult.MissingExactAlarmPermission
        }

        val nextTimeMillis = if (schedules.isNotEmpty()) {
            // Schedule the wall-clock slot even when it falls in quiet hours so the receiver
            // can durably record the skipped occurrence; the receiver never calls or notifies.
            MultiScheduleCalculator.next(schedules, System.currentTimeMillis())?.epochMillis
        } else ScheduleCalculator.calculateNextReminderTime(settings, System.currentTimeMillis())
        if (nextTimeMillis == null) return SchedulingResult.Disabled

        return try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                ?: return SchedulingResult.Error(IllegalStateException("AlarmManager unavailable"))

            // There is exactly one outstanding reminder. A stable identity lets cancellation
            // find it after settings/time changes regardless of the previously scheduled time.
            val token = ReminderAlarmIdentity.forSlot(nextTimeMillis)
            val requestCode = token.requestCode
            val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                action = token.action
                putExtra(EXTRA_SCHEDULED_TIME, token.scheduledAt)
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    nextTimeMillis,
                    pendingIntent
                )
            } else {
                alarmManager.setExact(
                    AlarmManager.RTC_WAKEUP,
                    nextTimeMillis,
                    pendingIntent
                )
            }

            val preAt = nextTimeMillis - 5 * 60_000L
            if (preAt > System.currentTimeMillis()) {
                val preIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
                    action = ACTION_PRE_NOTIFICATION
                    putExtra(EXTRA_SCHEDULED_TIME, nextTimeMillis)
                    putExtra(EXTRA_PRE_NOTIFICATION, true)
                }
                val prePending = PendingIntent.getBroadcast(context, 101, preIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, preAt, prePending)
                else alarmManager.setExact(AlarmManager.RTC_WAKEUP, preAt, prePending)
            }

            Log.i(TAG, "Scheduled next alarm successfully at epoch millis: $nextTimeMillis (request code $requestCode)")
            AlarmStateStore.setNext(context, nextTimeMillis)
            SchedulingResult.Scheduled(nextTimeMillis)
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException when scheduling exact alarm", e)
            SchedulingResult.MissingExactAlarmPermission
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule exact alarm", e)
            SchedulingResult.Error(e)
        }
    }

    /**
     * Cancels any active reminder alarm broadcast pending intent.
     */
    @Synchronized
    fun cancelAlarms(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmIdentity.ACTION
        }

        // The scheduler uses a stable request code so this resolves the exact alarm identity.
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ReminderAlarmIdentity.REQUEST_CODE,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )

        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "Previous pending intent canceled.")
        }
        val preIntent = Intent(context, ReminderAlarmReceiver::class.java).apply { action = ACTION_PRE_NOTIFICATION }
        PendingIntent.getBroadcast(context, 101, preIntent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let {
            alarmManager.cancel(it)
            it.cancel()
        }
        AlarmStateStore.clear(context)
    }

    fun isReminderAlarmPending(context: Context): Boolean {
        return AlarmStateStore.next(context) != null
    }

    fun scheduleRetry(context: Context, logId: Long, retryAt: Long): Boolean {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return false
        if (!canScheduleExactAlarms(context)) return false
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_RETRY_CALL
            putExtra(EXTRA_RETRY_LOG_ID, logId)
            putExtra(EXTRA_SCHEDULED_TIME, retryAt)
        }
        val pending = PendingIntent.getBroadcast(context, 20_000 + logId.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, retryAt, pending)
            else manager.setExact(AlarmManager.RTC_WAKEUP, retryAt, pending)
            true
        }.getOrDefault(false)
    }

    fun cancelRetry(context: Context, logId: Long) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply { action = ACTION_RETRY_CALL }
        val pending = PendingIntent.getBroadcast(context, 20_000 + logId.toInt(), intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE) ?: return
        manager.cancel(pending)
        pending.cancel()
    }

    suspend fun cancelInactiveRetries(context: Context, dao: ReminderDao, settings: ReminderSettings, schedules: List<ReminderSchedule>) {
        dao.getScheduledRetries().forEach { execution ->
            val contributors = execution.contributingScheduleIds.split(',').mapNotNull(String::toLongOrNull)
            val sourceStillEnabled = if (execution.contributingScheduleIds == "legacy") settings.enabled
            else contributors.any { id -> schedules.any { it.id == id && it.enabled } }
            if (!settings.enabled || !sourceStillEnabled) {
                cancelRetry(context, execution.id)
                dao.clearRetryTime(execution.id)
                dao.finalizeCallRecord(execution.id, System.currentTimeMillis(), "RETRY_SKIPPED_PAUSED", "Retry canceled because its contributing schedule or global automation was paused or removed.")
            }
        }
    }
}
