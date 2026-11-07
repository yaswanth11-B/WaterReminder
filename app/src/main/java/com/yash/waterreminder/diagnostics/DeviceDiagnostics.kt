package com.yash.waterreminder.diagnostics

import android.content.Context
import android.os.Build
import com.yash.waterreminder.alarm.ReminderScheduler
import com.yash.waterreminder.alarm.AlarmStateStore
import com.yash.waterreminder.calling.SimManager
import com.yash.waterreminder.permissions.PermissionChecker

data class DiagnosticReport(
    val deviceModel: String,
    val androidVersion: String,
    val apiLevel: Int,
    val isExactAlarmGranted: Boolean,
    val availableSimCount: Int,
    val isCallPermissionGranted: Boolean,
    val isSmsPermissionGranted: Boolean,
    val audioUplinkInjectionCapability: String,
    val cellularUplinkRequiresPrivilegedAccess: Boolean,
    val backgroundCallingCapability: String,
    val nextScheduledAlarmMillis: Long?,
    val recentSchedulingEvents: List<String>,
    val isBatteryOptimizationExempt: Boolean
)

object DeviceDiagnostics {

    fun generateReport(context: Context): DiagnosticReport {
        val permissions = PermissionChecker.checkAllPermissions(context)
        val sims = SimManager.getAvailableSims(context)

        val deviceModel = "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})"
        val androidVersion = Build.VERSION.RELEASE ?: "Unknown"
        val apiLevel = Build.VERSION.SDK_INT

        val audioUplinkInfo = "TTS and MediaPlayer preview use local audio output. Android does not expose a supported third-party API to inject app audio into a cellular call uplink. Local speaker playback is not evidence that the remote party heard it."

        val bgCallingInfo = if (apiLevel >= Build.VERSION_CODES.Q) {
            "Exact alarms can wake the app process while it is backgrounded. Calls still depend on platform background activity rules, granted permissions, telephony availability and OEM battery policy. Force-stopping the app prevents normal alarm delivery until the user launches it again."
        } else {
            "Background behavior depends on platform restrictions and telephony permission."
        }

        return DiagnosticReport(
            deviceModel = deviceModel,
            androidVersion = androidVersion,
            apiLevel = apiLevel,
            isExactAlarmGranted = ReminderScheduler.canScheduleExactAlarms(context),
            availableSimCount = sims.size,
            isCallPermissionGranted = permissions.hasCallPhonePermission,
            isSmsPermissionGranted = permissions.hasSendSmsPermission,
            audioUplinkInjectionCapability = audioUplinkInfo,
            cellularUplinkRequiresPrivilegedAccess = true,
            backgroundCallingCapability = bgCallingInfo,
            nextScheduledAlarmMillis = AlarmStateStore.next(context),
            recentSchedulingEvents = AlarmStateStore.recentEvents(context),
            isBatteryOptimizationExempt = permissions.isIgnoringBatteryOptimizations
        )
    }
}
