package com.yash.waterreminder.alarm

/** One stable identity for the single outstanding reminder alarm. */
object ReminderAlarmIdentity {
    const val REQUEST_CODE = 0
    const val ACTION = "com.yash.waterreminder.TRIGGER_REMINDER"

    data class Token(val requestCode: Int, val action: String, val scheduledAt: Long)

    fun forSlot(scheduledAt: Long) = Token(REQUEST_CODE, ACTION, scheduledAt)
}
