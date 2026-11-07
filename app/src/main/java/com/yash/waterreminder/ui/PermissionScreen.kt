package com.yash.waterreminder.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun PermissionScreen(viewModel: MainViewModel, uiState: MainUiState) {
    val context = LocalContext.current

    val callPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> viewModel.refreshSystemStatus() }

    val smsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> viewModel.refreshSystemStatus() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> viewModel.refreshSystemStatus() }

    val recordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> viewModel.refreshSystemStatus() }

    val phoneStatePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> viewModel.refreshSystemStatus() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "System Permissions Management",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        val state = uiState.systemStatus.permissionState

        // Permission Items
        PermissionCard(
            title = "Notifications Permission",
            description = "Required to post reminder alerts and execution status banners.",
            icon = Icons.Default.Notifications,
            isGranted = state.hasNotificationPermission,
            onGrantClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        )

        PermissionCard(
            title = "Exact Alarm Scheduling",
            description = "Required for exact hourly reminder triggers using AlarmManager.",
            icon = Icons.Default.AccessTime,
            isGranted = state.canScheduleExactAlarm,
            onGrantClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                    }
                    context.startActivity(intent)
                }
            }
        )

        PermissionCard(
            title = "Outgoing SIM Calling",
            description = "Required to place direct outgoing cellular calls to recipient.",
            icon = Icons.Default.Phone,
            isGranted = state.hasCallPhonePermission,
            onGrantClick = { callPermissionLauncher.launch(Manifest.permission.CALL_PHONE) }
        )

        PermissionCard(
            title = "Send SMS Permission",
            description = "Required to send automated post-call SMS messages.",
            icon = Icons.Default.Sms,
            isGranted = state.hasSendSmsPermission,
            onGrantClick = { smsPermissionLauncher.launch(Manifest.permission.SEND_SMS) }
        )

        PermissionCard(
            title = "Audio Recording Permission",
            description = "Required for recording custom voice messages.",
            icon = Icons.Default.Mic,
            isGranted = state.hasRecordAudioPermission,
            onGrantClick = { recordPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) }
        )

        PermissionCard(
            title = "Read Phone State & SIM Info",
            description = "Required to detect carrier SIM slots on dual-SIM devices.",
            icon = Icons.Default.SimCard,
            isGranted = state.hasReadPhoneStatePermission,
            onGrantClick = { phoneStatePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE) }
        )

        PermissionCard(
            title = "Battery optimization",
            description = if (state.isIgnoringBatteryOptimizations) "Exempt from standard battery optimization. Some OEM background controls may still apply." else "Not exempt. Battery management may defer reminder delivery; exemption is optional and cannot override force-stop.",
            icon = Icons.Default.Security,
            isGranted = state.isIgnoringBatteryOptimizations,
            actionText = "Open settings",
            onGrantClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }
        )
        PermissionCard(
            title = "Default Phone application",
            description = if (state.hasDefaultDialerRole) "Android currently lists this app as the default dialer. This role does not allow cellular call audio injection." else "This app uses Android's outgoing-call intent and does not require the dialer role. Manage the preferred Phone app in Android settings if needed; the role does not enable TTS audio transmission.",
            icon = Icons.Default.Phone,
            isGranted = state.hasDefaultDialerRole,
            actionText = "Default apps",
            alwaysShowAction = true,
            onGrantClick = {
                runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            }
        )
    }
}

@Composable
fun PermissionCard(
    title: String,
    description: String,
    icon: ImageVector,
    isGranted: Boolean,
    onGrantClick: () -> Unit,
    actionText: String = "Grant",
    alwaysShowAction: Boolean = false
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (isGranted && !alwaysShowAction) {
                Text(
                    "GRANTED",
                    color = Color(0xFF2E7D32),
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(start = 8.dp)
                )
            } else {
                Button(
                    onClick = onGrantClick,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.padding(start = 8.dp)
                ) {
                    Text(actionText)
                }
            }
        }
    }
}
