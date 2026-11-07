package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Durable one-time claim for a scheduled slot, independent of callback/process races. */
@Entity(tableName = "reminder_execution_claims")
data class ReminderExecutionClaim(
    @PrimaryKey val scheduledAt: Long,
    val claimedAt: Long
)
