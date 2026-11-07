package com.yash.waterreminder.data

import kotlinx.coroutines.flow.Flow

class WaterReminderRepository(private val reminderDao: ReminderDao) {
    val schedulesFlow: Flow<List<ReminderSchedule>> = reminderDao.getSchedules()
    suspend fun schedulesOnce() = reminderDao.getSchedulesOnce()
    suspend fun saveSchedule(schedule: ReminderSchedule) = reminderDao.saveSchedule(schedule)
    suspend fun setScheduleEnabled(id: Long, enabled: Boolean) = reminderDao.setScheduleEnabled(id, enabled, System.currentTimeMillis())
    suspend fun deleteSchedule(id: Long) = reminderDao.deleteSchedule(id)
    suspend fun setAllSchedulesEnabled(enabled: Boolean) = reminderDao.setAllSchedulesEnabled(enabled, System.currentTimeMillis())
    suspend fun quietHours() = reminderDao.getQuietHours() ?: QuietHoursSettings()
    suspend fun saveQuietHours(settings: QuietHoursSettings) = reminderDao.saveQuietHours(settings)
    suspend fun replaceConfiguration(settings: ReminderSettings, schedules: List<ReminderSchedule>, quiet: QuietHoursSettings) = reminderDao.replaceConfiguration(settings, schedules, quiet)
    val settingsFlow: Flow<ReminderSettings?> = reminderDao.getSettings()
    val logsFlow: Flow<List<ReminderLog>> = reminderDao.getAllLogs()
    val callLogsFlow: Flow<List<ReminderLog>> = reminderDao.getCallLogs()
    val smsLogsFlow: Flow<List<ReminderLog>> = reminderDao.getSmsLogs()

    suspend fun saveSettings(settings: ReminderSettings) {
        reminderDao.saveSettings(settings)
    }

    suspend fun getSettingsOnce(): ReminderSettings {
        return reminderDao.getSettingsOnce() ?: ReminderSettings()
    }

    suspend fun insertLog(log: ReminderLog): Long {
        return reminderDao.insertLog(log)
    }

    suspend fun clearLogs() {
        reminderDao.clearLogs()
    }
}
