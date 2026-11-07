package com.yash.waterreminder

import android.telephony.TelephonyManager
import com.yash.waterreminder.calling.CallLifecycleStateTracker
import com.yash.waterreminder.calling.CallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallLifecycleTest {

    @Test
    fun testInitialCallTrackerState() {
        val tracker = CallLifecycleStateTracker(
            logId = 101L,
            scheduledAt = System.currentTimeMillis(),
            recipientNumber = "+1234567890"
        )

        assertEquals(CallState.INITIATED, tracker.currentState)
        assertFalse("OFFHOOK has not been observed", tracker.hasObservedOffhook)
        assertFalse("SMS should not be sent initially", tracker.smsSent)
    }

    @Test
    fun testCallStateOffhook_DoesNotProveRecipientAnswered() {
        val tracker = CallLifecycleStateTracker(
            logId = 102L,
            scheduledAt = System.currentTimeMillis(),
            recipientNumber = "+1234567890"
        )

        val nextState = tracker.onTelephonyStateChanged(TelephonyManager.CALL_STATE_OFFHOOK)

        assertTrue("OFFHOOK transition should be recorded", tracker.hasObservedOffhook)
        assertEquals(CallState.OFFHOOK_OBSERVED, nextState)
        assertFalse("SMS must NOT be sent during active call", tracker.smsSent)
    }

    @Test
    fun testCallStateIdle_AfterOffhook_TransitionsToEnded() {
        val tracker = CallLifecycleStateTracker(
            logId = 103L,
            scheduledAt = System.currentTimeMillis(),
            recipientNumber = "+1234567890"
        )

        // OFFHOOK indicates dialing or active call state, not that the recipient answered.
        tracker.onTelephonyStateChanged(TelephonyManager.CALL_STATE_OFFHOOK)
        assertTrue("OFFHOOK state recorded", tracker.hasObservedOffhook)

        // 2. Idle / Call Ended
        val finalState = tracker.onTelephonyStateChanged(TelephonyManager.CALL_STATE_IDLE)

        assertEquals(CallState.ENDED, finalState)
    }

    @Test
    fun testCallStateIdle_WithoutOffhook_TransitionsToUnansweredOrRejected() {
        val tracker = CallLifecycleStateTracker(
            logId = 104L,
            scheduledAt = System.currentTimeMillis(),
            recipientNumber = "+1234567890"
        )

        // Directly IDLE without OFFHOOK
        val finalState = tracker.onTelephonyStateChanged(TelephonyManager.CALL_STATE_IDLE)

        assertFalse("OFFHOOK was never observed", tracker.hasObservedOffhook)
        assertEquals(CallState.UNANSWERED_OR_REJECTED, finalState)
    }

    @Test
    fun testDuplicateSmsPrevention() {
        val tracker = CallLifecycleStateTracker(
            logId = 105L,
            scheduledAt = System.currentTimeMillis(),
            recipientNumber = "+1234567890",
            smsSent = true // Already sent
        )

        tracker.onTelephonyStateChanged(TelephonyManager.CALL_STATE_IDLE)
        assertTrue("SMS remains marked sent, preventing duplicate transmission", tracker.smsSent)
    }
}
