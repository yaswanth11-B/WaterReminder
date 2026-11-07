package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

private data class MainNavItem(val screen: Int, val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

@Composable
fun MainAppNavigation(viewModel: MainViewModel) {
    val uiState by viewModel.uiState.collectAsState()
    val savedSchedules by viewModel.schedules.collectAsState()
    var screen by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    var showWizard by rememberSaveable { mutableStateOf(!context.getSharedPreferences("onboarding", 0).getBoolean("completed", false)) }
    val snackbarHost = remember { SnackbarHostState() }
    val items = listOf(
        MainNavItem(0, "Home", Icons.Default.Home),
        MainNavItem(1, "Schedule", Icons.Default.Schedule),
        MainNavItem(2, "Voice", Icons.Default.Mic),
        MainNavItem(3, "History", Icons.Default.History),
        MainNavItem(8, "Settings", Icons.Default.Settings)
    )
    LaunchedEffect(uiState.isSavedSuccess) {
        if (uiState.isSavedSuccess) {
            snackbarHost.showSnackbar("Settings saved and schedule updated")
            viewModel.resetSavedSuccessFlag()
        }
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar {
                items.forEach { item ->
                    NavigationBarItem(
                        selected = screen == item.screen,
                        onClick = { screen = item.screen },
                        icon = { Icon(item.icon, contentDescription = item.title) },
                        label = { Text(item.title) }
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHost) }
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            when (screen) {
                0 -> DashboardScreen(viewModel)
                1 -> ScheduleConfigScreen(viewModel, uiState)
                2 -> VoiceConfigScreen(viewModel, uiState)
                3 -> HistoryScreen(viewModel, uiState)
                4 -> SimConfigScreen(viewModel, uiState)
                5 -> PermissionScreen(viewModel, uiState)
                6 -> DiagnosticsScreen(viewModel, uiState)
                else -> SettingsScreen(
                    viewModel,
                    uiState,
                    onOpenSimAndSms = { screen = 4 },
                    onOpenPermissions = { screen = 5 },
                    onOpenDiagnostics = { screen = 6 }
                )
            }
        }
    }
    if (showWizard) {
        var number by rememberSaveable { mutableStateOf(uiState.settings.recipientNumber) }
        var wizardStep by rememberSaveable { mutableIntStateOf(0) }
        LaunchedEffect(uiState.settings.recipientNumber) { if (number.isBlank() && uiState.settings.recipientNumber.isNotBlank()) number = uiState.settings.recipientNumber }
        AlertDialog(onDismissRequest = {
            showWizard = false
        }, title = { Text(listOf("Recipient", "SIM", "Permissions", "Schedule and safe test", "Ready")[wizardStep]) }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (wizardStep) {
                    0 -> {
                        Text("Enter the single recipient used for reminder calls and SMS.")
                        OutlinedTextField(number, { number = it }, label = { Text("Recipient phone number") }, singleLine = true)
                    }
                    1 -> {
                        Text("Select a SIM, or follow Android's default calling SIM. A selected unavailable SIM will not silently fall back.")
                        FilterChip(uiState.settings.simSubscriptionId == -1, { viewModel.updateSimSubscriptionId(-1) }, label = { Text("Android default SIM") })
                        uiState.availableSims.forEach { sim ->
                            FilterChip(uiState.settings.simSubscriptionId == sim.subscriptionId, { viewModel.updateSimSubscriptionId(sim.subscriptionId) }, label = { Text("${sim.displayName} · ${sim.carrierName}") })
                        }
                        if (uiState.availableSims.isEmpty()) Text("No SIM is currently available; you can configure this later in SIM settings.")
                    }
                    2 -> {
                        val p = uiState.systemStatus.permissionState
                        Text("Review permissions in the Permissions screen. Calls: ${p.hasCallPhonePermission}; call state: ${p.hasReadPhoneStatePermission}; SMS: ${p.hasSendSmsPermission}; notifications: ${p.hasNotificationPermission}; exact alarms: ${p.canScheduleExactAlarm}.")
                        Text("Battery optimization and Android force-stop can delay or prevent background work. The app cannot guarantee delivery.", style = MaterialTheme.typography.bodySmall)
                    }
                    3 -> {
                        Text("A starter schedule will be added if none exists. You can review days, times and intervals on the Schedules screen before enabling automation.")
                        Button(onClick = { viewModel.testTtsSpeech() }) { Text("Safe local voice preview") }
                        Text("Preview plays only on this device. Public Android APIs do not allow injecting TTS or recording audio into a normal cellular call.", style = MaterialTheme.typography.bodySmall)
                    }
                    else -> Text("Setup is saved. Enable reminders only after checking the recipient, SIM, schedule and required Android permissions. No test call or SMS will be sent.")
                }
            }
        }, confirmButton = { TextButton(onClick = {
            when (wizardStep) {
                0 -> if (number.isNotBlank()) { viewModel.updateRecipientNumber(number); if (viewModel.saveSettings()) wizardStep = 1 }
                1 -> { viewModel.saveSettings(); wizardStep = 2 }
                2 -> { screen = 5; wizardStep = 3 }
                3 -> { if (savedSchedules.isEmpty()) viewModel.saveSchedule(com.yash.waterreminder.data.ReminderSchedule()); screen = 1; wizardStep = 4 }
                else -> { showWizard = false; context.getSharedPreferences("onboarding", 0).edit().putBoolean("completed", true).apply() }
            }
        }) { Text(if (wizardStep == 4) "Finish" else "Continue") } }, dismissButton = { TextButton(onClick = {
            if (wizardStep > 0) wizardStep-- else showWizard = false
        }) { Text(if (wizardStep > 0) "Back" else "Later") } })
    }
}
