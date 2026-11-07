package com.yash.waterreminder.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import com.yash.waterreminder.alarm.MultiScheduleCalculator
import com.yash.waterreminder.alarm.QuietHoursPolicy

data class SlotClaimDecision(val claimed: Boolean, val shouldExecute: Boolean, val scheduleIds: Set<Long> = emptySet(), val skippedStatus: String? = null, val logId: Long? = null)
data class RetryClaimDecision(val claimed: Boolean, val result: String)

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

    @Transaction
    suspend fun claimCurrentScheduledExecution(claim: ReminderExecutionClaim, quietAt: Long): SlotClaimDecision {
        val settings = getSettingsOnce() ?: return SlotClaimDecision(false, false, skippedStatus = "SKIPPED_PAUSED")
        val schedules = getSchedulesOnce()
        if (!settings.enabled || settings.recipientNumber.isBlank() || schedules.none { it.enabled }) {
            return SlotClaimDecision(false, false, skippedStatus = "SKIPPED_PAUSED")
        }
        val occurrence = MultiScheduleCalculator.upcoming(schedules, claim.scheduledAt - 86_400_000L, 2)
            .firstOrNull { it.epochMillis == claim.scheduledAt }
        val inserted = claimScheduledReminder(claim)
        if (inserted == -1L) {
            if (getLogForScheduledTime(claim.scheduledAt) == null) {
                val id = insertLog(ReminderLog(scheduledAt = claim.scheduledAt, executedAt = quietAt, callStatus = "SKIPPED_PRIOR_CLAIM", voicePlaybackResult = "SKIPPED", smsStatus = "SKIPPED", smsSubmissionStatus = "SKIPPED", details = "A prior durable execution claim existed without a completed execution record. Suppressed safely; no catch-up call was made.", timeZoneId = java.time.ZoneId.systemDefault().id))
                return SlotClaimDecision(false, false, skippedStatus = "SKIPPED_PRIOR_CLAIM", logId = id)
            }
            return SlotClaimDecision(false, false, skippedStatus = "DUPLICATE")
        }
        if (occurrence == null) {
            val id = insertLog(ReminderLog(scheduledAt = claim.scheduledAt, executedAt = quietAt, callStatus = "SKIPPED_SCHEDULE_CHANGED", voicePlaybackResult = "SKIPPED", smsStatus = "SKIPPED", smsSubmissionStatus = "SKIPPED", details = "Schedule changed before execution; no call or SMS was made.", timeZoneId = java.time.ZoneId.systemDefault().id))
            return SlotClaimDecision(true, false, skippedStatus = "SKIPPED_SCHEDULE_CHANGED", logId = id)
        }
        val quiet = getQuietHours()
        if (quiet?.let { QuietHoursPolicy.isQuiet(it, claim.scheduledAt) || QuietHoursPolicy.isQuiet(it, quietAt) } == true) {
            val id = insertLog(ReminderLog(scheduledAt = claim.scheduledAt, executedAt = quietAt, callStatus = "SKIPPED_DND", voicePlaybackResult = "SKIPPED", smsStatus = "SKIPPED", smsSubmissionStatus = "SKIPPED", details = "Reminder skipped during quiet hours or holiday mode. No call or SMS was started.", contributingScheduleIds = occurrence.scheduleIds.joinToString(","), timeZoneId = java.time.ZoneId.systemDefault().id))
            return SlotClaimDecision(true, false, occurrence.scheduleIds, "SKIPPED_DND", id)
        }
        val id = insertLog(ReminderLog(scheduledAt = claim.scheduledAt, executedAt = quietAt, callStatus = "CALL_INITIATION_PENDING", voicePlaybackResult = "NOT_STARTED", smsStatus = if (settings.smsEnabled) "WAITING_FOR_CALL_END" else "DISABLED", details = "Reminder execution durably claimed; call initiation pending.", contributingScheduleIds = occurrence.scheduleIds.joinToString(","), timeZoneId = java.time.ZoneId.systemDefault().id))
        return SlotClaimDecision(true, true, occurrence.scheduleIds, logId = id)
    }

    @Transaction
    suspend fun recordMissedOccurrence(claim: ReminderExecutionClaim, log: ReminderLog): Boolean {
        val settings = getSettingsOnce() ?: return false
        val enabledIds = getSchedulesOnce().filter { it.enabled }.map { it.id }.toSet()
        val contributors = log.contributingScheduleIds.split(',').mapNotNull(String::toLongOrNull).toSet()
        if (!settings.enabled || contributors.isEmpty() || contributors.none { it in enabledIds }) return false
        if (getLogForScheduledTime(claim.scheduledAt) != null) return false
        // An earlier process may have committed the claim and died before writing history.
        // Heal that orphan atomically; never execute the old slot.
        if (claimScheduledReminder(claim) == -1L && getLogForScheduledTime(claim.scheduledAt) != null) return false
        insertLog(log)
        return true
    }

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
    @Query("UPDATE reminder_logs SET attemptCount = 2, callStatus = 'RETRY_INITIATION_PENDING', smsStatus = CASE WHEN smsStatus IN ('NOT_SENT_CALL_NOT_ESTABLISHED','NOT_SENT_CALL_END_UNVERIFIED') THEN 'WAITING_FOR_CALL_END' ELSE smsStatus END, smsSubmissionStatus = CASE WHEN smsSubmissionStatus IN ('NOT_SENT_CALL_NOT_ESTABLISHED','NOT_SENT_CALL_END_UNVERIFIED') THEN 'WAITING_FOR_CALL_END' ELSE smsSubmissionStatus END, details = details || ' Retry attempt scheduled.' WHERE id = :logId AND attemptCount = 1") suspend fun claimRetryAttempt(logId: Long): Int
    @Query("UPDATE reminder_logs SET callStatus = 'RETRY_SCHEDULED', retryAt = :retryAt, details = details || ' One retry scheduled.' WHERE id = :logId AND attemptCount = 1") suspend fun scheduleRetry(logId: Long, retryAt: Long): Int

    @Transaction
    suspend fun scheduleRetryIfSourceActive(logId: Long, retryAt: Long): Int {
        val log = getLogById(logId) ?: return 0
        if (log.callStatus !in setOf("INITIATION_FAILED", "CALL_MONITOR_START_FAILED") || log.attemptCount != 1) return 0
        val settings = getSettingsOnce() ?: return 0
        val schedules = getSchedulesOnce()
        val ids = log.contributingScheduleIds.split(',').mapNotNull(String::toLongOrNull).toSet()
        val activeSource = ids.isNotEmpty() && ids.any { id -> schedules.any { it.id == id && it.enabled } }
        if (!settings.enabled || !activeSource) {
            updateRetryTerminalState(logId, "RETRY_SKIPPED_PAUSED", "Retry canceled because automation or every contributing schedule is paused or deleted.", System.currentTimeMillis())
            return 0
        }
        val quiet = getQuietHours()
        if (quiet?.let { QuietHoursPolicy.isQuiet(it, retryAt) } == true) {
            updateRetryTerminalState(logId, "RETRY_SKIPPED_QUIET_HOURS", "Retry skipped because quiet hours apply at the retry time.", System.currentTimeMillis())
            return 0
        }
        return scheduleRetry(logId, retryAt)
    }
    @Query("UPDATE reminder_logs SET retryAt = NULL WHERE id = :logId") suspend fun clearRetryTime(logId: Long)
    @Query("SELECT * FROM reminder_logs WHERE callStatus = 'RETRY_SCHEDULED' AND retryAt IS NOT NULL") suspend fun getScheduledRetries(): List<ReminderLog>
    @Query("SELECT * FROM reminder_logs WHERE callStatus = 'RINGING_THEN_IDLE_ANSWER_UNKNOWN' AND attemptCount = 1 AND retryAt IS NULL") suspend fun getRetryRecoveryCandidates(): List<ReminderLog>

    @Transaction
    suspend fun claimRetryIfCurrentScheduleEnabled(logId: Long, now: Long): RetryClaimDecision {
        val log = getLogById(logId) ?: return RetryClaimDecision(false, "NOT_FOUND")
        if (log.callStatus != "RETRY_SCHEDULED" || log.retryAt == null || log.retryAt > now || log.attemptCount != 1) return RetryClaimDecision(false, "NOT_DUE")
        val settings = getSettingsOnce() ?: return RetryClaimDecision(false, "NOT_CONFIGURED")
        val schedules = getSchedulesOnce()
        val contributors = log.contributingScheduleIds.split(',').mapNotNull(String::toLongOrNull).toSet()
        val sourceEnabled = when {
            log.contributingScheduleIds == "legacy" -> true
            contributors.isEmpty() -> false
            else -> contributors.any { id -> schedules.any { it.id == id && it.enabled } }
        }
        if (!settings.enabled || !sourceEnabled) {
            updateRetryTerminalState(logId, "RETRY_SKIPPED_PAUSED", "Retry canceled because global automation or a contributing schedule is paused or removed.", now)
            return RetryClaimDecision(false, "RETRY_SKIPPED_PAUSED")
        }
        val quiet = getQuietHours()
        val legacyQuiet = log.contributingScheduleIds == "legacy" && com.yash.waterreminder.alarm.ScheduleCalculator.isInsideDnd(settings, now)
        if (legacyQuiet || quiet?.let { QuietHoursPolicy.isQuiet(it, now) || QuietHoursPolicy.isQuiet(it, log.retryAt) } == true) {
            updateRetryTerminalState(logId, "RETRY_SKIPPED_QUIET_HOURS", "Retry skipped because quiet hours are active.", now)
            return RetryClaimDecision(false, "RETRY_SKIPPED_QUIET_HOURS")
        }
        if (now - log.retryAt > 60_000L) {
            updateRetryTerminalState(logId, "RETRY_SKIPPED_STALE", "Retry was late; catch-up calls are disabled.", now)
            return RetryClaimDecision(false, "RETRY_SKIPPED_STALE")
        }
        return if (claimRetryAttempt(logId) == 1) RetryClaimDecision(true, "CLAIMED") else RetryClaimDecision(false, "NOT_DUE")
    }

    @Transaction
    suspend fun cancelRetryIfSourceInactive(logId: Long): Boolean {
        val log = getLogById(logId) ?: return false
        if (log.callStatus != "RETRY_SCHEDULED") return false
        val settings = getSettingsOnce() ?: return false
        val schedules = getSchedulesOnce()
        val contributors = log.contributingScheduleIds.split(',').mapNotNull(String::toLongOrNull).toSet()
        val sourceEnabled = when {
            log.contributingScheduleIds == "legacy" -> true
            contributors.isEmpty() -> false
            else -> contributors.any { id -> schedules.any { it.id == id && it.enabled } }
        }
        if (settings.enabled && sourceEnabled) return false
        return updateRetryTerminalState(logId, "RETRY_SKIPPED_PAUSED", "Retry canceled because global automation or a contributing schedule is paused or removed.", System.currentTimeMillis()) == 1
    }

    @Query("UPDATE reminder_logs SET callStatus = :status, retryAt = NULL, callCompletedAt = :now, details = :details WHERE id = :logId AND callStatus = 'RETRY_SCHEDULED'")
    suspend fun updateRetryTerminalState(logId: Long, status: String, details: String, now: Long): Int
    @Query("SELECT * FROM sms_part_status WHERE logId = :logId AND callbackType = :callbackType") suspend fun getSmsPartStatuses(logId: Long, callbackType: String): List<SmsPartStatus>

    @Query("SELECT * FROM reminder_logs WHERE scheduledAt = :scheduledAt LIMIT 1")
    suspend fun getLogForScheduledTime(scheduledAt: Long): ReminderLog?

    @Query("UPDATE reminder_logs SET smsStatus = CASE WHEN smsDeliveryStatus = 'DELIVERED' AND :smsStatus = 'SUBMITTED' THEN smsStatus ELSE :smsStatus END, smsSubmissionStatus = :smsStatus, smsSubmittedAt = :smsSubmittedAt WHERE id = :id")
    suspend fun updateSmsStatus(id: Long, smsStatus: String, smsSubmittedAt: Long)

    @Query("UPDATE reminder_logs SET smsStatus = 'SUBMITTING', smsSubmissionStatus = 'SUBMITTING' WHERE id = :id AND smsStatus = 'WAITING_FOR_CALL_END'")
    suspend fun claimSmsSubmission(id: Long): Int

    @Query("UPDATE reminder_logs SET smsStatus = 'SUBMITTED', smsSubmissionStatus = 'SUBMITTED', smsSubmittedAt = :submittedAt WHERE id = :id AND smsStatus = 'SUBMITTING'")
    suspend fun markSmsSubmitted(id: Long, submittedAt: Long): Int

    @Query("UPDATE reminder_logs SET smsStatus = :status, smsSubmissionStatus = :status WHERE id = :id AND smsStatus = 'SUBMITTING'")
    suspend fun finishSmsSubmission(id: Long, status: String): Int

    @Query("UPDATE reminder_logs SET smsStatus = :status, smsSubmissionStatus = :status WHERE id = :id AND smsStatus = 'WAITING_FOR_CALL_END'")
    suspend fun markSmsNotSent(id: Long, status: String): Int

    @Query("UPDATE reminder_logs SET smsDeliveryStatus = :smsStatus, smsStatus = CASE WHEN :smsStatus = 'DELIVERED' THEN 'DELIVERED' WHEN :smsStatus LIKE 'DELIVERY_FAILED%' THEN 'DELIVERY_FAILED' ELSE smsStatus END, smsDeliveredAt = CASE WHEN :smsStatus = 'DELIVERED' THEN :deliveredAt ELSE smsDeliveredAt END WHERE id = :id AND smsSubmissionStatus IN ('SUBMITTING','SUBMITTED','SUBMISSION_INTERRUPTED_UNVERIFIED')")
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
