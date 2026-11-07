package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "quiet_hours")
data class QuietHoursSettings(
    @PrimaryKey val id: Int = 1,
    val enabled: Boolean = false,
    val startHour: Int = 22,
    val startMinute: Int = 0,
    val endHour: Int = 7,
    val endMinute: Int = 0,
    val weekdayOverrides: String = "",
    val holidayEnabled: Boolean = false,
    val holidayStartDate: String = "",
    val holidayEndDate: String = "",
    val holidayName: String = ""
)
