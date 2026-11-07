package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "reminder_logs")
data class ReminderLog(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val scheduledAt: Long,

    val executedAt: Long? = null,

    val callInitiatedAt: Long? = null,

    val callConnectedAt: Long? = null,

    val callCompletedAt: Long? = null,

    val callStatus: String = "PENDING", // "INITIATED", "CONNECTED", "ENDED", "UNANSWERED_OR_REJECTED", "FAILED", "NO_PERMISSION", "SKIPPED"

    val voicePlaybackResult: String = "NOT_STARTED", // "LOCAL_SPEAKER_PLAYED (UPLINK_BLOCKED)", "TTS_LOCAL_PLAYED (UPLINK_BLOCKED)", "FAILED", "SKIPPED"

    val smsSubmittedAt: Long? = null,

    val smsDeliveredAt: Long? = null,

    val smsStatus: String = "PENDING", // "WAITING_FOR_CALL_END", "SUBMITTED", "DELIVERED", "FAILED_NO_SERVICE", "FAILED_GENERIC", "NO_PERMISSION", "DISABLED"

    val details: String = "",
    @ColumnInfo(defaultValue = "''") val contributingScheduleIds: String = "",
    @ColumnInfo(defaultValue = "1") val attemptCount: Int = 1,
    @ColumnInfo(defaultValue = "''") val timeZoneId: String = java.time.ZoneId.systemDefault().id,
    @ColumnInfo(defaultValue = "1") val smsPartCount: Int = 1,
    val retryAt: Long? = null,
    @ColumnInfo(defaultValue = "'PENDING'") val smsSubmissionStatus: String = "PENDING",
    @ColumnInfo(defaultValue = "'NOT_REQUESTED'") val smsDeliveryStatus: String = "NOT_REQUESTED"
)
