package com.example.badmintonbuddy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Settings, as a list of groups that open in place. Each shows what it is set to while closed, so most
 * questions ("is dark mode on?") are answered without opening anything.
 */
@Composable
fun ProfileSettingsScreen(onBack: () -> Unit, onAppDataReset: () -> Unit, onOpenAbout: () -> Unit = {}) {
    val skillLevel by SettingsRepository.skillLevel.collectAsState()
    val playerName by SettingsRepository.playerName.collectAsState()
    val weeklyGoal by SettingsRepository.weeklyGoalDays.collectAsState()
    val audioEnabled by SettingsRepository.audioEnabled.collectAsState()
    val cues by SettingsRepository.drillCues.collectAsState()
    val remindersEnabled by SettingsRepository.remindersEnabled.collectAsState()
    val theme by SettingsRepository.themeMode.collectAsState()
    val highContrast by SettingsRepository.highContrastMode.collectAsState()
    val textScale by SettingsRepository.textScale.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader(SETTINGS_DESTINATION, onBack) }
        item(key = "player") {
            ExpandableCard("Player", playerSummary(playerName, skillLevel, weeklyGoal), Icons.Default.Person) {
                OutlinedTextField(
                    value = playerName,
                    onValueChange = SettingsRepository::setPlayerName,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Player name") },
                    singleLine = true
                )
                Text("Skill level", style = MaterialTheme.typography.titleSmall)
                ChoiceRow(SettingsRepository.SKILL_LEVELS.map { it to it }, skillLevel, SettingsRepository::setSkillLevel)
                MutedText("Equipment advice is tailored to your experience.")
                ValueStepper(
                    "Weekly goal", weeklyGoal, WeeklyGoal.DAYS, step = 1, common = WeeklyGoal.DAYS.toList(),
                    text = { counted(it, "day") }, onChange = SettingsRepository::setWeeklyGoalDays
                )
                MutedText("Days a week with a drill or a match. Rest days don't count against it.")
            }
        }
        item(key = "calls") {
            ExpandableCard("Drill calls", callsSummary(cues, audioEnabled, PlatformDrillSounds.spokenSupported), Icons.AutoMirrored.Filled.VolumeUp) {
                LabelledSwitch("Sound", if (audioEnabled) null else "Drills are silent: watch the arrow.", audioEnabled, SettingsRepository::setAudioEnabled)
                DrillCueSettingsSection()
            }
        }
        item(key = "display") {
            ExpandableCard("Display", displaySummary(theme, highContrast, textScale), Icons.Default.Contrast) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                ChoiceRow(ThemeMode.entries.map { it to it.label }, theme, SettingsRepository::setThemeMode)
                MutedText("System follows the phone's own dark mode.")
                LabelledSwitch("High contrast", "Yellow on black, whichever theme is on", highContrast, SettingsRepository::setHighContrastMode)
                TextSizeSetting(textScale)
            }
        }
        item(key = "reminders") {
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Default.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    LabelledSwitch(
                        "Daily practice reminder",
                        if (remindersEnabled) "On. Notifications must be allowed on this phone." else "Off. A daily nudge to practise.",
                        remindersEnabled,
                        SettingsRepository::setRemindersEnabled
                    )
                }
            }
        }
        item(key = "backup") {
            ExpandableCard("Backup and export", "Your data, form videos and spreadsheets", Icons.Default.Backup) { BackupRestoreSection() }
        }
        item(key = "health") {
            ExpandableCard("Health Connect", healthConnectSummary(), Icons.Default.FavoriteBorder) { HealthConnectSection() }
        }
        item(key = "reset") {
            ExpandableCard("Reset app data", "Erase everything on this phone", Icons.Default.DeleteOutline) {
                Text(
                    "Everything is stored on this device (and in your Google backup, if it's on). Resetting erases your history, presets, patterns, " +
                        "bookmarks, form videos and settings.",
                    style = MaterialTheme.typography.bodyMedium
                )
                ResetAppDataRow(onReset = onAppDataReset)
            }
        }
        item(key = "about") {
            Card(Modifier.fillMaxWidth()) {
                LinkRow("About", Icons.Default.Info, detail = "Version, privacy policy, contact and licences", onClick = onOpenAbout)
            }
        }
    }
}

/** "Dillon • Beginner • 3 days a week". */
internal fun playerSummary(name: String, skillLevel: String, weeklyGoalDays: Int): String =
    "${name.ifBlank { "No name yet" }} • $skillLevel • ${counted(weeklyGoalDays, "day")} a week"

/** "Dark, high contrast, large text". */
internal fun displaySummary(theme: ThemeMode, highContrast: Boolean, textScale: Float): String = listOfNotNull(
    if (theme == ThemeMode.SYSTEM) "Follows the phone" else theme.label,
    "high contrast".takeIf { highContrast },
    "${textScaleLabel(textScale).lowercase()} text"
).joinToString(", ")

@Composable
private fun healthConnectSummary(): String {
    val sync = HealthExport.sync ?: return "Not available on this phone"
    val state by sync.state.collectAsState()
    return if (state.enabled) "On" else "Off"
}

@Composable
private fun TextSizeSetting(textScale: Float) {
    val sizeLabel = "${textScaleLabel(textScale)} (${scaleText(textScale)})"
    Column {
        Text("Text size: $sizeLabel", style = MaterialTheme.typography.bodyLarge)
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
                modifier = Modifier.semantics {
                    contentDescription = "Text size"
                    stateDescription = sizeLabel
                }
            )
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, horizontalArrangement = Arrangement.SpaceBetween) {
            Text(scaleText(SettingsStore.MIN_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
            Text(scaleText(SettingsStore.MAX_TEXT_SCALE), style = MaterialTheme.typography.labelSmall)
        }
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
