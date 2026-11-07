package com.yash.waterreminder.calling

import android.telephony.TelephonyManager

/** Small, side-effect-free transition model used to verify call-state interpretation. */
enum class CallState {
    INITIATED, OFFHOOK_OBSERVED, ENDED, UNANSWERED_OR_REJECTED
}

class CallLifecycleStateTracker(
    val logId: Long,
    val scheduledAt: Long,
    val recipientNumber: String,
    var currentState: CallState = CallState.INITIATED,
    var hasObservedOffhook: Boolean = false,
    var smsSent: Boolean = false
) {
    fun onTelephonyStateChanged(telephonyState: Int): CallState {
        when (telephonyState) {
            TelephonyManager.CALL_STATE_OFFHOOK -> {
                hasObservedOffhook = true
                currentState = CallState.OFFHOOK_OBSERVED
            }
            TelephonyManager.CALL_STATE_IDLE -> {
                currentState = if (hasObservedOffhook) CallState.ENDED else CallState.UNANSWERED_OR_REJECTED
            }
        }
        return currentState
    }
}
