package com.yash.waterreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.yash.waterreminder.data.WaterReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BootReceiver"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "System event received: $action")

        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            val pendingResult = goAsync()

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val db = WaterReminderDatabase.getDatabase(context.applicationContext)
                    val settings = db.reminderDao().getSettingsOnce()
                    val schedules = db.reminderDao().getSchedulesOnce()
                    val quietHours = db.reminderDao().getQuietHours()
                    if (settings != null) ReminderScheduler.cancelInactiveRetries(context, db.reminderDao(), settings, schedules)
                    val previousAlarm = AlarmStateStore.next(context)
                    if ((action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) && settings != null && previousAlarm != null && previousAlarm < System.currentTimeMillis() - 15 * 60_000L) {
                        MissedReminderRecovery.record(context, db.reminderDao(), settings, schedules, quietHours, previousAlarm)
                    }
                    db.reminderDao().getScheduledRetries().forEach { retry ->
                        val retryAt = retry.retryAt ?: return@forEach
                        if (!ReminderScheduler.scheduleRetry(context, retry.id, retryAt)) {
                            db.reminderDao().finalizeCallRecord(retry.id, System.currentTimeMillis(), "RETRY_NOT_SCHEDULED", "Retry could not be restored after system event; no duplicate attempt was made.")
                        }
                    }

                    val anyScheduleEnabled = if (schedules.isEmpty()) settings?.enabled == true else schedules.any { it.enabled }
                    if (settings != null && settings.enabled && anyScheduleEnabled && settings.recipientNumber.isNotBlank()) {
                        val result = ReminderScheduler.scheduleNextAlarm(context, settings, schedules, quietHours)
                        Log.i(TAG, "Restored alarm scheduling after system event $action: $result")
                    } else {
                        Log.d(TAG, "Reminders disabled or unconfigured. No alarm scheduled on boot/time change.")
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Error restoring schedule on system event", e)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

}
