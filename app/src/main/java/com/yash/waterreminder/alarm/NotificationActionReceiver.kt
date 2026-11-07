package com.yash.waterreminder.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.yash.waterreminder.data.WaterReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class NotificationActionReceiver : BroadcastReceiver() {
    companion object { const val EXTRA_ENABLED = "schedule_enabled" }
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = WaterReminderDatabase.getDatabase(context).reminderDao()
                val enabled = intent.getBooleanExtra(EXTRA_ENABLED, false)
                val settings = dao.getSettingsOnce() ?: return@launch
                val schedules = dao.getSchedulesOnce()
                if (enabled && schedules.none { it.enabled }) return@launch
                val updated = settings.copy(enabled = enabled, updatedAt = System.currentTimeMillis())
                dao.saveSettings(updated)
                ReminderScheduler.cancelInactiveRetries(context, dao, updated, schedules)
                ReminderScheduler.scheduleNextAlarm(context, updated, schedules, dao.getQuietHours())
            } finally { pending.finish() }
        }
    }
}
