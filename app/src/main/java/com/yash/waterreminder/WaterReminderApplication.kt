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
            if (settings != null && previousAlarm != null && previousAlarm < System.currentTimeMillis() - 60_000L) {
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
        }
    }
}
