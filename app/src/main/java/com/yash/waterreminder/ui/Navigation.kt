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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
        LaunchedEffect(uiState.settings.recipientNumber) { if (number.isBlank() && uiState.settings.recipientNumber.isNotBlank()) number = uiState.settings.recipientNumber }
        AlertDialog(onDismissRequest = {
            showWizard = false
            context.getSharedPreferences("onboarding", 0).edit().putBoolean("completed", true).apply()
        }, title = { Text("Set up Water Reminder") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Add one recipient and create your first reminder schedule. Calls require permission and local cellular service.")
                OutlinedTextField(number, { number = it }, label = { Text("Recipient phone number") }, singleLine = true)
                Text("TTS preview plays on this device. Android does not provide a standard API to send app audio into a cellular call.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(onClick = {
            viewModel.updateRecipientNumber(number)
            if (savedSchedules.isEmpty()) viewModel.saveSchedule(com.yash.waterreminder.data.ReminderSchedule())
            if (number.isNotBlank()) viewModel.updateEnabled(true)
            viewModel.saveSettings()
            screen = 1
            showWizard = false
            context.getSharedPreferences("onboarding", 0).edit().putBoolean("completed", true).apply()
        }) { Text("Continue to schedule") } }, dismissButton = { TextButton(onClick = {
            showWizard = false
            context.getSharedPreferences("onboarding", 0).edit().putBoolean("completed", true).apply()
        }) { Text("Later") } })
    }
}
