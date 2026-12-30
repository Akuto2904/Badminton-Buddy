package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Settings: player profile, preferences, drill calls, accessibility, backup, Health Connect and app data. */
@Composable
fun ProfileSettingsScreen(onBack: () -> Unit, onAppDataReset: () -> Unit, onOpenAbout: () -> Unit = {}) {
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val playerName by SettingsRepository.playerName.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val remindersEnabled by SettingsRepository.remindersEnabled.collectAsState()
    val darkModeEnabled by SettingsRepository.darkModeEnabled.collectAsState()
    val highContrastEnabled by SettingsRepository.highContrastMode.collectAsState()
    val textScale by SettingsRepository.textScale.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            ScreenHeader("Settings", onBack, style = MaterialTheme.typography.headlineMedium)
        }
        item {
            TitledCard("Player Profile", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                OutlinedTextField(
                    value = playerName,
                    onValueChange = SettingsRepository::setPlayerName,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Player name") },
                    singleLine = true
                )
                Text("Skill level", style = MaterialTheme.typography.titleSmall)
                Text("Equipment advice is tailored to your experience.", style = MaterialTheme.typography.bodyMedium)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SettingsRepository.SKILL_LEVELS.forEach { level ->
                        FilterChip(
                            modifier = Modifier.fillMaxWidth(),
                            selected = skillLevel == level,
                            onClick = { SettingsRepository.setSkillLevel(level) },
                            label = { Text(level) }
                        )
                    }
                }
            }
        }
        item {
            TitledCard("Preferences", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                SettingSwitchRow("Footwork audio cues", audioEnabled, SettingsRepository::setAudioEnabled)
                SettingSwitchRow("Daily practice reminders", remindersEnabled, SettingsRepository::setRemindersEnabled)
                SettingSwitchRow("Dark mode", darkModeEnabled, SettingsRepository::setDarkModeEnabled)
                Text(
                    if (remindersEnabled) {
                        "Daily practice reminders are on. Device notifications must be allowed for delivery."
                    } else {
                        "Turn this on to get a daily nudge to practise."
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        item {
            TitledCard("Footwork calls", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                DrillCueSettingsSection()
            }
        }
        item {
            TitledCard("Accessibility", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                SettingSwitchRow("High Contrast Mode", highContrastEnabled, SettingsRepository::setHighContrastMode)
                Text("Large Text", style = MaterialTheme.typography.titleSmall)
                val sizeLabel = "${textScaleLabel(textScale)} (${scaleText(textScale)})"
                Text("Text size: $sizeLabel", style = MaterialTheme.typography.bodyMedium)
                // The whole app rescales live while dragging. A change of LocalDensity resets a
                // component's pointer input (cancelling the drag), so the slider gets a density whose
                // fontScale never changes; it draws no text, so nothing about it looks different.
                val screenDensity = LocalDensity.current.density
                CompositionLocalProvider(LocalDensity provides Density(screenDensity, fontScale = 1f)) {
                    // Snaps to TEXT_SCALE_STOPS stops (0.2× apart); Material draws a tick mark at each one.
                    Slider(
                        value = textScale,
                        onValueChange = { SettingsRepository.previewTextScale(it) },
                        onValueChangeFinished = { SettingsRepository.setTextScale(SettingsRepository.textScale.value) },
                        valueRange = SettingsStore.MIN_TEXT_SCALE..SettingsStore.MAX_TEXT_SCALE,
                        steps = SettingsStore.TEXT_SCALE_STOPS - 2,
                        modifier = Modifier.semantics { stateDescription = sizeLabel }
                    )
                }
                Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(scaleText(SettingsStore.MIN_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
                    Text(scaleText(SettingsStore.MAX_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item {
            TitledCard("Backup", { Icon(Icons.Default.Backup, contentDescription = null) }) {
                BackupRestoreSection()
            }
        }
        item {
            TitledCard("Health Connect", { Icon(Icons.Default.FavoriteBorder, contentDescription = null) }) {
                HealthConnectSection()
            }
        }
        item {
            TitledCard("App data", { Icon(Icons.Default.Settings, contentDescription = null) }) {
                Text(
                    "Everything is stored on this device (and in your Google backup, if it's on). Resetting erases your history, presets, patterns, " +
                        "bookmarks, form videos and settings.",
                    style = MaterialTheme.typography.bodyMedium
                )
                ResetAppDataRow(onReset = onAppDataReset)
            }
        }
        item {
            TitledCard("About", { Icon(Icons.Default.Info, contentDescription = null) }) {
                Text(
                    "Version, privacy policy, contact and open-source licences.",
                    style = MaterialTheme.typography.bodyMedium
                )
                OutlinedButton(onClick = onOpenAbout, modifier = Modifier.fillMaxWidth()) {
                    Text("About Badminton Buddy")
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true
) {
    Row(
        Modifier.switchRow(value = checked, enabled = enabled, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

/** One name per slider stop (0.8×, 1.0× … 2.0×); older saved in-between values get the nearest. */
private fun textScaleLabel(scale: Float): String = when {
    scale < 0.9f -> "Smaller"
    scale < 1.1f -> "Standard"
    scale < 1.3f -> "Large"
    scale < 1.5f -> "Larger"
    scale < 1.7f -> "Extra large"
    scale < 1.9f -> "Huge"
    else -> "Largest"
}

/** "0.8×", "1.2×", "2×". */
private fun scaleText(scale: Float): String {
    val tenths = (scale * 10).roundToInt()
    return if (tenths % 10 == 0) "${tenths / 10}×" else "${formatTenths(tenths)}×"
}
