package com.yash.waterreminder.calling

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import com.yash.waterreminder.calling.SimManager
import androidx.core.content.ContextCompat

sealed class CallInitiationResult {
    object Success : CallInitiationResult()
    object MissingPermission : CallInitiationResult()
    data class Error(val message: String) : CallInitiationResult()
}

object CallManager {

    private const val TAG = "CallManager"

    fun hasCallPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Initiates a direct outgoing cellular call to target phone number using configured SIM.
     */
    @Suppress("MissingPermission")
    fun placeCall(context: Context, phoneNumber: String, simSubscriptionId: Int = -1): CallInitiationResult {
        if (!hasCallPermission(context)) {
            Log.w(TAG, "CALL_PHONE permission missing")
            return CallInitiationResult.MissingPermission
        }

        val cleanedNumber = phoneNumber.trim().replace(Regex("[^0-9+]"), "")
        if (cleanedNumber.isBlank()) {
            return CallInitiationResult.Error("Target phone number is invalid.")
        }
        if (simSubscriptionId != -1 && SimManager.getAvailableSims(context).none { it.subscriptionId == simSubscriptionId }) {
            return CallInitiationResult.Error("Selected SIM is unavailable. No alternate SIM was selected.")
        }

        // Avoid attributing a device-wide call-state transition to this reminder when
        // another call is already active. State remains platform-wide after this check.
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
            val telephony = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            try {
                if (telephony != null && telephony.callState != TelephonyManager.CALL_STATE_IDLE) {
                    return CallInitiationResult.Error("Another call is already active; reminder call was not started.")
                }
            } catch (e: SecurityException) {
                Log.w(TAG, "Call state could not be checked; continuing without call attribution guarantee")
            }
        }

        val uri = Uri.parse("tel:$cleanedNumber")

        return try {
            val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager

            val intent = Intent(Intent.ACTION_CALL, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }

            // Dual SIM handling
            if (simSubscriptionId != -1 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && telecomManager != null) {
                val phoneAccountHandle = getPhoneAccountHandleForSubscription(context, simSubscriptionId)
                if (phoneAccountHandle == null) return CallInitiationResult.Error("Android could not map the selected SIM to a call account. No default SIM fallback was attempted.")
                intent.putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, phoneAccountHandle)
            }

            context.startActivity(intent)
            Log.i(TAG, "Outgoing call request accepted via configured subscription: $simSubscriptionId")
            CallInitiationResult.Success
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException placing call", e)
            CallInitiationResult.MissingPermission
        } catch (e: Exception) {
            Log.e(TAG, "Failed to place call", e)
            CallInitiationResult.Error(e.localizedMessage ?: "Unknown calling error")
        }
    }

    @Suppress("MissingPermission")
    private fun getPhoneAccountHandleForSubscription(context: Context, subscriptionId: Int): PhoneAccountHandle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val telecomManager = context.getSystemService(Context.TELECOM_SERVICE) as? TelecomManager ?: return null
        val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager ?: return null

        try {
            val handles = telecomManager.callCapablePhoneAccounts
            for (handle in handles) {
                val account = telecomManager.getPhoneAccount(handle)
                if (account != null) {
                    // Match handle or subscription ID if accessible
                    if (handle.id.contains(subscriptionId.toString())) {
                        return handle
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error matching phone account handle", e)
        }
        return null
    }
}
