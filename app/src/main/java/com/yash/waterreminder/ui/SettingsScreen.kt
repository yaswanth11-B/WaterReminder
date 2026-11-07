package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import android.widget.Toast
import kotlinx.coroutines.launch
import com.yash.waterreminder.data.QuietHoursSettings
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.Alignment

private data class QuietDayOverride(val day: Int, val startHour: Int = 22, val startMinute: Int = 0, val endHour: Int = 7, val endMinute: Int = 0, val enabled: Boolean = false, val fullDay: Boolean = false)

private fun parseQuietDayOverrides(raw: String): List<QuietDayOverride> = (1..7).map { day ->
    val parts = raw.lineSequence().map { it.split(',') }.firstOrNull { it.size in 6..7 && it[0].toIntOrNull() == day }
    if (parts == null) QuietDayOverride(day) else QuietDayOverride(
        day, parts[1].toIntOrNull() ?: 22, parts[2].toIntOrNull() ?: 0,
        parts[3].toIntOrNull() ?: 7, parts[4].toIntOrNull() ?: 0,
        parts[5].toBooleanStrictOrNull() ?: false, parts.getOrNull(6)?.toBooleanStrictOrNull() ?: false
    )
}

@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    uiState: MainUiState,
    onOpenSimAndSms: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    val quiet by viewModel.quietHours.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var showQuietStart by remember { mutableStateOf(false) }
    var showQuietEnd by remember { mutableStateOf(false) }
    var holidayStart by remember(quiet.holidayStartDate) { mutableStateOf(quiet.holidayStartDate) }
    var holidayEnd by remember(quiet.holidayEndDate) { mutableStateOf(quiet.holidayEndDate) }
    var holidayName by remember(quiet.holidayName) { mutableStateOf(quiet.holidayName) }
    var weekdayOverrides by remember(quiet.weekdayOverrides) { mutableStateOf(parseQuietDayOverrides(quiet.weekdayOverrides)) }
    var weekdayPicker by remember { mutableStateOf<Pair<Int, Boolean>?>(null) }
    fun persistWeekdayOverrides(updated: List<QuietDayOverride>) {
        weekdayOverrides = updated
        val encoded = updated.filter { it.enabled }.joinToString("\n") { "${it.day},${it.startHour},${it.startMinute},${it.endHour},${it.endMinute},true,${it.fullDay}" }
        viewModel.saveQuietHours(quiet.copy(weekdayOverrides = encoded))
    }
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { Toast.makeText(context, if (viewModel.writeBackup(uri)) "Backup saved" else "Backup could not be written", Toast.LENGTH_LONG).show() }
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> restoreUri = uri }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Card(modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Appearance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Choose how Water Reminder looks on this device.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("SYSTEM" to "System", "LIGHT" to "Light", "DARK" to "Dark").forEach { (value, label) ->
                        FilterChip(selected = uiState.settings.themeMode == value, onClick = { viewModel.updateThemeMode(value) }, label = { Text(label) })
                    }
                }
            }
        }
        Card(modifier = Modifier.fillMaxWidth(), shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Quiet hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Daily quiet period"); Switch(quiet.enabled, { viewModel.saveQuietHours(quiet.copy(enabled = it)) }) }
                Text("Default ${quiet.startHour.toString().padStart(2,'0')}:${quiet.startMinute.toString().padStart(2,'0')}–${quiet.endHour.toString().padStart(2,'0')}:${quiet.endMinute.toString().padStart(2,'0')} · overnight supported", style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { showQuietStart = true }) { Text("Set start") }
                    Button(onClick = { showQuietEnd = true }) { Text("Set end") }
                }
                Text("Weekday overrides", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                weekdayOverrides.forEachIndexed { index, day ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[index])
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Override")
                                Switch(day.enabled, { enabled -> persistWeekdayOverrides(weekdayOverrides.mapIndexed { i, item -> if (i == index) item.copy(enabled = enabled) else item }) })
                            }
                        }
                        if (day.enabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = { weekdayPicker = day.day to true }, enabled = !day.fullDay) { Text("${day.startHour.toString().padStart(2,'0')}:${day.startMinute.toString().padStart(2,'0')}") }
                                Text("to")
                                OutlinedButton(onClick = { weekdayPicker = day.day to false }, enabled = !day.fullDay) { Text("${day.endHour.toString().padStart(2,'0')}:${day.endMinute.toString().padStart(2,'0')}") }
                                Row(verticalAlignment = Alignment.CenterVertically) { Text("All day"); Switch(day.fullDay, { full -> persistWeekdayOverrides(weekdayOverrides.mapIndexed { i, item -> if (i == index) item.copy(fullDay = full) else item }) }) }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Holiday mode"); Switch(quiet.holidayEnabled, { viewModel.saveQuietHours(quiet.copy(holidayEnabled = it)) }) }
                OutlinedTextField(holidayName, { holidayName = it; viewModel.saveQuietHours(quiet.copy(holidayName = it)) }, label = { Text("Holiday name (optional)") }, singleLine = true)
                OutlinedTextField(holidayStart, { holidayStart = it; viewModel.saveQuietHours(quiet.copy(holidayStartDate = it)) }, label = { Text("Start date · YYYY-MM-DD") }, singleLine = true)
                OutlinedTextField(holidayEnd, { holidayEnd = it; viewModel.saveQuietHours(quiet.copy(holidayEndDate = it)) }, label = { Text("End date · YYYY-MM-DD") }, singleLine = true)
                Text("Schedules resume after the holiday. Skipped reminders are never replayed.", style = MaterialTheme.typography.bodySmall)
            }
        }
        SettingsLinkCard("SIM & SMS", "Recipient SIM selection and post-call message", onOpenSimAndSms)
        SettingsLinkCard("Permissions & background", "Calling, SMS, exact alarms, notifications and battery settings", onOpenPermissions)
        SettingsLinkCard("Diagnostics", "Scheduling and device readiness information", onOpenDiagnostics)
        Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Local backup", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Exports recipient and preferences, schedules, quiet hours, and holiday settings. Reminder history is not included.", style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { createBackup.launch("water-reminder-backup.json") }) { Text("Create backup") }
                Button(onClick = { openBackup.launch(arrayOf("application/json", "text/*")) }) { Text("Restore") }
            }
        } }
        Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Water Reminder", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Offline-first reminders. Settings and history are stored on this device.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    restoreUri?.let { uri -> AlertDialog(onDismissRequest = { restoreUri = null }, title = { Text("Replace current settings?") }, text = { Text("The selected backup will replace recipient, schedules, quiet hours and preferences. Existing history will be kept.") }, confirmButton = { TextButton(onClick = { restoreUri = null; scope.launch { Toast.makeText(context, if (viewModel.restoreBackup(uri)) "Backup restored" else "Backup invalid; current data was kept", Toast.LENGTH_LONG).show() } }) { Text("Restore") } }, dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } }) }
    if (showQuietStart) TimePickerModalDialog(quiet.startHour, quiet.startMinute, { showQuietStart = false }) { hour, minute -> showQuietStart = false; viewModel.saveQuietHours(quiet.copy(startHour = hour, startMinute = minute)) }
    if (showQuietEnd) TimePickerModalDialog(quiet.endHour, quiet.endMinute, { showQuietEnd = false }) { hour, minute -> showQuietEnd = false; viewModel.saveQuietHours(quiet.copy(endHour = hour, endMinute = minute)) }
    weekdayPicker?.let { (dayNumber, isStart) ->
        val day = weekdayOverrides[dayNumber - 1]
        val initialHour = if (isStart) day.startHour else day.endHour
        val initialMinute = if (isStart) day.startMinute else day.endMinute
        TimePickerModalDialog(initialHour, initialMinute, { weekdayPicker = null }) { hour, minute ->
            persistWeekdayOverrides(weekdayOverrides.map { item ->
                if (item.day != dayNumber) item else if (isStart) item.copy(startHour = hour, startMinute = minute) else item.copy(endHour = hour, endMinute = minute)
            })
            weekdayPicker = null
        }
    }
}

@Composable
private fun SettingsLinkCard(title: String, subtitle: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Text(title, style = MaterialTheme.typography.labelLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}
