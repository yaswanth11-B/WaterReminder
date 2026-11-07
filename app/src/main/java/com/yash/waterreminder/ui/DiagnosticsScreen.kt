package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun DiagnosticsScreen(viewModel: MainViewModel, uiState: MainUiState) {
    val report = uiState.diagnosticReport
    val ttsStatus by viewModel.ttsStatus.collectAsState()
    val clipboard = LocalClipboardManager.current
    var confirmClear by remember { mutableStateOf(false) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Device Diagnostics & Platform Compatibility",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Button(onClick = { viewModel.refreshSystemStatus() }, modifier = Modifier.fillMaxWidth()) {
            Text("Run safe diagnostics · no calls or SMS")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val reportText = buildString {
                    appendLine("Water Reminder diagnostics")
                    val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "unknown"
                    appendLine("App version: $version")
                    appendLine("Device: ${report?.deviceModel ?: "unknown"}; Android ${report?.androidVersion ?: "unknown"} (${report?.apiLevel ?: -1})")
                    appendLine("Exact alarms: ${report?.isExactAlarmGranted}; notifications: ${uiState.systemStatus.permissionState.hasNotificationPermission}; call: ${uiState.systemStatus.permissionState.hasCallPhonePermission}; SMS: ${uiState.systemStatus.permissionState.hasSendSmsPermission}")
                    appendLine("Battery optimization exempt: ${report?.isBatteryOptimizationExempt}; SIMs: ${report?.availableSimCount}; selected SIM: ${if (uiState.settings.simSubscriptionId == -1) "Android default" else uiState.settings.simSubscriptionId}")
                    appendLine("Scheduler: ${uiState.systemStatus.schedulingStatusText}; next alarm: ${report?.nextScheduledAlarmMillis}")
                    appendLine("Last execution: ${uiState.logs.firstOrNull()?.executedAt ?: "none"}; call: ${uiState.logs.firstOrNull()?.callStatus ?: "none"}; SMS: ${uiState.logs.firstOrNull()?.smsStatus ?: "none"}")
                    appendLine("Recent scheduler events: ${report?.recentSchedulingEvents.orEmpty().take(8).joinToString(" | ")}")
                }
                clipboard.setText(AnnotatedString(reportText))
            }) { Text("Copy report") }
            OutlinedButton(onClick = { confirmClear = true }) { Text("Clear diagnostics events") }
        }

        // Device Info Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Target Device Specifications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
                }

                Text("Device Model: ${report?.deviceModel ?: "Loading device information"}", style = MaterialTheme.typography.bodyMedium)
                val appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "Unknown"
                Text("Application version: $appVersion", style = MaterialTheme.typography.bodyMedium)
                Text("Android Version: ${report?.androidVersion ?: "Loading"} (API Level ${report?.apiLevel?.toString() ?: "Loading"})", style = MaterialTheme.typography.bodyMedium)
                Text("Exact Alarm Ready: ${if (report?.isExactAlarmGranted == true) "YES" else "NO"}", style = MaterialTheme.typography.bodyMedium)
                Text("Active SIMs Detected: ${report?.availableSimCount ?: 0}", style = MaterialTheme.typography.bodyMedium)
                Text("Selected SIM: ${if (uiState.settings.simSubscriptionId == -1) "Android default" else uiState.availableSims.firstOrNull { it.subscriptionId == uiState.settings.simSubscriptionId }?.displayName ?: "Unavailable (no fallback)"}", style = MaterialTheme.typography.bodyMedium)
                Text("CALL_PHONE: ${uiState.systemStatus.permissionState.hasCallPhonePermission} · SEND_SMS: ${uiState.systemStatus.permissionState.hasSendSmsPermission} · READ_PHONE_STATE: ${uiState.systemStatus.permissionState.hasReadPhoneStatePermission} · Notifications: ${uiState.systemStatus.permissionState.hasNotificationPermission}", style = MaterialTheme.typography.bodySmall)
                Text("Next alarm: ${report?.nextScheduledAlarmMillis?.let(::formatTimestamp) ?: "Not registered"}", style = MaterialTheme.typography.bodyMedium)
                Text("Battery optimization exemption: ${if (report?.isBatteryOptimizationExempt == true) "enabled" else "not enabled (OEM may defer work)"}", style = MaterialTheme.typography.bodyMedium)
                Text("Reminder alarm identity: ${if (report?.nextScheduledAlarmMillis != null) "registered" else "not registered"}", style = MaterialTheme.typography.bodyMedium)
                Text("Last execution: ${uiState.logs.firstOrNull()?.executedAt?.let(::formatTimestamp) ?: "None"} · ${uiState.logs.firstOrNull()?.callStatus ?: "No call result"}", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("TTS readiness", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(if (ttsStatus.ready) "Ready · ${ttsStatus.engineName}" else ttsStatus.engineName, style = MaterialTheme.typography.bodyMedium)
                if (ttsStatus.error != null) Text(ttsStatus.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        val lastDelivered = uiState.logs.firstOrNull { it.smsStatus == "DELIVERED" }
        val lastFailed = uiState.logs.firstOrNull { it.callStatus.contains("FAIL") || it.smsStatus.contains("FAIL") || it.callStatus.contains("PERMISSION") || it.callStatus.contains("UNVERIFIED") || it.smsStatus.contains("UNVERIFIED") }
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recent reminder outcomes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("Last SMS delivery confirmed: ${lastDelivered?.smsDeliveredAt?.let(::formatTimestamp) ?: "No delivery confirmation recorded"}", style = MaterialTheme.typography.bodySmall)
                Text("Latest recorded failure: ${lastFailed?.let { "${formatTimestamp(it.scheduledAt)} · ${it.callStatus} / ${it.smsStatus}" } ?: "No failure recorded"}", style = MaterialTheme.typography.bodySmall)
            }
        }

        // Cellular Audio Uplink Analysis Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Analytics, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Cellular Call Audio Uplink Analysis", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
                }

                Text(
                    text = report?.audioUplinkInjectionCapability ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(
                    text = "Local audio playback is not routed to the remote caller.",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        // Background Activity Launch & Android 16 Capabilities
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Background execution", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
                }

                Text(
                    text = report?.backgroundCallingCapability ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Recent scheduling and recovery events", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                val events = report?.recentSchedulingEvents.orEmpty()
                if (events.isEmpty()) Text("No scheduling events recorded yet.", style = MaterialTheme.typography.bodySmall)
                else events.take(10).forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                Text("Android force-stop prevents normal alarms until the app is opened again. Swipe-away and system process death are different and are handled through AlarmManager recovery.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    if (confirmClear) AlertDialog(onDismissRequest = { confirmClear = false }, title = { Text("Clear diagnostics events?") }, text = { Text("This removes nonessential scheduler event logs only. Reminder history and settings remain.") }, confirmButton = { TextButton(onClick = { com.yash.waterreminder.alarm.AlarmStateStore.clearEvents(context); confirmClear = false; viewModel.refreshSystemStatus() }) { Text("Clear") } }, dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } })
}
