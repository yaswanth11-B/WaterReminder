package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yash.waterreminder.alarm.ScheduleCalculator
import com.yash.waterreminder.alarm.MultiScheduleCalculator
import com.yash.waterreminder.data.ReminderSchedule
import androidx.compose.runtime.collectAsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleConfigScreen(viewModel: MainViewModel, uiState: MainUiState) {
    val schedules by viewModel.schedules.collectAsState()
    val quietHours by viewModel.quietHours.collectAsState()
    var addDialog by remember { mutableStateOf(false) }
    var deleteSchedule by remember { mutableStateOf<ReminderSchedule?>(null) }
    var editingSchedule by remember { mutableStateOf<ReminderSchedule?>(null) }
    var showStartTimePicker by remember { mutableStateOf(false) }
    var showEndTimePicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Schedule Management & Recipient",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Your schedules · ${schedules.count { it.enabled }} enabled", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                schedules.forEach { schedule ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(schedule.name, fontWeight = FontWeight.SemiBold)
                            Text(if (schedule.mode == ReminderSchedule.MODE_SPECIFIC) "Specific times · ${schedule.specificTimes}" else "${if (schedule.mode == ReminderSchedule.MODE_FIXED_INTERVAL) "Fixed hourly" else "Every ${schedule.intervalMinutes} min"} · ${formatTime(schedule.startHour, schedule.startMinute)}–${formatTime(schedule.endHour, schedule.endMinute)}", style = MaterialTheme.typography.bodySmall)
                            Text("${(1..7).filter { schedule.daysOfWeekMask and (1 shl (it - 1)) != 0 }.joinToString(" ") { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it - 1] }} · Next ${MultiScheduleCalculator.next(listOf(schedule), System.currentTimeMillis(), quietHours = quietHours)?.epochMillis?.let { SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(it)) } ?: "none"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = schedule.enabled, onCheckedChange = { viewModel.toggleSchedule(schedule, it) })
                        IconButton(onClick = { editingSchedule = schedule; addDialog = true }) { Icon(Icons.Default.Edit, contentDescription = "Edit ${schedule.name}") }
                        IconButton(onClick = { deleteSchedule = schedule }) { Icon(Icons.Default.Clear, contentDescription = "Delete ${schedule.name}") }
                    }
                }
                Button(onClick = { editingSchedule = null; addDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Add schedule") }
            }
        }

        // Global pause gate. Individual schedule switches above remain unchanged.
        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Enable Automated Reminders",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (uiState.settings.enabled) "Global automation active" else "Global automation paused",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (uiState.settings.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = uiState.settings.enabled,
                    onCheckedChange = { viewModel.updateEnabled(it) }
                )
            }
        }

        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Default weekdays for new schedules", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    days.forEachIndexed { index, day ->
                        FilterChip(
                            selected = (uiState.settings.daysOfWeekMask and (1 shl index)) != 0,
                            onClick = { viewModel.updateDayEnabled(index + 1, (uiState.settings.daysOfWeekMask and (1 shl index)) == 0) },
                            label = { Text(day.take(3)) }
                        )
                    }
                }
                if ((uiState.settings.daysOfWeekMask and 0x7f) == 0) {
                    Text("Select at least one day to schedule reminders.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val upcoming = MultiScheduleCalculator.upcoming(schedules, System.currentTimeMillis(), daysAhead = 7, quietHours = quietHours).map { it.epochMillis }
        Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Next seven days", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    if (quietHours.enabled) "Preview excludes configured quiet hours and holiday dates."
                    else "Upcoming eligible reminder slots from your weekly schedule.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (upcoming.isEmpty()) {
                    Text("No eligible reminders in the next seven days.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    upcoming.forEach { slot ->
                        Text(SimpleDateFormat("EEE, MMM d · h:mm a", Locale.getDefault()).format(Date(slot)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        // Recipient Setup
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
                    text = "Recipient Configuration",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                OutlinedTextField(
                    value = uiState.settings.recipientNumber,
                    onValueChange = { viewModel.updateRecipientNumber(it) },
                    label = { Text("Recipient Phone Number") },
                    placeholder = { Text("e.g. +1234567890") },
                    leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.settings.recipientNumber.isNotEmpty()) {
                            IconButton(onClick = { viewModel.updateRecipientNumber("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Clear")
                            }
                        }
                    },
                    isError = uiState.phoneError != null,
                    supportingText = {
                        if (uiState.phoneError != null) {
                            Text(uiState.phoneError!!, color = MaterialTheme.colorScheme.error)
                        } else {
                            Text("Target phone number for automated SIM calls & post-call SMS.")
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Time Window & Interval Setup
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
                    text = "Defaults for new schedules",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { showStartTimePicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                        Column(horizontalAlignment = Alignment.Start) {
                            Text("Start Time", style = MaterialTheme.typography.labelSmall)
                            Text(
                                formatTime(uiState.settings.startHour, uiState.settings.startMinute),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showEndTimePicker = true },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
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

                Text("Interval Between Reminders", style = MaterialTheme.typography.labelLarge)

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

        // Save Settings Button
        Button(
            onClick = { viewModel.saveSettings() },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
            Text("Save recipient & new-schedule defaults", style = MaterialTheme.typography.titleMedium)
        }
    }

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

    if (addDialog) {
        val current = editingSchedule
        var name by remember(current) { mutableStateOf(current?.name ?: "Hydration schedule") }
        var mode by remember(current) { mutableStateOf(current?.mode ?: ReminderSchedule.MODE_FIXED_INTERVAL) }
        var times by remember(current) { mutableStateOf(current?.specificTimes ?: "09:00,11:00,13:00,16:00") }
        var timePickerTarget by remember(current) { mutableStateOf<Int?>(null) }
        var interval by remember(current) { mutableStateOf((current?.intervalMinutes ?: uiState.settings.intervalMinutes).toString()) }
        var dayMask by remember(current) { mutableIntStateOf(current?.daysOfWeekMask ?: uiState.settings.daysOfWeekMask) }
        var startText by remember(current) { mutableStateOf("%02d:%02d".format(current?.startHour ?: uiState.settings.startHour, current?.startMinute ?: uiState.settings.startMinute)) }
        var endText by remember(current) { mutableStateOf("%02d:%02d".format(current?.endHour ?: uiState.settings.endHour, current?.endMinute ?: uiState.settings.endMinute)) }
        AlertDialog(onDismissRequest = { addDialog = false }, title = { Text(if (current == null) "Add schedule" else "Edit schedule") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Schedule name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(mode == ReminderSchedule.MODE_FIXED_INTERVAL, { mode = ReminderSchedule.MODE_FIXED_INTERVAL; interval = "60" }, label = { Text("Fixed hourly") })
                    FilterChip(mode == ReminderSchedule.MODE_CUSTOM_INTERVAL || mode == ReminderSchedule.MODE_INTERVAL, { mode = ReminderSchedule.MODE_CUSTOM_INTERVAL }, label = { Text("Custom interval") })
                    FilterChip(mode == ReminderSchedule.MODE_SPECIFIC, { mode = ReminderSchedule.MODE_SPECIFIC }, label = { Text("Specific times") })
                }
                if (mode == ReminderSchedule.MODE_SPECIFIC) {
                    val timeValues = times.split(',').mapNotNull { raw -> runCatching { java.time.LocalTime.parse(raw.trim()) }.getOrNull() }.distinct().sorted()
                    Text("Reminder times", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        timeValues.forEach { localTime ->
                            FilterChip(
                                selected = false,
                                onClick = { timePickerTarget = localTime.toSecondOfDay() },
                                label = { Text(localTime.format(java.time.format.DateTimeFormatter.ofPattern("h:mm a"))) },
                                trailingIcon = {
                                    IconButton(onClick = { times = timeValues.filterNot { it == localTime }.joinToString(",") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Remove ${localTime}")
                                    }
                                }
                            )
                        }
                        OutlinedButton(onClick = { timePickerTarget = -1 }) { Text("Add time") }
                    }
                    Text("Tap a time to edit it. Tap × to remove it.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(startText, { startText = it }, label = { Text("Start · HH:mm") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(endText, { endText = it }, label = { Text("End · HH:mm") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    if (mode != ReminderSchedule.MODE_FIXED_INTERVAL) OutlinedTextField(interval, { interval = it.filter(Char::isDigit).take(4) }, label = { Text("Interval in minutes") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                }
                Text("Repeat on", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").forEachIndexed { index, label ->
                        FilterChip(dayMask and (1 shl index) != 0, { dayMask = dayMask xor (1 shl index) }, label = { Text(label) })
                    }
                }
                val preview = runCatching {
                    val st = if (mode != ReminderSchedule.MODE_SPECIFIC) java.time.LocalTime.parse(startText) else java.time.LocalTime.NOON
                    val en = if (mode != ReminderSchedule.MODE_SPECIFIC) java.time.LocalTime.parse(endText) else java.time.LocalTime.NOON
                    val previewSchedule = ReminderSchedule(id = current?.id ?: -1, name = name, mode = mode, startHour = st.hour, startMinute = st.minute, endHour = en.hour, endMinute = en.minute, intervalMinutes = interval.toIntOrNull() ?: 60, specificTimes = times, daysOfWeekMask = dayMask)
                    MultiScheduleCalculator.upcoming(listOf(previewSchedule), System.currentTimeMillis(), 7, quietHours = quietHours).take(4)
                }.getOrDefault(emptyList())
                Text("Preview · " + if (preview.isEmpty()) "No occurrences in seven days" else preview.joinToString(" · ") { SimpleDateFormat("EEE h:mm a", Locale.getDefault()).format(Date(it.epochMillis)) }, style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = { TextButton(onClick = {
            val parsedTimes = times.split(',').map(String::trim)
            val validTimes = (mode != ReminderSchedule.MODE_SPECIFIC || parsedTimes.isNotEmpty() && parsedTimes.all { runCatching { java.time.LocalTime.parse(it) }.isSuccess }) && (mode == ReminderSchedule.MODE_SPECIFIC || runCatching { java.time.LocalTime.parse(startText); java.time.LocalTime.parse(endText) }.isSuccess)
            if (validTimes && dayMask != 0) {
                val start = runCatching { java.time.LocalTime.parse(startText) }.getOrNull() ?: java.time.LocalTime.NOON
                val end = runCatching { java.time.LocalTime.parse(endText) }.getOrNull() ?: java.time.LocalTime.NOON
                viewModel.saveSchedule(ReminderSchedule(id = current?.id ?: 0, name = name, enabled = current?.enabled ?: true, mode = mode, startHour = start.hour, startMinute = start.minute, endHour = end.hour, endMinute = end.minute, intervalMinutes = if (mode == ReminderSchedule.MODE_FIXED_INTERVAL) 60 else interval.toIntOrNull() ?: 0, specificTimes = if (mode == ReminderSchedule.MODE_SPECIFIC) parsedTimes.joinToString(",") else "", daysOfWeekMask = dayMask, createdAt = current?.createdAt ?: System.currentTimeMillis()))
                addDialog = false
            }
        }) { Text("Save") } }, dismissButton = { TextButton(onClick = { addDialog = false }) { Text("Cancel") } })
        timePickerTarget?.let { target ->
            val initial = if (target < 0) java.time.LocalTime.NOON else java.time.LocalTime.ofSecondOfDay(target.toLong())
            TimePickerModalDialog(initial.hour, initial.minute, { timePickerTarget = null }) { hour, minute ->
                val chosen = java.time.LocalTime.of(hour, minute)
                val existing = times.split(',').mapNotNull { raw -> runCatching { java.time.LocalTime.parse(raw.trim()) }.getOrNull() }.distinct().toMutableList()
                if (target >= 0) existing.remove(java.time.LocalTime.ofSecondOfDay(target.toLong()))
                existing.add(chosen)
                times = existing.distinct().sorted().joinToString(",")
                timePickerTarget = null
            }
        }
    }
    deleteSchedule?.let { target -> AlertDialog(onDismissRequest = { deleteSchedule = null }, title = { Text("Delete schedule?") }, text = { Text("${target.name} will be removed. Its reminder history is retained.") }, confirmButton = { TextButton(onClick = { viewModel.deleteSchedule(target.id); deleteSchedule = null }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { deleteSchedule = null }) { Text("Cancel") } }) }
}
