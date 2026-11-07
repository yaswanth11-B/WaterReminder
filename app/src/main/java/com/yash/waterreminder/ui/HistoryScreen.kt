package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yash.waterreminder.data.ReminderLog

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HistoryScreen(viewModel: MainViewModel, uiState: MainUiState) {
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var selectedStatusFilter by remember { mutableIntStateOf(0) }
    val tabTitles = listOf("All History", "Calls Log", "SMS Log")
    val statusFilters = listOf("All", "SMS delivered", "Needs attention", "Skipped")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Execution History & Logs",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            if (uiState.logs.isNotEmpty()) {
                IconButton(onClick = { viewModel.clearLogs() }) {
                    Icon(Icons.Default.Delete, contentDescription = "Clear History")
                }
            }
        }

        TabRow(selectedTabIndex = selectedTabIndex) {
            tabTitles.forEachIndexed { index, title ->
                Tab(
                    selected = selectedTabIndex == index,
                    onClick = { selectedTabIndex = index },
                    text = { Text(title) }
                )
            }
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            statusFilters.forEachIndexed { index, label ->
                FilterChip(selected = selectedStatusFilter == index, onClick = { selectedStatusFilter = index }, label = { Text(label) })
            }
        }

        val tabFilteredLogs = when (selectedTabIndex) {
            1 -> uiState.logs.filter { it.callStatus != "SKIPPED" && it.callStatus != "PENDING" }
            2 -> uiState.logs.filter { it.smsStatus != "DISABLED" && it.smsStatus != "PENDING" }
            else -> uiState.logs
        }
        val filteredLogs = when (selectedStatusFilter) {
            1 -> tabFilteredLogs.filter { it.smsStatus == "DELIVERED" }
            2 -> tabFilteredLogs.filter { row ->
                row.callStatus.contains("FAIL") || row.callStatus.contains("PERMISSION") || row.callStatus.contains("UNKNOWN") ||
                    row.callStatus.contains("INTERRUPTED") || row.smsStatus.contains("FAIL") || row.smsStatus.contains("PERMISSION") || row.smsStatus.contains("UNVERIFIED")
            }
            3 -> tabFilteredLogs.filter { it.callStatus.startsWith("SKIPPED") || it.smsStatus.startsWith("SKIPPED") }
            else -> tabFilteredLogs
        }

        if (filteredLogs.isEmpty()) {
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
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("No history entries recorded yet", style = MaterialTheme.typography.bodyMedium)
                    Text("Real execution logs will appear here after automated triggers fire.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredLogs, key = { it.id }) { log ->
                    DetailedLogCard(log = log)
                }
            }
        }
    }
}

@Composable
fun DetailedLogCard(log: ReminderLog) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Scheduled: ${formatTimestamp(log.scheduledAt)}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )

            Text("Call request: ${log.callInitiatedAt?.let(::formatTimestamp) ?: "not recorded"}", style = MaterialTheme.typography.bodySmall)
            Text("Call outcome: ${log.callStatus}", style = MaterialTheme.typography.bodySmall)
            if (log.callCompletedAt != null) Text("Observed call end: ${formatTimestamp(log.callCompletedAt)}", style = MaterialTheme.typography.bodySmall)
            Text("SMS status: ${log.smsStatus}", style = MaterialTheme.typography.bodySmall)
            if (log.smsSubmittedAt != null) Text("SMS submitted: ${formatTimestamp(log.smsSubmittedAt)}", style = MaterialTheme.typography.bodySmall)
            if (log.smsDeliveredAt != null) Text("Delivery reported: ${formatTimestamp(log.smsDeliveredAt)}", style = MaterialTheme.typography.bodySmall)

            Text("Voice Playback: ${log.voicePlaybackResult}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (log.details.isNotEmpty()) {
                Text(log.details, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
