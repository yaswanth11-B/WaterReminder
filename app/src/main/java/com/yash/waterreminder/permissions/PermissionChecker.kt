package com.yash.waterreminder.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.yash.waterreminder.alarm.ReminderScheduler

data class PermissionState(
    val hasNotificationPermission: Boolean,
    val canScheduleExactAlarm: Boolean,
    val hasCallPhonePermission: Boolean,
    val hasSendSmsPermission: Boolean,
    val hasRecordAudioPermission: Boolean,
    val hasReadPhoneStatePermission: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val hasDefaultDialerRole: Boolean = false
) {
    val isFullyConfigured: Boolean
        get() = hasNotificationPermission && canScheduleExactAlarm && hasCallPhonePermission && hasSendSmsPermission && hasReadPhoneStatePermission
}

object PermissionChecker {

    fun checkAllPermissions(context: Context): PermissionState {
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val canExact = ReminderScheduler.canScheduleExactAlarms(context)

        val hasCall = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val hasSms = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

        val hasRecord = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val hasPhoneState = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED

        val ignoresBatteryOptimizations = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) == true
        } else true
        val hasDefaultDialerRole = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = context.getSystemService(android.app.role.RoleManager::class.java)
            roleManager != null && roleManager.isRoleAvailable(android.app.role.RoleManager.ROLE_DIALER) && roleManager.isRoleHeld(android.app.role.RoleManager.ROLE_DIALER)
        } else false

        return PermissionState(
            hasNotificationPermission = hasNotif,
            canScheduleExactAlarm = canExact,
            hasCallPhonePermission = hasCall,
            hasSendSmsPermission = hasSms,
            hasRecordAudioPermission = hasRecord,
            hasReadPhoneStatePermission = hasPhoneState,
            isIgnoringBatteryOptimizations = ignoresBatteryOptimizations,
            hasDefaultDialerRole = hasDefaultDialerRole
        )
    }
}
