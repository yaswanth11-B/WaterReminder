package com.yash.waterreminder.alarm

import android.content.Context
import com.yash.waterreminder.data.ReminderSettings

data class SystemStatus(
    val hasNotificationPermission: Boolean,
    val canScheduleExactAlarm: Boolean,
    val nextScheduledTimeMillis: Long?
)

object ReminderSchedulerHelper {

    fun checkStatus(context: Context, settings: ReminderSettings): SystemStatus {
        val permissions = com.yash.waterreminder.permissions.PermissionChecker.checkAllPermissions(context)
        val hasNotif = permissions.hasNotificationPermission
        val canExact = permissions.canScheduleExactAlarm

        val nextTime = if (settings.enabled) {
            calculateNextReminderTime(settings)
        } else null

        return SystemStatus(
            hasNotificationPermission = hasNotif,
            canScheduleExactAlarm = canExact,
            nextScheduledTimeMillis = nextTime
        )
    }

    fun calculateNextReminderTime(
        settings: ReminderSettings,
        fromMillis: Long = System.currentTimeMillis()
    ): Long? = ScheduleCalculator.calculateNextReminderTime(settings, fromMillis)
}
