package com.yash.waterreminder.messaging

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.yash.waterreminder.calling.SimManager
import com.yash.waterreminder.data.WaterReminderDatabase

sealed class SmsSendResult {
    object Sent : SmsSendResult()
    object MissingPermission : SmsSendResult()
    data class Error(val message: String) : SmsSendResult()
}

object SmsManagerHelper {

    private const val TAG = "SmsManagerHelper"

    fun hasSmsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Sends automated post-call SMS using configured subscription SIM or default SMS manager.
     */
    suspend fun sendSms(
        context: Context,
        recipientNumber: String,
        messageText: String,
        simSubscriptionId: Int = -1,
        logId: Long = 0L
    ): SmsSendResult {
        if (!hasSmsPermission(context)) {
            Log.w(TAG, "SEND_SMS permission missing")
            return SmsSendResult.MissingPermission
        }

        val cleanedNumber = recipientNumber.trim().replace(Regex("[^0-9+]"), "")
        if (cleanedNumber.isBlank()) {
            return SmsSendResult.Error("Recipient phone number is invalid.")
        }
        if (simSubscriptionId != -1 && SimManager.getAvailableSims(context).none { it.subscriptionId == simSubscriptionId }) {
            return SmsSendResult.Error("Selected SIM is unavailable. No alternate SIM was selected.")
        }

        return try {
            val smsManager: SmsManager = if (simSubscriptionId != -1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java).createForSubscriptionId(simSubscriptionId)
            } else if (simSubscriptionId != -1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                @Suppress("DEPRECATION")
                SmsManager.getSmsManagerForSubscriptionId(simSubscriptionId)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }

            val parts = smsManager.divideMessage(messageText)
            WaterReminderDatabase.getDatabase(context.applicationContext).reminderDao().setSmsPartCount(logId, parts.size.coerceAtLeast(1))
            val sentPIs = ArrayList<PendingIntent>()
            val deliveredPIs = ArrayList<PendingIntent>()
            parts.indices.forEach { index ->
                fun callback(action: String, kind: String, offset: Int): PendingIntent {
                    val callbackIntent = Intent(action).apply {
                        putExtra(SmsStatusReceiver.EXTRA_LOG_ID, logId)
                        putExtra(SmsStatusReceiver.EXTRA_PART_INDEX, index)
                        putExtra(SmsStatusReceiver.EXTRA_CALLBACK_TYPE, kind)
                    }
                    return PendingIntent.getBroadcast(context, (logId * 100 + offset + index).toInt(), callbackIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                }
                sentPIs += callback(SmsStatusReceiver.ACTION_SMS_SENT, "SENT", 30_000)
                deliveredPIs += callback(SmsStatusReceiver.ACTION_SMS_DELIVERED, "DELIVERED", 40_000)
            }
            if (parts.size > 1) smsManager.sendMultipartTextMessage(cleanedNumber, null, parts, sentPIs, deliveredPIs)
            else smsManager.sendTextMessage(cleanedNumber, null, parts.firstOrNull() ?: messageText, sentPIs.first(), deliveredPIs.first())

            Log.i(TAG, "SMS submission accepted via subscription: $simSubscriptionId")
            SmsSendResult.Sent
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException sending SMS", e)
            SmsSendResult.MissingPermission
        } catch (e: Exception) {
            Log.e(TAG, "Failed to send SMS", e)
            SmsSendResult.Error(e.localizedMessage ?: "Unknown SMS error")
        }
    }
}
