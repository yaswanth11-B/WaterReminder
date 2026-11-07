package com.yash.waterreminder.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminder_schedules ORDER BY createdAt") fun getSchedules(): Flow<List<ReminderSchedule>>
    @Query("SELECT * FROM reminder_schedules ORDER BY createdAt") suspend fun getSchedulesOnce(): List<ReminderSchedule>
    @Upsert suspend fun saveSchedule(schedule: ReminderSchedule)
    @Query("UPDATE reminder_schedules SET enabled = :enabled, updatedAt = :updatedAt WHERE id = :id") suspend fun setScheduleEnabled(id: Long, enabled: Boolean, updatedAt: Long)
    @Query("DELETE FROM reminder_schedules WHERE id = :id") suspend fun deleteSchedule(id: Long)
    @Query("DELETE FROM reminder_schedules") suspend fun deleteAllSchedules()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertSchedules(schedules: List<ReminderSchedule>)
    @Query("UPDATE reminder_schedules SET enabled = :enabled, updatedAt = :updatedAt") suspend fun setAllSchedulesEnabled(enabled: Boolean, updatedAt: Long)
    @Query("SELECT * FROM quiet_hours WHERE id = 1 LIMIT 1") suspend fun getQuietHours(): QuietHoursSettings?
    @Upsert suspend fun saveQuietHours(settings: QuietHoursSettings)
    @Transaction
    suspend fun replaceConfiguration(settings: ReminderSettings, schedules: List<ReminderSchedule>, quiet: QuietHoursSettings) {
        saveSettings(settings)
        deleteAllSchedules()
        if (schedules.isNotEmpty()) insertSchedules(schedules)
        saveQuietHours(quiet)
    }
    @androidx.room.Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun claimScheduledReminder(claim: ReminderExecutionClaim): Long

    @Query("SELECT c.* FROM reminder_execution_claims c LEFT JOIN reminder_logs l ON l.scheduledAt = c.scheduledAt WHERE l.id IS NULL")
    suspend fun getUnloggedExecutionClaims(): List<ReminderExecutionClaim>

    @Query("SELECT * FROM reminder_settings WHERE id = 1 LIMIT 1")
    fun getSettings(): Flow<ReminderSettings?>

    @Query("SELECT * FROM reminder_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsOnce(): ReminderSettings?

    @Upsert
    suspend fun saveSettings(settings: ReminderSettings)

    @Query("SELECT * FROM reminder_logs ORDER BY scheduledAt DESC")
    fun getAllLogs(): Flow<List<ReminderLog>>

    @Query("SELECT * FROM reminder_logs WHERE callStatus != 'SKIPPED' AND callStatus != 'PENDING' ORDER BY scheduledAt DESC")
    fun getCallLogs(): Flow<List<ReminderLog>>

    @Query("SELECT * FROM reminder_logs WHERE smsStatus != 'DISABLED' AND smsStatus != 'PENDING' ORDER BY scheduledAt DESC")
    fun getSmsLogs(): Flow<List<ReminderLog>>

    @Query("SELECT * FROM reminder_logs WHERE id = :id LIMIT 1")
    suspend fun getLogById(id: Long): ReminderLog?
    @Query("UPDATE reminder_logs SET smsPartCount = :count WHERE id = :id") suspend fun setSmsPartCount(id: Long, count: Int)
    @androidx.room.Upsert suspend fun saveSmsPartStatus(status: SmsPartStatus)
    @Insert suspend fun insertCallAttempt(attempt: ReminderCallAttempt): Long
    @Query("UPDATE reminder_call_attempts SET endedAt = :endedAt, result = :result WHERE executionLogId = :logId AND attemptNumber = :attempt") suspend fun finishCallAttempt(logId: Long, attempt: Int, endedAt: Long, result: String)
    @Query("SELECT * FROM reminder_call_attempts WHERE executionLogId = :logId ORDER BY attemptNumber") suspend fun getCallAttempts(logId: Long): List<ReminderCallAttempt>
    @Query("UPDATE reminder_logs SET attemptCount = 2, callStatus = 'RETRY_INITIATION_PENDING', smsStatus = CASE WHEN smsStatus IN ('NOT_SENT_CALL_NOT_ESTABLISHED','NOT_SENT_CALL_END_UNVERIFIED') THEN 'WAITING_FOR_CALL_END' ELSE smsStatus END, details = details || ' Retry attempt scheduled.' WHERE id = :logId AND attemptCount = 1") suspend fun claimRetryAttempt(logId: Long): Int
    @Query("UPDATE reminder_logs SET callStatus = 'RETRY_SCHEDULED', retryAt = :retryAt, details = details || ' One retry scheduled.' WHERE id = :logId AND attemptCount = 1") suspend fun scheduleRetry(logId: Long, retryAt: Long): Int
    @Query("UPDATE reminder_logs SET retryAt = NULL WHERE id = :logId") suspend fun clearRetryTime(logId: Long)
    @Query("SELECT * FROM reminder_logs WHERE callStatus = 'RETRY_SCHEDULED' AND retryAt IS NOT NULL") suspend fun getScheduledRetries(): List<ReminderLog>
    @Query("SELECT * FROM reminder_logs WHERE callStatus = 'RINGING_THEN_IDLE_ANSWER_UNKNOWN' AND attemptCount = 1 AND retryAt IS NULL") suspend fun getRetryRecoveryCandidates(): List<ReminderLog>
    @Query("SELECT * FROM sms_part_status WHERE logId = :logId AND callbackType = :callbackType") suspend fun getSmsPartStatuses(logId: Long, callbackType: String): List<SmsPartStatus>

    @Query("SELECT * FROM reminder_logs WHERE scheduledAt = :scheduledAt LIMIT 1")
    suspend fun getLogForScheduledTime(scheduledAt: Long): ReminderLog?

    @Query("UPDATE reminder_logs SET smsStatus = CASE WHEN smsStatus = 'DELIVERED' AND :smsStatus = 'SUBMITTED' THEN smsStatus ELSE :smsStatus END, smsSubmittedAt = :smsSubmittedAt WHERE id = :id")
    suspend fun updateSmsStatus(id: Long, smsStatus: String, smsSubmittedAt: Long)

    @Query("UPDATE reminder_logs SET smsStatus = 'SUBMITTING' WHERE id = :id AND smsStatus = 'WAITING_FOR_CALL_END'")
    suspend fun claimSmsSubmission(id: Long): Int

    @Query("UPDATE reminder_logs SET smsStatus = 'SUBMITTED', smsSubmittedAt = :submittedAt WHERE id = :id AND smsStatus = 'SUBMITTING'")
    suspend fun markSmsSubmitted(id: Long, submittedAt: Long): Int

    @Query("UPDATE reminder_logs SET smsStatus = :status WHERE id = :id AND smsStatus = 'SUBMITTING'")
    suspend fun finishSmsSubmission(id: Long, status: String): Int

    @Query("UPDATE reminder_logs SET smsStatus = :status WHERE id = :id AND smsStatus = 'WAITING_FOR_CALL_END'")
    suspend fun markSmsNotSent(id: Long, status: String): Int

    @Query("UPDATE reminder_logs SET smsStatus = :smsStatus, smsSubmittedAt = CASE WHEN :smsStatus IN ('SUBMITTED', 'DELIVERED') THEN COALESCE(smsSubmittedAt, :deliveredAt) ELSE smsSubmittedAt END, smsDeliveredAt = CASE WHEN :smsStatus = 'DELIVERED' THEN :deliveredAt ELSE smsDeliveredAt END WHERE id = :id AND ((smsStatus IN ('SUBMITTING', 'SUBMITTED', 'SUBMISSION_INTERRUPTED_UNVERIFIED') AND (:smsStatus IN ('SUBMITTED', 'DELIVERED') OR :smsStatus LIKE '%FAILED%')))")
    suspend fun updateSmsCallbackStatus(id: Long, smsStatus: String, deliveredAt: Long?): Int

    @Query("UPDATE reminder_logs SET callCompletedAt = :completedAt, callStatus = :callStatus, voicePlaybackResult = 'NOT_USED_REMOTE_AUDIO_UNSUPPORTED', details = :details WHERE id = :id")
    suspend fun finalizeCallRecord(id: Long, completedAt: Long, callStatus: String, details: String)

    @Query("UPDATE reminder_logs SET callInitiatedAt = :initiatedAt, callStatus = CASE WHEN callStatus IN ('CALL_INITIATION_PENDING','RETRY_INITIATION_PENDING') THEN 'CALL_REQUEST_DISPATCHED' ELSE callStatus END, details = 'Android accepted the outgoing call intent; this does not confirm call connection.' WHERE id = :id")
    suspend fun markCallRequestDispatched(id: Long, initiatedAt: Long): Int

    @Query("UPDATE reminder_logs SET callStatus = 'PROCESS_INTERRUPTED_OUTCOME_UNVERIFIED', smsStatus = CASE WHEN smsStatus = 'WAITING_FOR_CALL_END' THEN 'NOT_SENT_CALL_END_UNVERIFIED' WHEN smsStatus = 'SUBMITTING' THEN 'SUBMISSION_INTERRUPTED_UNVERIFIED' ELSE smsStatus END, details = 'Call monitoring ended with process death; final call outcome or SMS submission may be unknown.' WHERE callStatus IN ('CALL_INITIATION_PENDING', 'CALL_REQUEST_DISPATCHED', 'RETRY_INITIATION_PENDING', 'OFFHOOK_OBSERVED_DIALING_OR_ACTIVE')")
    suspend fun markInterruptedCallAttemptsUnverified()

    @Query("UPDATE reminder_logs SET callStatus = :callStatus, callCompletedAt = :callCompletedAt, voicePlaybackResult = :voicePlaybackResult, details = :details WHERE id = :id")
    suspend fun updateCallOutcome(id: Long, callStatus: String, callCompletedAt: Long, voicePlaybackResult: String, details: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ReminderLog): Long

    @Query("DELETE FROM reminder_logs")
    suspend fun clearLogs()
}
