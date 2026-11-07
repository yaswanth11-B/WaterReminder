package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A local wall-clock schedule. Day mask uses Monday as bit zero. */
@Entity(tableName = "reminder_schedules")
data class ReminderSchedule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String = "Hydration schedule",
    val enabled: Boolean = true,
    val mode: String = MODE_INTERVAL,
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val endHour: Int = 17,
    val endMinute: Int = 0,
    val intervalMinutes: Int = 60,
    val specificTimes: String = "",
    val daysOfWeekMask: Int = 127,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val MODE_INTERVAL = "INTERVAL"
        const val MODE_FIXED_INTERVAL = "FIXED_INTERVAL"
        const val MODE_CUSTOM_INTERVAL = "CUSTOM_INTERVAL"
        const val MODE_SPECIFIC = "SPECIFIC"
    }
}
