package com.yash.waterreminder.calling

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

data class SimInfo(
    val subscriptionId: Int,
    val carrierName: CharSequence,
    val displayName: CharSequence,
    val simSlotIndex: Int
)

object SimManager {

    @Suppress("MissingPermission")
    fun getAvailableSims(context: Context): List<SimInfo> {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_PHONE_STATE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }

        val subscriptionManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            ?: return emptyList()

        return try {
            val list: List<SubscriptionInfo>? = subscriptionManager.activeSubscriptionInfoList
            list?.map { info ->
                SimInfo(
                    subscriptionId = info.subscriptionId,
                    carrierName = info.carrierName ?: "Unknown Carrier",
                    displayName = info.displayName ?: "SIM ${info.simSlotIndex + 1}",
                    simSlotIndex = info.simSlotIndex
                )
            } ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }
}
