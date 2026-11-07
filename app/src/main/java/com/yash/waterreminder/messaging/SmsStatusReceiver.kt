package com.yash.waterreminder.messaging

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.util.Log
import com.yash.waterreminder.data.WaterReminderDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsStatusReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "SmsStatusReceiver"
        const val ACTION_SMS_SENT = "com.yash.waterreminder.SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.yash.waterreminder.SMS_DELIVERED"
        const val EXTRA_LOG_ID = "extra_log_id"
        const val EXTRA_PART_INDEX = "part_index"
        const val EXTRA_CALLBACK_TYPE = "callback_type"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val logId = intent.getLongExtra(EXTRA_LOG_ID, -1L)
        val action = intent.action
        val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
        val callbackType = intent.getStringExtra(EXTRA_CALLBACK_TYPE) ?: if (action == ACTION_SMS_SENT) "SENT" else "DELIVERED"
        Log.i(TAG, "SMS status action received: $action for logId: $logId")

        if (logId == -1L) return

        val resultCode = resultCode
        val statusText = when (action) {
            ACTION_SMS_SENT -> when (resultCode) {
                Activity.RESULT_OK -> "SUBMITTED"
                SmsManager.RESULT_ERROR_NO_SERVICE -> "FAILED_NO_SERVICE"
                SmsManager.RESULT_ERROR_RADIO_OFF -> "FAILED_RADIO_OFF"
                else -> "FAILED_GENERIC_$resultCode"
            }
            ACTION_SMS_DELIVERED -> when (resultCode) {
                Activity.RESULT_OK -> "DELIVERED"
                else -> "DELIVERY_FAILED_$resultCode"
            }
            else -> "UNKNOWN"
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val db = WaterReminderDatabase.getDatabase(context.applicationContext)
                val dao = db.reminderDao()
                val callbackAt = if (statusText == "SUBMITTED" || statusText == "DELIVERED") System.currentTimeMillis() else null

                dao.saveSmsPartStatus(com.yash.waterreminder.data.SmsPartStatus(logId, partIndex, callbackType, statusText, System.currentTimeMillis()))
                val log = dao.getLogById(logId) ?: return@launch
                val partResults = dao.getSmsPartStatuses(logId, callbackType)
                val failed = partResults.any { it.status.startsWith("FAILED") }
                if (failed && callbackType == "SENT") {
                    dao.updateSmsStatus(logId, partResults.first { it.status.startsWith("FAILED") }.status, log.smsSubmittedAt ?: System.currentTimeMillis())
                    com.yash.waterreminder.alarm.NotificationHelper.showEvent(context, "SMS submission failed", "The carrier could not accept one or more message parts.", 40_000 + logId.toInt())
                }
                else if (partResults.size >= log.smsPartCount && callbackType == "SENT") {
                    dao.updateSmsStatus(logId, "SUBMITTED", System.currentTimeMillis())
                    com.yash.waterreminder.alarm.NotificationHelper.showEvent(context, "SMS submitted", "The reminder message was submitted to the carrier.", 40_000 + logId.toInt())
                } else if (partResults.size >= log.smsPartCount && callbackType == "DELIVERED" && partResults.all { it.status == "DELIVERED" }) {
                    dao.updateSmsCallbackStatus(logId, "DELIVERED", System.currentTimeMillis())
                    com.yash.waterreminder.alarm.NotificationHelper.showEvent(context, "SMS delivered", "The carrier confirmed delivery of the reminder message.", 50_000 + logId.toInt())
                } else if (partResults.size >= log.smsPartCount && callbackType == "DELIVERED" && partResults.any { it.status.startsWith("DELIVERY_FAILED") }) {
                    dao.updateSmsCallbackStatus(logId, "DELIVERY_FAILED", System.currentTimeMillis())
                    com.yash.waterreminder.alarm.NotificationHelper.showEvent(context, "SMS delivery not confirmed", "The carrier did not confirm delivery of all message parts.", 50_000 + logId.toInt())
                }
                Log.i(TAG, "Updated log $logId with SMS status: $statusText")
            } catch (e: Exception) {
                Log.e(TAG, "Error updating SMS status for log $logId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
