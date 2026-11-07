package com.yash.waterreminder.data

import androidx.room.Entity
import androidx.room.ColumnInfo
import androidx.room.PrimaryKey

@Entity(tableName = "reminder_settings")
data class ReminderSettings(
    @PrimaryKey
    val id: Int = 1,

    val recipientNumber: String = "",

    val enabled: Boolean = false,

    val startHour: Int = 9,
    val startMinute: Int = 0,

    val endHour: Int = 16,
    val endMinute: Int = 30,

    val intervalMinutes: Int = 60,

    @ColumnInfo(defaultValue = "0") val dndEnabled: Boolean = false,
    @ColumnInfo(defaultValue = "22") val dndStartHour: Int = 22,
    @ColumnInfo(defaultValue = "0") val dndStartMinute: Int = 0,
    @ColumnInfo(defaultValue = "7") val dndEndHour: Int = 7,
    @ColumnInfo(defaultValue = "0") val dndEndMinute: Int = 0,

    @ColumnInfo(defaultValue = "127") val daysOfWeekMask: Int = 127,
    @ColumnInfo(defaultValue = "'SYSTEM'") val themeMode: String = "SYSTEM",

    @ColumnInfo(defaultValue = "''") val ttsLanguageTag: String = "",
    @ColumnInfo(defaultValue = "NULL") val ttsVoiceName: String? = null,
    @ColumnInfo(defaultValue = "1.0") val ttsSpeechRate: Float = 1f,
    @ColumnInfo(defaultValue = "1.0") val ttsPitch: Float = 1f,
    @ColumnInfo(defaultValue = "''") val ttsEnginePackage: String = "",

    val smsEnabled: Boolean = true,

    val smsTemplate: String = "Water Reminder: Please remember to drink a glass of water now! 💧",

    val voiceMode: String = "TTS", // "RECORDED", "TTS", "BOTH"

    val customVoicePath: String? = null,

    val ttsMessage: String = "Hello! This is your water reminder. Please drink a glass of water now to stay healthy and hydrated.",

    val simSubscriptionId: Int = -1, // -1 for Default SIM

    val updatedAt: Long = System.currentTimeMillis()
)
