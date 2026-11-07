package com.yash.waterreminder.calling

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.yash.waterreminder.R
import com.yash.waterreminder.alarm.ReminderScheduler
import com.yash.waterreminder.alarm.ScheduleCalculator
import com.yash.waterreminder.alarm.QuietHoursPolicy
import com.yash.waterreminder.alarm.NotificationHelper
import com.yash.waterreminder.data.ReminderLog
import com.yash.waterreminder.data.WaterReminderDatabase
import com.yash.waterreminder.messaging.SmsManagerHelper
import com.yash.waterreminder.messaging.SmsSendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CallService : Service() {

    companion object {
        private const val TAG = "CallService"
        private const val CHANNEL_ID = "call_service_channel"
        private const val NOTIFICATION_ID = 2002
        private const val CALL_TIMEOUT_MILLIS = 3 * 60 * 1000L // 3 min safety timeout

        const val EXTRA_LOG_ID = "extra_log_id"
        const val EXTRA_SCHEDULED_AT = "extra_scheduled_at"
        const val EXTRA_RECIPIENT_NUMBER = "extra_recipient_number"
        const val EXTRA_ATTEMPT_NUMBER = "extra_attempt_number"

        fun startService(context: Context, logId: Long, scheduledAt: Long, recipientNumber: String, attemptNumber: Int = 1) {
            val intent = Intent(context, CallService::class.java).apply {
                putExtra(EXTRA_LOG_ID, logId)
                putExtra(EXTRA_SCHEDULED_AT, scheduledAt)
                putExtra(EXTRA_RECIPIENT_NUMBER, recipientNumber)
                putExtra(EXTRA_ATTEMPT_NUMBER, attemptNumber)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopService(context: Context) = context.stopService(Intent(context, CallService::class.java))
    }

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var timeoutJob: Job? = null
    private var telephonyCallback: Any? = null
    private var sawCallState = false
    private var sawOffhook = false
    private var attemptNumber = 1
    private val finalized = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildForegroundNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val logId = intent?.getLongExtra(EXTRA_LOG_ID, -1L) ?: -1L
        val scheduledAt = intent?.getLongExtra(EXTRA_SCHEDULED_AT, System.currentTimeMillis()) ?: System.currentTimeMillis()
        val recipientNumber = intent?.getStringExtra(EXTRA_RECIPIENT_NUMBER) ?: ""
        attemptNumber = intent?.getIntExtra(EXTRA_ATTEMPT_NUMBER, 1) ?: 1
        finalized.set(false)
        sawCallState = false
        sawOffhook = false

        if (logId == -1L || recipientNumber.isBlank()) {
            stopSelf()
            return START_NOT_STICKY
        }

        Log.i(TAG, "CallService started for execution $logId, attempt $attemptNumber")

        // 3-Minute Safety Timeout to prevent service or database hanging
        timeoutJob?.cancel()
        timeoutJob = serviceScope.launch {
            delay(CALL_TIMEOUT_MILLIS)
            Log.w(TAG, "Call tracking timed out after 3 minutes for logId $logId")
            finalizeCallOutcome(logId, scheduledAt, recipientNumber, "TIMEOUT")
        }

        registerCallStateListener(logId, scheduledAt, recipientNumber)

        return START_NOT_STICKY
    }

    private fun registerCallStateListener(logId: Long, scheduledAt: Long, recipientNumber: String) {
        val telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (telephonyManager == null) {
            finalizeCallOutcome(logId, scheduledAt, recipientNumber, "TELEPHONY_UNAVAILABLE")
            return
        }

        var sawOffhook = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    when (state) {
                        TelephonyManager.CALL_STATE_OFFHOOK -> {
                            sawCallState = true
                            sawOffhook = true
                            Log.i(TAG, "Call state OFFHOOK observed")
                            serviceScope.launch {
                                val db = WaterReminderDatabase.getDatabase(applicationContext)
                                val existing = db.reminderDao().getLogById(logId)
                                if (existing != null) {
                                    val updated = existing.copy(
                                        callStatus = "OFFHOOK_OBSERVED_DIALING_OR_ACTIVE"
                                    )
                                    db.reminderDao().insertLog(updated)
                                }
                            }
                        }
                        TelephonyManager.CALL_STATE_IDLE -> {
                            if (!sawCallState) return
                            Log.i(TAG, "Call state IDLE observed. Finalizing call outcome.")
                            try {
                                telephonyManager.unregisterTelephonyCallback(this)
                            } catch (e: Exception) {
                                Log.e(TAG, "Error unregistering callback", e)
                            }
                            timeoutJob?.cancel()
                            val outcome = if (sawOffhook) "OFFHOOK_THEN_IDLE_ANSWER_UNVERIFIED" else "RINGING_THEN_IDLE_ANSWER_UNKNOWN"
                            finalizeCallOutcome(logId, scheduledAt, recipientNumber, outcome)
                        }
                        TelephonyManager.CALL_STATE_RINGING -> sawCallState = true
                    }
                }
            }
            telephonyCallback = callback
            try {
                telephonyManager.registerTelephonyCallback(mainExecutor, callback)
            } catch (e: SecurityException) {
                Log.e(TAG, "SecurityException registering TelephonyCallback", e)
                finalizeCallOutcome(logId, scheduledAt, recipientNumber, "NO_PHONE_STATE_PERMISSION")
            } catch (e: Exception) {
                Log.e(TAG, "Call state callback registration failed", e)
                finalizeCallOutcome(logId, scheduledAt, recipientNumber, "CALL_STATE_OBSERVATION_UNAVAILABLE")
            }
        } else {
            val listener = object : android.telephony.PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    when (state) {
                        TelephonyManager.CALL_STATE_RINGING -> sawCallState = true
                        TelephonyManager.CALL_STATE_OFFHOOK -> { sawCallState = true; sawOffhook = true }
                        TelephonyManager.CALL_STATE_IDLE -> if (sawCallState) {
                            timeoutJob?.cancel()
                            val result = if (sawOffhook) "OFFHOOK_THEN_IDLE_ANSWER_UNVERIFIED" else "RINGING_THEN_IDLE_ANSWER_UNKNOWN"
                            @Suppress("DEPRECATION")
                            telephonyManager.listen(this, android.telephony.PhoneStateListener.LISTEN_NONE)
                            finalizeCallOutcome(logId, scheduledAt, recipientNumber, result)
                        }
                    }
                }
            }
            telephonyCallback = listener
            try {
                @Suppress("DEPRECATION")
                telephonyManager.listen(listener, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
            } catch (e: SecurityException) { finalizeCallOutcome(logId, scheduledAt, recipientNumber, "NO_PHONE_STATE_PERMISSION") }
        }
    }

    private fun finalizeCallOutcome(
        logId: Long,
        scheduledAt: Long,
        recipientNumber: String,
        callOutcome: String
    ) {
        if (!finalized.compareAndSet(false, true)) return
        serviceScope.launch {
            try {
                val db = WaterReminderDatabase.getDatabase(applicationContext)
                val dao = db.reminderDao()
                val settings = dao.getSettingsOnce() ?: return@launch
                val existingLog = dao.getLogById(logId) ?: return@launch
                dao.finishCallAttempt(logId, attemptNumber, System.currentTimeMillis(), callOutcome)

                val now = System.currentTimeMillis()
                var smsStatusResult = existingLog.smsStatus
                var smsSubmittedTime: Long? = existingLog.smsSubmittedAt
                val observedTermination = callOutcome.contains("THEN_IDLE")
                val quiet = dao.getQuietHours()
                val smsBlockedByQuietHours = (existingLog.contributingScheduleIds == "legacy" && !ScheduleCalculator.maySendPostCallSms(settings, now)) || quiet?.let { QuietHoursPolicy.isQuiet(it, now) } == true
                if (settings.smsEnabled && observedTermination && smsBlockedByQuietHours) {
                    smsStatusResult = "SKIPPED_DND"
                    dao.markSmsNotSent(logId, smsStatusResult)
                } else if (settings.smsEnabled && !observedTermination) {
                    smsStatusResult = "NOT_SENT_CALL_END_UNVERIFIED"
                    dao.markSmsNotSent(logId, smsStatusResult)
                }

                // Claim atomically before sending. Timeouts and callback failures never qualify.
                if (settings.smsEnabled && observedTermination && !smsBlockedByQuietHours && dao.claimSmsSubmission(logId) == 1) {
                    if (SmsManagerHelper.hasSmsPermission(applicationContext)) {
                        val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
                        val timeFormatted = sdf.format(Date(scheduledAt))
                        val smsText = settings.smsTemplate.replace("{TIME}", timeFormatted)
                            .replace("{DATE}", SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(scheduledAt)))
                            .replace("{APP_NAME}", "Water Reminder")

                        val result = SmsManagerHelper.sendSms(
                            context = applicationContext,
                            recipientNumber = recipientNumber,
                            messageText = smsText,
                            simSubscriptionId = settings.simSubscriptionId,
                            logId = logId
                        )
                        smsStatusResult = when (result) {
                            is SmsSendResult.Sent -> {
                                smsSubmittedTime = System.currentTimeMillis()
                                dao.markSmsSubmitted(logId, smsSubmittedTime!!)
                                NotificationHelper.showEvent(applicationContext, "SMS submitted", "The reminder message was submitted to the carrier.", 40_000 + logId.toInt())
                                "SUBMITTED"
                            }
                            is SmsSendResult.MissingPermission -> { dao.finishSmsSubmission(logId, "NO_PERMISSION"); "NO_PERMISSION" }
                            is SmsSendResult.Error -> { dao.finishSmsSubmission(logId, "FAILED: ${result.message}"); "FAILED: ${result.message}" }
                        }
                    } else {
                        smsStatusResult = "NO_PERMISSION"
                        dao.finishSmsSubmission(logId, smsStatusResult)
                    }
                }

                if (settings.smsEnabled && observedTermination && smsStatusResult != "SUBMITTED") {
                    NotificationHelper.showEvent(applicationContext, "SMS submission status", smsStatusResult, 40_000 + logId.toInt())
                }

                dao.finalizeCallRecord(logId, now, callOutcome, "Call state $callOutcome. Post-call SMS status: $smsStatusResult")
                NotificationHelper.showEvent(applicationContext, if (callOutcome.contains("THEN_IDLE")) "Call ended" else "Call monitoring ended", "Call outcome: ${callOutcome.replace('_', ' ').lowercase()}", 30_000 + logId.toInt())

                if (attemptNumber == 1 && callOutcome == "RINGING_THEN_IDLE_ANSWER_UNKNOWN") {
                    val retryTime = now + 15 * 60_000L
                    val retryQuiet = ScheduleCalculator.isInsideDnd(settings, retryTime) || quiet?.let { QuietHoursPolicy.isQuiet(it, retryTime) } == true
                    if (retryQuiet) dao.finalizeCallRecord(logId, now, "RETRY_SKIPPED_QUIET_HOURS", "Retry skipped because it falls during quiet hours; no catch-up call will be made.")
                    else if (dao.scheduleRetry(logId, retryTime) == 1 && !ReminderScheduler.scheduleRetry(applicationContext, logId, retryTime)) {
                        dao.finalizeCallRecord(logId, now, "RETRY_NOT_SCHEDULED", "Call outcome is unknown; retry could not be scheduled because exact alarm access is unavailable.")
                    }
                }

                // Reschedule next eligible alarm
                ReminderScheduler.scheduleNextAlarm(applicationContext, settings, dao.getSchedulesOnce(), quiet)

            } catch (e: Exception) {
                Log.e(TAG, "Error finalizing call outcome", e)
            } finally {
                stopSelf()
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Water Reminder Call Monitor",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildForegroundNotification(): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("Water Reminder Active")
            .setContentText("Monitoring reminder call lifecycle...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        super.onDestroy()
        timeoutJob?.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            (telephonyCallback as? TelephonyCallback)?.let { callback ->
                runCatching { manager?.unregisterTelephonyCallback(callback) }
            }
        }
        else {
            val manager = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            (telephonyCallback as? android.telephony.PhoneStateListener)?.let { listener ->
                @Suppress("DEPRECATION")
                runCatching { manager?.listen(listener, android.telephony.PhoneStateListener.LISTEN_NONE) }
            }
        }
        serviceScope.coroutineContext[Job]?.cancel()
        Log.i(TAG, "CallService destroyed.")
    }
}
