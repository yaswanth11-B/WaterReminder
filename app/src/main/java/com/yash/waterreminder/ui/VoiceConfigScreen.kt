package com.yash.waterreminder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun VoiceConfigScreen(viewModel: MainViewModel, uiState: MainUiState) {
    val ttsStatus by viewModel.ttsStatus.collectAsState()
    var languageMenuOpen by remember { mutableStateOf(false) }
    var voiceMenuOpen by remember { mutableStateOf(false) }
    var engineMenuOpen by remember { mutableStateOf(false) }
    val languages = ttsStatus.voices.map { it.languageTag }.distinct().sorted()
    val chosenLanguage = uiState.settings.ttsLanguageTag.ifBlank { ttsStatus.languageTag }
    val languageVoices = ttsStatus.voices.filter { it.languageTag == chosenLanguage }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Voice & Message Configuration",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // Voice Mode Selector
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
                    text = "Voice Preview Mode",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    "Voice recordings and TTS can be previewed on this device. Android does not provide a supported way for this app to route that audio into a cellular call, so the recipient will not hear this preview.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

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
            }
        }

        // Custom Recording Setup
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Custom Voice Recording",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                Text(
                    text = if (uiState.settings.customVoicePath != null) "Custom recording saved" else "No custom recording saved yet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (uiState.isRecordingVoice) {
                        Button(
                            onClick = { viewModel.stopRecordingVoice() },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                            Text("Stop Recording")
                        }
                    } else {
                        Button(
                            onClick = { viewModel.startRecordingVoice() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                            Text("Record Voice")
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            if (uiState.isPlayingAudio) {
                                viewModel.stopAudioPreview()
                            } else {
                                viewModel.playVoicePreview()
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            if (uiState.isPlayingAudio) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        Text(if (uiState.isPlayingAudio) "Stop Preview" else "Preview Audio")
                    }
                }
            }
        }

        // Text-To-Speech Message Template Setup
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(
                        text = "Android TTS Message",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 8.dp)
                    )
                }

                Text(if (ttsStatus.ready) "Ready · ${ttsStatus.engineName}" else ttsStatus.engineName, style = MaterialTheme.typography.bodyMedium)
                if (ttsStatus.languageTag.isNotBlank()) Text("Active language: ${java.util.Locale.forLanguageTag(ttsStatus.languageTag).getDisplayName()}", style = MaterialTheme.typography.bodySmall)
                if (ttsStatus.voiceName.isNotBlank()) Text("Voice: ${ttsStatus.voiceName}", style = MaterialTheme.typography.bodySmall)
                if (ttsStatus.error != null) Text(ttsStatus.error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)

                if (ttsStatus.engines.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { engineMenuOpen = true }) {
                            Text("Engine · ${ttsStatus.engines.firstOrNull { it.packageName == uiState.settings.ttsEnginePackage || uiState.settings.ttsEnginePackage.isBlank() && it.packageName == ttsStatus.enginePackage }?.label ?: ttsStatus.engineName}")
                        }
                        DropdownMenu(expanded = engineMenuOpen, onDismissRequest = { engineMenuOpen = false }) {
                            ttsStatus.engines.forEach { engine ->
                                DropdownMenuItem(text = { Text(engine.label) }, onClick = { engineMenuOpen = false; viewModel.updateTtsEngine(engine.packageName) })
                            }
                        }
                    }
                }

                if (languages.isNotEmpty()) {
                    Box {
                        OutlinedButton(onClick = { languageMenuOpen = true }) {
                            Text("Language · ${if (chosenLanguage.isBlank()) "Device default" else java.util.Locale.forLanguageTag(chosenLanguage).getDisplayName()}")
                        }
                        DropdownMenu(expanded = languageMenuOpen, onDismissRequest = { languageMenuOpen = false }) {
                            languages.forEach { tag ->
                                DropdownMenuItem(
                                    text = { Text(java.util.Locale.forLanguageTag(tag).getDisplayName()) },
                                    onClick = { languageMenuOpen = false; viewModel.updateTtsLanguage(tag) }
                                )
                            }
                        }
                    }
                    Box {
                        OutlinedButton(onClick = { voiceMenuOpen = true }) {
                            Text("Voice · ${languageVoices.firstOrNull { it.name == uiState.settings.ttsVoiceName }?.name ?: "Engine default"}")
                        }
                        DropdownMenu(expanded = voiceMenuOpen, onDismissRequest = { voiceMenuOpen = false }) {
                            DropdownMenuItem(text = { Text("Engine default") }, onClick = { voiceMenuOpen = false; viewModel.updateTtsVoice(null) })
                            languageVoices.forEach { voice ->
                                DropdownMenuItem(text = { Text(voice.name) }, onClick = { voiceMenuOpen = false; viewModel.updateTtsVoice(voice.name) })
                            }
                        }
                    }
                } else if (ttsStatus.ready) {
                    Text("This engine did not report selectable voices. The engine default will be used.", style = MaterialTheme.typography.bodySmall)
                }

                Text("Speech rate · ${"%.1f".format(uiState.settings.ttsSpeechRate)}×", style = MaterialTheme.typography.labelLarge)
                Slider(value = uiState.settings.ttsSpeechRate, onValueChange = viewModel::updateTtsSpeechRate, valueRange = 0.5f..2f)
                Text("Pitch · ${"%.1f".format(uiState.settings.ttsPitch)}×", style = MaterialTheme.typography.labelLarge)
                Slider(value = uiState.settings.ttsPitch, onValueChange = viewModel::updateTtsPitch, valueRange = 0.5f..2f)

                OutlinedTextField(
                    value = uiState.settings.ttsMessage,
                    onValueChange = { viewModel.updateTtsMessage(it) },
                    label = { Text("TTS Speech Text") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp),
                    maxLines = 4
                )

                Button(
                    onClick = { viewModel.testTtsSpeech() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("Test TTS Speech Output")
                }
                Button(onClick = { viewModel.saveSettings() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Save voice settings")
                }
            }
        }
    }
}
