package com.yash.waterreminder

import android.app.Application
import com.yash.waterreminder.data.WaterReminderDatabase
import com.yash.waterreminder.data.WaterReminderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class WaterReminderApplication : Application() {
    val database by lazy { WaterReminderDatabase.getDatabase(this) }
    val repository by lazy { WaterReminderRepository(database.reminderDao()) }

    override fun onCreate() {
        super.onCreate()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val dao = database.reminderDao()
            val settings = dao.getSettingsOnce()
            val schedules = dao.getSchedulesOnce()
            val quietHours = dao.getQuietHours()
            val previousAlarm = com.yash.waterreminder.alarm.AlarmStateStore.next(this@WaterReminderApplication)
            if (settings != null && previousAlarm != null && previousAlarm < System.currentTimeMillis() - 15 * 60_000L) {
                com.yash.waterreminder.alarm.MissedReminderRecovery.record(this@WaterReminderApplication, dao, settings, schedules, quietHours, previousAlarm)
            }
            dao.getUnloggedExecutionClaims().forEach { claim ->
                dao.insertLog(
                    com.yash.waterreminder.data.ReminderLog(
                        scheduledAt = claim.scheduledAt,
                        executedAt = claim.claimedAt,
                        callStatus = "PROCESS_INTERRUPTED_BEFORE_CALL",
                        voicePlaybackResult = "SKIPPED",
                        smsStatus = "NOT_SENT_CALL_NOT_ESTABLISHED",
                        details = "Process stopped after the slot was claimed but before the call could be recorded. No duplicate call or SMS was attempted."
                    )
                )
            }
            dao.markInterruptedCallAttemptsUnverified()
            dao.getRetryRecoveryCandidates().forEach { execution ->
                val endedAt = dao.getCallAttempts(execution.id).firstOrNull()?.endedAt ?: return@forEach
                val retryAt = endedAt + 15 * 60_000L
                if (System.currentTimeMillis() - retryAt > 15 * 60_000L) {
                    dao.finalizeCallRecord(execution.id, System.currentTimeMillis(), "RETRY_SKIPPED_STALE", "Retry recovery was too late; catch-up calling is disabled.")
                } else {
                    val settings = dao.getSettingsOnce() ?: return@forEach
                    val schedules = dao.getSchedulesOnce()
                    val quiet = dao.getQuietHours()
                    val inQuiet = (schedules.isEmpty() && com.yash.waterreminder.alarm.ScheduleCalculator.isInsideDnd(settings, retryAt)) || quiet?.let { com.yash.waterreminder.alarm.QuietHoursPolicy.isQuiet(it, retryAt) } == true
                    if (inQuiet) dao.finalizeCallRecord(execution.id, System.currentTimeMillis(), "RETRY_SKIPPED_QUIET_HOURS", "Recovered retry falls during quiet hours.")
                    else if (dao.scheduleRetry(execution.id, retryAt) == 1 && !com.yash.waterreminder.alarm.ReminderScheduler.scheduleRetry(this@WaterReminderApplication, execution.id, retryAt)) {
                        dao.finalizeCallRecord(execution.id, System.currentTimeMillis(), "RETRY_NOT_SCHEDULED", "Recovered retry could not be scheduled.")
                    }
                }
            }
        }
    }
}
