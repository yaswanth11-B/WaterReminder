package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "reminder_call_attempts")
data class ReminderCallAttempt(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val executionLogId: Long,
    val attemptNumber: Int,
    val startedAt: Long,
    val endedAt: Long? = null,
    val result: String = "PENDING",
    val simSubscriptionId: Int = -1,
    val timeZoneId: String = java.time.ZoneId.systemDefault().id
)
