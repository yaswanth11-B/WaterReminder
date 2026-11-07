package com.yash.waterreminder.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ReminderSettings::class, ReminderLog::class, ReminderExecutionClaim::class, ReminderSchedule::class, QuietHoursSettings::class, SmsPartStatus::class, ReminderCallAttempt::class],
    version = 16,
    exportSchema = false
)
abstract class WaterReminderDatabase : RoomDatabase() {
    abstract fun reminderDao(): ReminderDao

    companion object {
        @Volatile
        private var INSTANCE: WaterReminderDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN smsTemplate TEXT NOT NULL DEFAULT 'Water Reminder: Please remember to drink a glass of water now! 💧'")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN customVoicePath TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsMessage TEXT NOT NULL DEFAULT 'Hello! This is your water reminder. Please drink a glass of water now to stay healthy and hydrated.'")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN simSubscriptionId INTEGER NOT NULL DEFAULT -1")

                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN callInitiatedAt INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN callCompletedAt INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN voicePlaybackResult TEXT NOT NULL DEFAULT 'NOT_STARTED'")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN callConnectedAt INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN smsSubmittedAt INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN dndEnabled INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN dndStartHour INTEGER NOT NULL DEFAULT 22")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN dndStartMinute INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN dndEndHour INTEGER NOT NULL DEFAULT 7")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN dndEndMinute INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN daysOfWeekMask INTEGER NOT NULL DEFAULT 127")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN themeMode TEXT NOT NULL DEFAULT 'SYSTEM'")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_execution_claims (scheduledAt INTEGER NOT NULL, claimedAt INTEGER NOT NULL, PRIMARY KEY(scheduledAt))")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsLanguageTag TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsVoiceName TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsSpeechRate REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsPitch REAL NOT NULL DEFAULT 1.0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN smsDeliveredAt INTEGER DEFAULT NULL")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_schedules (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, enabled INTEGER NOT NULL, mode TEXT NOT NULL, startHour INTEGER NOT NULL, startMinute INTEGER NOT NULL, endHour INTEGER NOT NULL, endMinute INTEGER NOT NULL, intervalMinutes INTEGER NOT NULL, specificTimes TEXT NOT NULL, daysOfWeekMask INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("INSERT INTO reminder_schedules (name, enabled, mode, startHour, startMinute, endHour, endMinute, intervalMinutes, specificTimes, daysOfWeekMask, createdAt, updatedAt) SELECT 'My schedule', 1, 'INTERVAL', startHour, startMinute, endHour, endMinute, intervalMinutes, '', daysOfWeekMask, updatedAt, updatedAt FROM reminder_settings WHERE id = 1 AND NOT EXISTS (SELECT 1 FROM reminder_schedules)")
                db.execSQL("CREATE TABLE IF NOT EXISTS quiet_hours (id INTEGER NOT NULL PRIMARY KEY, enabled INTEGER NOT NULL, startHour INTEGER NOT NULL, startMinute INTEGER NOT NULL, endHour INTEGER NOT NULL, endMinute INTEGER NOT NULL, weekdayOverrides TEXT NOT NULL, holidayEnabled INTEGER NOT NULL, holidayStartDate TEXT NOT NULL, holidayEndDate TEXT NOT NULL, holidayName TEXT NOT NULL)")
                db.execSQL("INSERT OR IGNORE INTO quiet_hours VALUES (1, COALESCE((SELECT dndEnabled FROM reminder_settings WHERE id=1),0), COALESCE((SELECT dndStartHour FROM reminder_settings WHERE id=1),22), COALESCE((SELECT dndStartMinute FROM reminder_settings WHERE id=1),0), COALESCE((SELECT dndEndHour FROM reminder_settings WHERE id=1),7), COALESCE((SELECT dndEndMinute FROM reminder_settings WHERE id=1),0), '', 0, '', '', '')")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN contributingScheduleIds TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN attemptCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN timeZoneId TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN smsPartCount INTEGER NOT NULL DEFAULT 1")
                db.execSQL("CREATE TABLE IF NOT EXISTS sms_part_status (logId INTEGER NOT NULL, partIndex INTEGER NOT NULL, callbackType TEXT NOT NULL, status TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(logId, partIndex, callbackType))")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_call_attempts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, executionLogId INTEGER NOT NULL, attemptNumber INTEGER NOT NULL, startedAt INTEGER NOT NULL, endedAt INTEGER, result TEXT NOT NULL, simSubscriptionId INTEGER NOT NULL, timeZoneId TEXT NOT NULL)")
            }
        }
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE reminder_logs ADD COLUMN retryAt INTEGER") }
        }
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) { db.execSQL("ALTER TABLE reminder_settings ADD COLUMN ttsEnginePackage TEXT NOT NULL DEFAULT ''") }
        }
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN smsSubmissionStatus TEXT NOT NULL DEFAULT 'PENDING'")
                db.execSQL("ALTER TABLE reminder_logs ADD COLUMN smsDeliveryStatus TEXT NOT NULL DEFAULT 'NOT_REQUESTED'")
                db.execSQL("UPDATE reminder_logs SET smsSubmissionStatus = CASE WHEN smsStatus IN ('WAITING_FOR_CALL_END','SUBMITTING','SUBMITTED','DELIVERED','NO_PERMISSION','NOT_SENT_CALL_NOT_ESTABLISHED','NOT_SENT_CALL_END_UNVERIFIED','SKIPPED','SKIPPED_DND') OR smsStatus LIKE 'FAILED%' OR smsStatus LIKE 'DELIVERY_FAILED%' THEN CASE WHEN smsStatus = 'DELIVERED' OR smsStatus LIKE 'DELIVERY_FAILED%' THEN 'SUBMITTED' ELSE smsStatus END ELSE 'PENDING' END")
                db.execSQL("UPDATE reminder_logs SET smsDeliveryStatus = CASE WHEN smsStatus = 'DELIVERED' THEN 'DELIVERED' WHEN smsStatus LIKE 'DELIVERY_FAILED%' THEN smsStatus ELSE 'NOT_REQUESTED' END")
            }
        }

        fun getDatabase(context: Context): WaterReminderDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WaterReminderDatabase::class.java,
                    "water_reminder_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15, MIGRATION_15_16)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
