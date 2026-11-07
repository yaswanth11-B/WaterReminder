package com.yash.waterreminder.data

import androidx.room.Entity

@Entity(tableName = "sms_part_status", primaryKeys = ["logId", "partIndex", "callbackType"])
data class SmsPartStatus(val logId: Long, val partIndex: Int, val callbackType: String, val status: String, val updatedAt: Long)
