package com.yash.waterreminder.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import com.yash.waterreminder.data.ReminderLog
import com.yash.waterreminder.data.ReminderSettings
import com.yash.waterreminder.alarm.ScheduleCalculator
import com.yash.waterreminder.alarm.MultiScheduleCalculator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val quietHours by viewModel.quietHours.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }
    var clockNow by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(uiState.systemStatus.nextScheduledTimeMillis) {
        while (true) {
            clockNow = System.currentTimeMillis()
            delay(1_000)
        }
    }

    LaunchedEffect(uiState.logs) {
        viewModel.refreshSystemStatus()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshSystemStatus()
    }

    LaunchedEffect(uiState.isSavedSuccess) {
        if (uiState.isSavedSuccess) {
            snackbarHostState.showSnackbar("Settings saved and schedule updated!")
            viewModel.resetSavedSuccessFlag()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WaterDrop,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = "Water Reminder",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Section 1: Active Status Banner Card
            item {
                val multiNext = MultiScheduleCalculator.next(uiState.schedules, clockNow, quietHours = quietHours)?.epochMillis
                val next = multiNext
                val active = uiState.settings.enabled && uiState.schedules.any { it.enabled }
                StatusBannerCard(
                    settings = uiState.settings.copy(enabled = active),
                    systemStatus = uiState.systemStatus.copy(nextScheduledTimeMillis = next),
                    nowMillis = clockNow,
                    scheduleSummary = uiState.schedules.firstOrNull { it.enabled }?.let { schedule -> if (schedule.mode == com.yash.waterreminder.data.ReminderSchedule.MODE_SPECIFIC) "${schedule.name} · specific times" else "${schedule.name} · ${schedule.intervalMinutes} minute interval" } ?: if (uiState.schedules.isEmpty()) "No schedules configured" else "All schedules paused"
                )
            }

            item {
                val upcoming = if (uiState.settings.enabled) MultiScheduleCalculator.upcoming(uiState.schedules.filter { it.enabled }, clockNow, daysAhead = 7, quietHours = quietHours).map { it.epochMillis }.take(4) else emptyList()
                Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Coming up", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        val activeCount = if (uiState.settings.enabled) uiState.schedules.count { it.enabled } else 0
                        Text("$activeCount active of ${uiState.schedules.size} schedules${if (!uiState.settings.enabled && uiState.schedules.any { it.enabled }) " · automation paused" else ""}", style = MaterialTheme.typography.bodySmall)
                        if (upcoming.isEmpty()) Text("No eligible reminders in the next seven days.", style = MaterialTheme.typography.bodyMedium)
                        else upcoming.forEach { slot ->
                            Text(SimpleDateFormat("EEE · h:mm a", Locale.getDefault()).format(Date(slot)), style = MaterialTheme.typography.bodyMedium)
                        }
                        val permissions = uiState.systemStatus.permissionState
                        val selectedSim = if (uiState.settings.simSubscriptionId == -1) "Android default calling SIM" else uiState.availableSims.firstOrNull { it.subscriptionId == uiState.settings.simSubscriptionId }?.let { "${it.displayName} · ${it.carrierName}" } ?: "Selected SIM unavailable"
                        Text("Selected SIM · $selectedSim", style = MaterialTheme.typography.bodySmall)
                        val ready = permissions.canScheduleExactAlarm && permissions.hasCallPhonePermission && permissions.hasReadPhoneStatePermission && permissions.hasNotificationPermission && (!uiState.settings.smsEnabled || permissions.hasSendSmsPermission)
                        Text(
                            "Background readiness · ${if (ready) "Alarm and call permissions ready" else "Check alarm, phone and call permissions"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        if (!permissions.isIgnoringBatteryOptimizations) Text("Battery optimization may still delay delivery on some devices.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            // Section 2: Master Switch & Recipient Setup
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Enable Reminders",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                text = when { !uiState.settings.enabled -> "Automation is paused"; uiState.schedules.none { it.enabled } -> "All schedules are paused"; else -> "${uiState.schedules.count { it.enabled }} schedules active" },
                                    style = MaterialTheme.typography.bodySmall,
                                color = if (uiState.settings.enabled && uiState.schedules.any { it.enabled }) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.settings.enabled,
                                onCheckedChange = { viewModel.updateEnabled(it) }
                            )
                        }

                        OutlinedTextField(
                            value = uiState.settings.recipientNumber,
                            onValueChange = { viewModel.updateRecipientNumber(it) },
                            label = { Text("Recipient Mobile Number") },
                            placeholder = { Text("e.g. +1234567890") },
                            leadingIcon = {
                                Icon(Icons.Default.Phone, contentDescription = null)
                            },
                            trailingIcon = {
                                if (uiState.settings.recipientNumber.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.updateRecipientNumber("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear phone number")
                                    }
                                }
                            },
                            isError = uiState.phoneError != null,
                            supportingText = {
                                if (uiState.phoneError != null) {
                                    Text(
                                        text = uiState.phoneError!!,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    Text("Enter target phone number for automated reminders.")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Section 3: Time Window & Interval Configuration
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Schedule & Timing",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Start Time Button
                            OutlinedButton(
                                onClick = { showStartTimePicker = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text("Start Time", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        formatTime(uiState.settings.startHour, uiState.settings.startMinute),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }

                            // End Time Button
                            OutlinedButton(
                                onClick = { showEndTimePicker = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Default.AccessTime,
                                    contentDescription = null,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                                Column(horizontalAlignment = Alignment.Start) {
                                    Text("End Time", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        formatTime(uiState.settings.endHour, uiState.settings.endMinute),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Text(
                            text = "Reminder Interval",
                            style = MaterialTheme.typography.labelLarge
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(30, 60, 90, 120).forEach { interval ->
                                FilterChip(
                                    selected = uiState.settings.intervalMinutes == interval,
                                    onClick = { viewModel.updateInterval(interval) },
                                    label = { Text("$interval min") },
                                    leadingIcon = if (uiState.settings.intervalMinutes == interval) {
                                        { Icon(Icons.Default.CheckCircle, contentDescription = null) }
                                    } else null
                                )
                            }
                        }
                    }
                }
            }

            item {
                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column { Text("Quiet hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); Text(if (quietHours.enabled) "Calls and reminders pause during the saved quiet period" else "Quiet hours are off", style = MaterialTheme.typography.bodySmall) }
                            Switch(quietHours.enabled, { viewModel.saveQuietHours(quietHours.copy(enabled = it)) })
                        }
                        Text("${formatTime(quietHours.startHour, quietHours.startMinute)}–${formatTime(quietHours.endHour, quietHours.endMinute)} · Holiday mode ${if (quietHours.holidayEnabled) "on${if (quietHours.holidayName.isNotBlank()) " · ${quietHours.holidayName}" else ""}" else "off"}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            // Section 4: Voice & SMS Settings
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Communication Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )

                        Text("Voice Preview Mode", style = MaterialTheme.typography.labelLarge)
                        Text("TTS and recordings play locally for preview; they are not transmitted through the cellular call.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        val voiceModes = listOf("RECORDED" to "Recorded Voice", "TTS" to "TTS", "BOTH" to "Both")
                        val currentModeIndex = voiceModes.indexOfFirst { it.first == uiState.settings.voiceMode }.coerceAtLeast(0)

                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            voiceModes.forEachIndexed { index, pair ->
                                SegmentedButton(
                                    selected = currentModeIndex == index,
                                    onClick = { viewModel.updateVoiceMode(pair.first) },
                                    shape = SegmentedButtonDefaults.itemShape(index = index, count = voiceModes.size)
                                ) {
                                    Text(pair.second, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Sms,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 8.dp)
                                )
                                Column {
                                    Text("Send SMS After Call", style = MaterialTheme.typography.bodyMedium)
                                    Text("Include unanswered calls", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Switch(
                                checked = uiState.settings.smsEnabled,
                                onCheckedChange = { viewModel.updateSmsEnabled(it) }
                            )
                        }
                    }
                }
            }

            // Section 5: Save Settings Button
            item {
                Button(
                    onClick = { viewModel.saveSettings() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp)
                    )
                    Text("Save Settings", style = MaterialTheme.typography.titleMedium)
                }
            }

            // Section 6: System & Permission Indicators
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 8.dp)
                            )
                            Text(
                                text = "Permission & Scheduling Indicators",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // Notification Permission Indicator
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Notifications Permission", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Required for reminder alerts", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            if (uiState.systemStatus.permissionState.hasNotificationPermission) {
                                Text(
                                    "GRANTED",
                                    color = Color(0xFF2E7D32),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            } else {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("Grant")
                                }
                            }
                        }

                        // Exact Alarm Permission Indicator
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Exact Alarm Scheduling", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Required for exact hourly triggers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }

                            if (uiState.systemStatus.permissionState.canScheduleExactAlarm) {
                                Text(
                                    "GRANTED",
                                    color = Color(0xFF2E7D32),
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            } else {
                                Button(
                                    onClick = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                                                data = Uri.parse("package:${context.packageName}")
                                            }
                                            context.startActivity(intent)
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                ) {
                                    Text("Grant")
                                }
                            }
                        }
                        Text(
                            text = "Calls ${permissionLabel(uiState.systemStatus.permissionState.hasCallPhonePermission)}   ·   Phone state ${permissionLabel(uiState.systemStatus.permissionState.hasReadPhoneStatePermission)}   ·   SMS ${permissionLabel(uiState.systemStatus.permissionState.hasSendSmsPermission)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Section 7: Reminder History Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Reminder History",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    if (uiState.logs.isNotEmpty()) {
                        IconButton(onClick = { viewModel.clearLogs() }) {
                            Icon(Icons.Default.Delete, contentDescription = "Clear History")
                        }
                    }
                }
            }

            // Section 8: Reminder Logs List
            if (uiState.logs.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "No reminder history yet",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "Logs will appear here once automated reminders fire.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.logs, key = { it.id }) { log ->
                    LogCard(log = log)
                }
            }
        }
    }

    // Time Pickers
    if (showStartTimePicker) {
        TimePickerModalDialog(
            initialHour = uiState.settings.startHour,
            initialMinute = uiState.settings.startMinute,
            onDismiss = { showStartTimePicker = false },
            onTimeSelected = { h, m ->
                showStartTimePicker = false
                viewModel.updateTimeWindow(
                    startHour = h,
                    startMinute = m,
                    endHour = uiState.settings.endHour,
                    endMinute = uiState.settings.endMinute
                )
            }
        )
    }

    if (showEndTimePicker) {
        TimePickerModalDialog(
            initialHour = uiState.settings.endHour,
            initialMinute = uiState.settings.endMinute,
            onDismiss = { showEndTimePicker = false },
            onTimeSelected = { h, m ->
                showEndTimePicker = false
                viewModel.updateTimeWindow(
                    startHour = uiState.settings.startHour,
                    startMinute = uiState.settings.startMinute,
                    endHour = h,
                    endMinute = m
                )
            }
        )
    }

}

@Composable
fun StatusBannerCard(settings: ReminderSettings, systemStatus: DetailedSystemStatus, nowMillis: Long = System.currentTimeMillis(), scheduleSummary: String? = null) {
    val isScheduled = settings.enabled && systemStatus.nextScheduledTimeMillis != null
    val backgroundColor = if (isScheduled) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = backgroundColor)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (isScheduled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                    )
                    .padding(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.WaterDrop,
                    contentDescription = null,
                    tint = Color.White
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(
                    text = when {
                        isScheduled -> "Reminders active"
                        settings.enabled -> "Enabled · no eligible reminder time"
                        else -> "Reminders paused"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(scheduleSummary ?: "Window: ${formatTime(settings.startHour, settings.startMinute)} – ${formatTime(settings.endHour, settings.endMinute)} (${settings.intervalMinutes}m interval)", style = MaterialTheme.typography.bodySmall)

                if (settings.enabled) {
                    if (systemStatus.nextScheduledTimeMillis != null) {
                        Text(
                            text = formatTimeOfDay(systemStatus.nextScheduledTimeMillis),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text("Next reminder · ${countdownText(systemStatus.nextScheduledTimeMillis - nowMillis)}", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(
                            text = "Status: ${systemStatus.schedulingStatusText}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LogCard(log: ReminderLog) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = formatTimestamp(log.scheduledAt),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    StatusChip(text = "Call · ${displayCallState(log.callStatus)}", isSuccess = false)
                    StatusChip(text = "SMS · ${displaySmsState(log.smsStatus)}", isSuccess = log.smsStatus == "DELIVERED")
                }
            }

            Text(
                "Call attempts: ${log.attemptCount} · Schedule IDs: ${log.contributingScheduleIds.ifBlank { "unknown" }} · Zone: ${log.timeZoneId.ifBlank { "not recorded" }}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (log.details.isNotEmpty()) {
                Text(
                    text = log.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun StatusChip(text: String, isSuccess: Boolean) {
    Surface(
        color = if (isSuccess) Color(0xFFE8F5E9) else Color(0xFFFFF3E0),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (isSuccess) Color(0xFF2E7D32) else Color(0xFFE65100),
            fontWeight = FontWeight.Bold
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimePickerModalDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onTimeSelected: (hour: Int, minute: Int) -> Unit
) {
    val timePickerState = rememberTimePickerState(
        initialHour = initialHour,
        initialMinute = initialMinute,
        is24Hour = false
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(onClick = { onTimeSelected(timePickerState.hour, timePickerState.minute) }) {
                Text("OK")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        text = {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
                TimePicker(state = timePickerState)
            }
        }
    )
}

fun formatTime(hour: Int, minute: Int): String {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, minute)
    }
    val sdf = SimpleDateFormat("h:mm a", Locale.getDefault())
    return sdf.format(cal.time)
}

fun formatTimestamp(timestamp: Long): String {
    val sdf = SimpleDateFormat("MMM dd, yyyy - h:mm a", Locale.getDefault())
    return sdf.format(Date(timestamp))
}

private fun formatTimeOfDay(timestamp: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(timestamp))

private fun countdownText(millis: Long): String {
    val seconds = (millis / 1_000).coerceAtLeast(0)
    val hours = seconds / 3_600
    val minutes = seconds % 3_600 / 60
    val remainingSeconds = seconds % 60
    return if (hours > 0) String.format(Locale.getDefault(), "%dh %02dm", hours, minutes)
    else String.format(Locale.getDefault(), "%dm %02ds", minutes, remainingSeconds)
}

private fun permissionLabel(granted: Boolean) = if (granted) "ready" else "needed"

private fun displayCallState(status: String): String = when (status) {
    "CALL_INITIATION_PENDING" -> "pending"
    "CALL_REQUEST_DISPATCHED" -> "request dispatched · connection unknown"
    "OFFHOOK_OBSERVED_DIALING_OR_ACTIVE" -> "dialing/active observed"
    "OFFHOOK_THEN_IDLE_ANSWER_UNVERIFIED" -> "ended · answer unknown"
    "RINGING_THEN_IDLE_ANSWER_UNKNOWN" -> "ended · answer unknown"
    "SKIPPED_DND" -> "skipped · quiet hours"
    "PROCESS_INTERRUPTED_OUTCOME_UNVERIFIED" -> "outcome unknown"
    else -> status.lowercase().replace('_', ' ')
}

private fun displaySmsState(status: String): String = when (status) {
    "WAITING_FOR_CALL_END" -> "waiting for call end"
    "SUBMITTING" -> "submitting"
    "SUBMITTED" -> "submitted"
    "DELIVERED" -> "delivered"
    "SKIPPED_DND" -> "skipped · quiet hours"
    "NOT_SENT_CALL_END_UNVERIFIED" -> "not sent · outcome unknown"
    else -> status.lowercase().replace('_', ' ')
}
